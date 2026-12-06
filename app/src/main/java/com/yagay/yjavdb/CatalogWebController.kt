package com.yagay.yjavdb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.*
import kotlinx.coroutines.*

/** Owns WebView callbacks, generation checks, and cancellable hydration work. */
@SuppressLint("SetJavaScriptEnabled")
internal class CatalogWebController(
    context: Context, private val scope: CoroutineScope, private val model: CatalogPageModel,
    private val mobile: () -> Boolean, private val login: () -> Boolean,
    private val diagnostics: CatalogDiagnostics, private val session: AccountSession, private val onSnapshot: (PageSnapshot) -> Unit,
    private val onVisit: (String, String) -> Unit, private val onRendererRetry: () -> Unit
) {
    private val parser = PageParserEngine(context, diagnostics)
    private var generation = 0L
    private var activeTarget: String? = null
    private var parseJob: Job? = null
    private var hydration: Job? = null
    private var destroyed = false
    private var rendererLost = false
    private var failed = false
    private var lastVisitGeneration = -1L
    private var startedAt = 0L
    private var acceptedGeneration = -1L
    private data class PendingFilter(val target: String, val before: PageSnapshot?)
    private var pendingFilter: PendingFilter? = null
    fun beginFilter(target: String, before: PageSnapshot?) {
        pendingFilter = PendingFilter(target, before)
        diagnostics.event("filter_requested", "sameRoute" to (target == before?.url).asLog())
    }
    private val ctx = context
    val webView: WebView = createLightWebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        session.configure(this, userAgent())
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                request?.url?.toString()?.let { !valid(it) } ?: true
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (destroyed || url == null || !valid(url)) return
                invalidate()
                failed = false
                startedAt = android.os.SystemClock.elapsedRealtime()
                diagnostics.event("web_start", "kind" to SitePolicy.kind(url).ordinal, "generation" to generation)
                model.start(url, mobile())
            }
            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                if (destroyed || view == null || url == null || !valid(url) || view.url != url) return
                model.history(view.canGoBack(), view.canGoForward())
                if (model.state.value.loading || model.state.value.url == url) return
                invalidate()
                failed = false
                model.start(url, mobile())
                model.finish(url, view.canGoBack(), view.canGoForward())
                hydrate()
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                if (destroyed || view == null || url == null || !valid(url) || view.url != url) return
                if (failed || login()) return
                activeTarget = null
                model.finish(url, view.canGoBack(), view.canGoForward())
                diagnostics.event("page_loaded", "ms" to (android.os.SystemClock.elapsedRealtime() - startedAt))
                val expected = generation
                session.probe(view, url, stillCurrent = { !destroyed && !rendererLost && !login() && generation == expected })
                hydrate()
            }
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                rendererLost = true
                failed = true
                invalidate()
                model.fail(model.state.value.url, "网页渲染进程已退出，请重试恢复", rendererGone = true)
                diagnostics.event("renderer_lost")
                if (view != null) runCatching {
                    (view.parent as? android.view.ViewGroup)?.removeView(view)
                    view.destroy()
                }
                return true
            }
            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, response: WebResourceResponse?) {
                if (request?.isForMainFrame == true) {
                    val code = response?.statusCode ?: 0
                    diagnostics.event("web_http_error", "code" to code)
                    fail(request.url.toString(), "网页 HTTP $code", retainSnapshot = code in 500..599 && code != 503)
                }
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) { diagnostics.event("web_network_error", "code" to (error?.errorCode ?: 0)); fail(request.url.toString(), "网页加载失败（${error?.errorCode ?: 0}），请重试", retainSnapshot = error?.errorCode in listOf(WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_TIMEOUT, WebViewClient.ERROR_HOST_LOOKUP, WebViewClient.ERROR_IO)) }
            }
        }
    }
    private fun userAgent(): String = catalogUserAgent(ctx, mobile())
    private fun invalidate() { generation++; parseJob?.cancel(); hydration?.cancel(); parseJob = null }
    private fun fail(url: String, message: String, retainSnapshot: Boolean = false) {
        if (model.state.value.url != url) return
        failed = true
        activeTarget = null
        invalidate()
        model.fail(url, message, retainSnapshot = retainSnapshot)
        diagnostics.event("page_failed")
        if (pendingFilter != null) { diagnostics.event("filter_load_failed"); pendingFilter = null }
    }
    fun currentRoute(): String = model.state.value.url
    fun open(url: String) {
        if (destroyed || !valid(url)) return
        if (pendingFilter?.target?.let { it != url } == true) {
            diagnostics.event("filter_superseded")
            pendingFilter = null
        }
        if (rendererLost) { onRendererRetry(); return }
        val current = model.state.value
        if (current.loading && current.url == url && activeTarget == url) {
            diagnostics.event("navigation_duplicate")
            return
        }
        activeTarget = url
        invalidate(); webView.stopLoading(); failed = false; model.start(url, mobile())
        webView.loadUrl(url)
    }
    fun reload() {
        diagnostics.event("web_reload")
        if (destroyed) return
        if (rendererLost) { onRendererRetry(); return }
        val target = currentRoute()
        activeTarget = target
        invalidate(); failed = false; model.start(target, mobile())
        // A failed forward request may leave WebView.url at the old page.
        if (webView.url == target) webView.reload() else webView.loadUrl(target)
    }
    fun switchMode() {
        diagnostics.event("web_mode_change", "mobile" to mobile().asLog())
        invalidate(); model.clear(clearNavigation = true)
        if (!rendererLost) webView.settings.userAgentString = userAgent()
        reload()
    }
    fun pauseParsing() { activeTarget = null; invalidate() }
    /** A return to local collections must not keep an unfinished detail request alive. */
    fun abandonNavigation() {
        activeTarget=null;invalidate();failed=true
        if(!rendererLost&&!destroyed)webView.stopLoading()
        model.abandon()
    }
    fun poll() { if (isHomeList(model.state.value.url)) parse(false) }
    private fun hydrate() {
        hydration?.cancel()
        parse(true)
        val expected = generation
        hydration = scope.launch {
            delay(700)
            parseJob?.join()
            if (expected != generation || destroyed || failed) return@launch
            val initial = model.state.value.snapshot
            if (acceptedGeneration != expected || initial?.usable() != true || initial.kind == PageKind.DETAIL ||
                (initial.listing?.cards.isNullOrEmpty() && initial.directory?.items.isNullOrEmpty())) {
                parse(true)
                delay(1500)
                parseJob?.join()
                val latest = model.state.value.snapshot
                if (expected == generation && !failed &&
                    (acceptedGeneration != expected || latest?.usable() != true || (latest.kind == PageKind.DETAIL && latest.magnetRows.isNullOrEmpty()))) {
                    parse(true)
                    parseJob?.join()
                    if (expected == generation && !failed && acceptedGeneration != expected) {
                        diagnostics.event("parse_exhausted")
                        if (pendingFilter != null) { diagnostics.event("filter_parse_failed"); pendingFilter = null }
                        model.fail(currentRoute(), "网页解析失败，请重试或打开网页模式", retainSnapshot = true)
                    }
                }
            }
        }
    }
    private fun parse(force: Boolean) {
        if (destroyed || rendererLost) return
        val url = webView.url ?: return
        val state = model.state.value
        if (destroyed || failed || login() || state.loading || url != state.url || !valid(url) || parseJob?.isActive == true) return
        val expected = generation
        parseJob = scope.launch {
            val snapshot = try {
                withTimeout(8_000) { parser.read(webView, url, force) }
            } catch (_: TimeoutCancellationException) {
                diagnostics.event("parse_timeout")
                null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                diagnostics.event("parse_error")
                null
            }
            if (snapshot == null) {
                if (force && expected == generation) diagnostics.event("parse_no_snapshot")
                return@launch
            }
            if (destroyed || failed || login() || expected != generation || webView.url != url) return@launch
            if (snapshot.usable() || snapshot.blocked || (snapshot.failedExtractors == 0 && snapshot.listing != null)) acceptedGeneration = expected
            model.accept(snapshot)
            pendingFilter?.let { request ->
                if (!snapshot.blocked && snapshot.usable()) {
                    val result = verifyFilter(request.before, snapshot, request.target)
                    diagnostics.event("filter_result", "destination" to result.destinationMatches.asLog(),
                        "selectionChanged" to result.selectionChanged.asLog(), "resultsChanged" to result.resultsChanged.asLog(),
                        "selected" to result.selectedCount)
                    pendingFilter = null
                } else if (snapshot.blocked) {
                    diagnostics.event("filter_blocked")
                    pendingFilter = null
                }
            }
            diagnostics.event("parsed", "ms" to snapshot.elapsedMs, "failed" to snapshot.failedExtractors,
                "groups" to (snapshot.filters?.groups?.size ?: 0), "cards" to (snapshot.listing?.cards?.size ?: 0),
                "blocked" to snapshot.blocked.asLog(), "kind" to snapshot.kind.ordinal, "generation" to expected,
                "directory" to (snapshot.directory?.items?.size ?: 0), "tabs" to (snapshot.home?.tabs?.size ?: 0),
                "options" to (snapshot.filters?.groups?.sumOf { it.links.size } ?: 0), "depth" to (snapshot.filters?.groups?.maxOfOrNull { it.categoryPath().size } ?: 0),
                "detail" to (snapshot.details != null).asLog(), "resources" to snapshot.magnets.size)
            if (!snapshot.blocked) {
                onSnapshot(snapshot)
                if (lastVisitGeneration != generation && snapshot.usable()) {
                    lastVisitGeneration = generation
                    onVisit(url, webView.title ?: url)
                }
            }
        }
    }
    fun destroy() {
        if (destroyed) return
        destroyed = true
        invalidate()
        if (rendererLost) return
        runCatching {
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            webView.destroy()
        }
    }
}
