package com.yagay.yjavdb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.webkit.*
import kotlinx.coroutines.*
import kotlin.coroutines.resume

/** At most one compatibility WebView per active batch; read resource DOM only. */
@SuppressLint("SetJavaScriptEnabled")
internal class ResourceWebReader(private val context: Context, private val session: AccountSession,
    private val diagnostics: CatalogDiagnostics) : ResourceDataSource {
    private var browser: WebView? = null
    private val magnets = context.assets.open("extract_magnets.js").bufferedReader().use { it.readText() }.trim().removeSuffix(";")
    private val status = context.assets.open("extract_status.js").bufferedReader().use { it.readText() }.trim().removeSuffix(";")
    private val script = """(() => {
        const status = JSON.parse(($status));
        return JSON.stringify({url:location.href,blocked:status.challenge,
            detail:!!document.querySelector('.movie-panel-info,.video-meta-panel,.video-detail'),
            login:!!document.querySelector('input[type=password]') && !document.querySelector('.movie-panel-info,.video-meta-panel,.video-detail'),
            rows:JSON.parse(($magnets))});
    })()"""
    override suspend fun read(url: String, agent: String): ResourceReadResult {
        if (workKey(url) == null) return ResourceReadResult.Retry
        val view = browser ?: createLightWebView(context).also { browser = it; diagnostics.event("preview_webview_create") }
        val started = SystemClock.elapsedRealtime()
        var rendererLost = false
        try {
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mediaPlaybackRequiresUserGesture = true
                loadsImagesAutomatically = false
                blockNetworkImage = true
            }
            session.configure(view,agent)
            val loaded = withTimeoutOrNull(12_000) {
                suspendCancellableCoroutine<ResourceReadResult> { continuation ->
                    fun complete(result: ResourceReadResult) {
                        if (continuation.isActive) continuation.resume(result)
                    }
                    fun allowedDestination(target: String): Boolean = valid(target) && sameMoviePage(target,url)
                    view.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString() ?: return true
                            if (request?.isForMainFrame == true && !allowedDestination(target)) {
                                complete(if (SitePolicy.kind(target) == PageKind.ACCOUNT) ResourceReadResult.Login else ResourceReadResult.Restricted())
                                return true
                            }
                            return request?.isForMainFrame == true && !allowedDestination(target)
                        }
                        override fun onPageStarted(v: WebView?, target: String?, favicon: Bitmap?) {
                            if (target != null && !allowedDestination(target))
                                complete(if (SitePolicy.kind(target) == PageKind.ACCOUNT) ResourceReadResult.Login else ResourceReadResult.Restricted())
                        }
                        override fun onPageFinished(v: WebView?, target: String?) {
                            if (target == null || v?.url != target) return
                            if (allowedDestination(target)) complete(ResourceReadResult.Loaded)
                            else complete(if (SitePolicy.kind(target) == PageKind.ACCOUNT) ResourceReadResult.Login else ResourceReadResult.Restricted())
                        }
                        override fun onReceivedHttpError(v: WebView?, request: WebResourceRequest?, response: WebResourceResponse?) {
                            if (request?.isForMainFrame == true) {
                                val code = response?.statusCode ?: 0
                                diagnostics.event("preview_http","code" to code)
                                complete(when (code) {
                                    401 -> ResourceReadResult.Login
                                    403, 429, 503 -> ResourceReadResult.Restricted()
                                    else -> ResourceReadResult.Retry
                                })
                            }
                        }
                        override fun onReceivedError(v: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) complete(ResourceReadResult.Retry)
                        }
                        override fun onRenderProcessGone(v: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                            rendererLost = true
                            complete(ResourceReadResult.Retry)
                            return true
                        }
                    }
                    view.loadUrl(url)
                }
            } ?: return ResourceReadResult.Retry
            if (loaded != ResourceReadResult.Loaded) return loaded
            val first = withTimeoutOrNull(5000) { readDom(view,url) }
            if (rendererLost) return ResourceReadResult.Retry
            // A positive marker is already verified. Nonmatching/empty early
            // results get a short local hydration check, not a second navigation.
            if (first is ResourceReadResult.Success && first.rows.any(LtxMetadata::qualified)) return first
            when (first) {
                ResourceReadResult.Login -> return ResourceReadResult.Login
                is ResourceReadResult.Restricted -> return first
                else -> Unit
            }
            delay(350)
            if (rendererLost) return ResourceReadResult.Retry
            val second = withTimeoutOrNull(5000) { readDom(view,url) }
            if (rendererLost) return ResourceReadResult.Retry
            when (second) {
                ResourceReadResult.Login -> return ResourceReadResult.Login
                is ResourceReadResult.Restricted -> return second
                else -> Unit
            }
            val rows = listOfNotNull(first as? ResourceReadResult.Success,second as? ResourceReadResult.Success)
                .flatMap { it.rows }.distinct()
            diagnostics.event("preview_hydration","first" to ((first as? ResourceReadResult.Success)?.rows?.size ?: 0),
                "second" to ((second as? ResourceReadResult.Success)?.rows?.size ?: 0))
            return if (rows.isNotEmpty()) ResourceReadResult.Success(rows) else second ?: first ?: ResourceReadResult.Retry
        } finally {
            diagnostics.event("preview_transport_web","ms" to (SystemClock.elapsedRealtime()-started))
            if (rendererLost) close()
            else {
                runCatching { view.stopLoading() }
                runCatching { view.webViewClient = WebViewClient() }
            }
        }
    }
    private suspend fun readDom(view: WebView, expected: String): ResourceReadResult {
        val raw = suspendCancellableCoroutine<String?> { continuation ->
            view.evaluateJavascript(script) { value -> if (continuation.isActive) continuation.resume(value) }
        } ?: return ResourceReadResult.Retry
        return withContext(Dispatchers.Default) {
            runCatching {
                val data = org.json.JSONObject(org.json.JSONArray("[$raw]").getString(0))
                val url = data.optString("url")
                when {
                    SitePolicy.kind(url) == PageKind.ACCOUNT -> ResourceReadResult.Login
                    data.optBoolean("blocked") -> ResourceReadResult.Restricted()
                    !sameMoviePage(url,expected) -> ResourceReadResult.Retry
                    data.optBoolean("login") -> ResourceReadResult.Login
                    else -> {
                        val rows = data.optJSONArray("rows") ?: org.json.JSONArray()
                        val result = (0 until minOf(rows.length(),300)).mapNotNull { index ->
                            rows.optJSONObject(index)?.let { Magnet(it.optString("uri"),it.optString("label"),it.optString("size"),url) }
                        }.filter { MagnetTools.hash(it.uri) != null }
                        if (result.isNotEmpty() && data.optBoolean("detail")) ResourceReadResult.Success(result)
                        else ResourceReadResult.Empty
                    }
                }
            }.getOrDefault(ResourceReadResult.Retry)
        }
    }
    fun close() {
        val view = browser ?: return
        browser = null
        runCatching { view.stopLoading() }
        runCatching { view.webViewClient = WebViewClient() }
        runCatching { view.destroy() }
        diagnostics.event("preview_webview_close")
    }
}
