package com.yagay.yjavdb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.webkit.*
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

internal enum class ResourceScanStatus(val label: String) {
    IDLE(""), RUNNING("正在检测可见条目"), PAUSED("检测已暂停：网站限制或要求验证"),
    LOGIN("检测已暂停：需要确认网站登录"), ERROR("检测暂时失败")
}
private sealed interface PreviewResult {
    data object Loaded : PreviewResult
    data class Success(val rows: List<Magnet>) : PreviewResult
    data object Empty : PreviewResult
    data object Restricted : PreviewResult
    data object Login : PreviewResult
    data object Retry : PreviewResult
}

/** Foreground-only, sequential preview. Uses the ordinary website session,
 * does not open external apps or follow resource links. */
@SuppressLint("SetJavaScriptEnabled")
internal class ResourcePreviewController(private val context: Context,
    val lifecycle: Lifecycle, private val session: AccountSession,
    private val repository: CatalogDataRepository, private val diagnostics: CatalogDiagnostics) {
    private val prefs = context.getSharedPreferences("resource_scan_settings", Context.MODE_PRIVATE)
    private val cache = ResourceScanCache(context)
    private val mutable = MutableStateFlow(ResourceScanSettings(
        runCatching { ResourceScanMode.valueOf(prefs.getString("mode","VISIBLE").orEmpty()) }.getOrDefault(ResourceScanMode.VISIBLE),
        prefs.getInt("hours",24).takeIf { it in ResourceScanSettings.hours } ?: 24))
    val settings = mutable.asStateFlow()
    private val mutableStatus = MutableStateFlow(ResourceScanStatus.IDLE)
    val status = mutableStatus.asStateFlow()
    private val lock = Mutex()
    private val parser = PageParserEngine(context, diagnostics)
    private val unknownUntil = LinkedHashMap<String,Long>()
    private var lastRequest = -ResourceScanPolicy.REQUEST_INTERVAL_MS
    private var pausedUntil = prefs.getLong("paused_until",0L)
    private var loginPaused = false

    fun update(value: ResourceScanSettings) {
        mutable.value = value
        prefs.edit().putString("mode",value.mode.name).putInt("hours",value.ttlHours).apply()
        diagnostics.event("preview_settings","mode" to value.mode.ordinal,"hours" to value.ttlHours)
    }
    fun accountChanged() {
        loginPaused = false
        if (mutableStatus.value == ResourceScanStatus.LOGIN) mutableStatus.value = ResourceScanStatus.IDLE
    }
    fun clearTimestamps() {
        cache.clear()
        unknownUntil.clear()
        diagnostics.event("preview_cache_clear")
    }
    private fun rememberUnknown(url: String) {
        val key = workKey(url) ?: return
        unknownUntil[key] = SystemClock.elapsedRealtime() + ResourceScanPolicy.UNKNOWN_RETRY_MS
        while (unknownUntil.size > 300) unknownUntil.remove(unknownUntil.keys.first())
    }

    suspend fun scan(urls: List<String>, agent: String) = lock.withLock {
        val config = settings.value
        if (config.mode == ResourceScanMode.CACHE || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@withLock
        if (loginPaused) { mutableStatus.value = ResourceScanStatus.LOGIN; return@withLock }
        if (System.currentTimeMillis() < pausedUntil) { mutableStatus.value = ResourceScanStatus.PAUSED; return@withLock }
        mutableStatus.value = ResourceScanStatus.IDLE
        val targets = ResourceScanPolicy.candidates(urls)
        diagnostics.event("preview_batch","visible" to targets.size)
        try {
            for (url in targets) {
                currentCoroutineContext().ensureActive()
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || config != settings.value) break
                val now = SystemClock.elapsedRealtime()
                val key = workKey(url) ?: continue
                if (cache.fresh(url,config.ttlHours) || (unknownUntil[key] ?: 0L) > now) continue
                delay((ResourceScanPolicy.REQUEST_INTERVAL_MS - (now - lastRequest)).coerceAtLeast(0L))
                currentCoroutineContext().ensureActive()
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) break
                lastRequest = SystemClock.elapsedRealtime()
                mutableStatus.value = ResourceScanStatus.RUNNING
                diagnostics.event("preview_start")
                val result = try { inspect(url,agent) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { PreviewResult.Retry }
                when (result) {
                    is PreviewResult.Success -> {
                        if (repository.observePreview(url,result.rows)) {
                            cache.record(url)
                            diagnostics.event("preview_result","rows" to result.rows.size,
                                "ltx" to result.rows.count(LtxMetadata::qualified))
                        } else rememberUnknown(url)
                    }
                    PreviewResult.Empty -> {
                        // A missing resource panel is not proof of absence.
                        rememberUnknown(url)
                        diagnostics.event("preview_empty")
                    }
                    PreviewResult.Login -> {
                        loginPaused = true
                        mutableStatus.value = ResourceScanStatus.LOGIN
                        diagnostics.event("preview_login_required")
                        break
                    }
                    PreviewResult.Restricted -> {
                        pausedUntil = System.currentTimeMillis() + ResourceScanPolicy.RATE_PAUSE_MS
                        prefs.edit().putLong("paused_until",pausedUntil).apply()
                        mutableStatus.value = ResourceScanStatus.PAUSED
                        diagnostics.event("preview_restricted")
                        break
                    }
                    PreviewResult.Loaded, PreviewResult.Retry -> {
                        rememberUnknown(url)
                        mutableStatus.value = ResourceScanStatus.ERROR
                        diagnostics.event("preview_failed")
                        break
                    }
                }
            }
        } finally {
            if (mutableStatus.value == ResourceScanStatus.RUNNING) mutableStatus.value = ResourceScanStatus.IDLE
        }
    }

    private suspend fun inspect(url: String, agent: String): PreviewResult {
        if (workKey(url) == null) return PreviewResult.Retry
        val view = createLightWebView(context)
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
                suspendCancellableCoroutine<PreviewResult> { continuation ->
                    fun complete(result: PreviewResult) {
                        if (continuation.isActive) continuation.resume(result)
                    }
                    fun allowedDestination(target: String): Boolean = valid(target) && sameMoviePage(target,url)
                    view.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString() ?: return true
                            if (request?.isForMainFrame == true && !allowedDestination(target)) {
                                complete(if (SitePolicy.kind(target) == PageKind.ACCOUNT) PreviewResult.Login else PreviewResult.Restricted)
                                return true
                            }
                            return request?.isForMainFrame == true && !allowedDestination(target)
                        }
                        override fun onPageStarted(v: WebView?, target: String?, favicon: Bitmap?) {
                            if (target != null && !allowedDestination(target))
                                complete(if (SitePolicy.kind(target) == PageKind.ACCOUNT) PreviewResult.Login else PreviewResult.Restricted)
                        }
                        override fun onPageFinished(v: WebView?, target: String?) {
                            if (target == null || v?.url != target) return
                            if (allowedDestination(target)) complete(PreviewResult.Loaded)
                            else complete(if (SitePolicy.kind(target) == PageKind.ACCOUNT) PreviewResult.Login else PreviewResult.Restricted)
                        }
                        override fun onReceivedHttpError(v: WebView?, request: WebResourceRequest?, response: WebResourceResponse?) {
                            if (request?.isForMainFrame == true) {
                                val code = response?.statusCode ?: 0
                                diagnostics.event("preview_http","code" to code)
                                complete(when (code) {
                                    401 -> PreviewResult.Login
                                    403, 429, 503 -> PreviewResult.Restricted
                                    else -> PreviewResult.Retry
                                })
                            }
                        }
                        override fun onReceivedError(v: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) complete(PreviewResult.Retry)
                        }
                        override fun onRenderProcessGone(v: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                            complete(PreviewResult.Retry)
                            return true
                        }
                    }
                    view.loadUrl(url)
                }
            } ?: return PreviewResult.Retry
            if (loaded != PreviewResult.Loaded) return loaded
            delay(350)
            var snapshot = withTimeoutOrNull(5000) { parser.read(view,view.url ?: url,true) }
            if (snapshot?.blocked == true) return PreviewResult.Restricted
            if (snapshot?.magnetRows.isNullOrEmpty()) {
                delay(650)
                snapshot = withTimeoutOrNull(5000) { parser.read(view,view.url ?: url,true) }
            }
            val result = snapshot ?: return PreviewResult.Retry
            if (result.blocked) return PreviewResult.Restricted
            if (!sameMoviePage(result.url,url) || !result.usable()) return PreviewResult.Retry
            val rows = result.magnetRows.orEmpty()
            return if (rows.isNotEmpty()) PreviewResult.Success(rows) else PreviewResult.Empty
        } finally {
            runCatching { view.stopLoading() }
            runCatching { view.webViewClient = WebViewClient() }
            runCatching { view.destroy() }
        }
    }
}
