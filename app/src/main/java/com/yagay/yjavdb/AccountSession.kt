package com.yagay.yjavdb

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class AccountStatus(val label: String) {
    UNKNOWN("登录状态待确认"), SIGNED_IN("网站已确认登录"), SIGNED_OUT("未登录或登录已失效")
}

/** Both visible and data WebViews must send the same browser identity. */
internal fun catalogUserAgent(context: Context, mobile: Boolean): String {
    val agent = WebSettings.getDefaultUserAgent(context)
    return if (mobile) agent else agent.replace(Regex("\\(Linux; Android[^)]*\\)"),
        "(Windows NT 10.0; Win64; x64)").replace(" Mobile Safari/", " Safari/")
}

internal class AccountSession(context: Context, private val diagnostics: CatalogDiagnostics) {
    private val script = context.assets.open("detect_account_session.js").bufferedReader().use { it.readText() }
    private val mutable = MutableStateFlow(AccountStatus.UNKNOWN)
    val status = mutable.asStateFlow()

    init {
        CookieManager.getInstance().setAcceptCookie(true)
        diagnostics.event("session_start", "cookies" to cookieCount())
    }

    fun configure(view: WebView, agent: String) {
        view.settings.userAgentString = agent
        view.settings.domStorageEnabled = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
    }

    fun checking() { mutable.value = AccountStatus.UNKNOWN }

    /** Only actual website UI markers are evidence; a cookie alone proves nothing. */
    fun probe(view: WebView, url: String, stillCurrent: () -> Boolean = { true },
        onResult: (AccountStatus) -> Unit = {}) {
        if (!valid(url) || view.url != url) return
        runCatching {
            view.evaluateJavascript(script) { raw ->
                if (!stillCurrent() || view.url != url) return@evaluateJavascript
                val decoded = runCatching { org.json.JSONArray("[$raw]").getString(0) }.getOrNull()
                val result = when (decoded) {
                    "\"signed_in\"" -> AccountStatus.SIGNED_IN
                    "\"signed_out\"" -> AccountStatus.SIGNED_OUT
                    else -> AccountStatus.UNKNOWN
                }
                val previous = mutable.value
                if (result != AccountStatus.UNKNOWN) mutable.value = result
                diagnostics.event("session_probe", "status" to result.ordinal, "cookies" to cookieCount())
                if (result == AccountStatus.SIGNED_IN && previous != result) scheduleFlush(1)
                if (result == AccountStatus.SIGNED_OUT && previous == AccountStatus.SIGNED_IN) scheduleFlush(2)
                onResult(result)
            }
        }.onFailure { diagnostics.event("session_probe_error") }
    }

    /** Persist the original cookie jar without reading/storing credentials separately
     * or extending any server-controlled expiry. Serialize all flush operations. */
    suspend fun flush(reason: Int) = withContext(Dispatchers.IO) {
        flushLock.withLock {
            val ok = runCatching { CookieManager.getInstance().flush() }.isSuccess
            diagnostics.event("session_flush", "reason" to reason, "ok" to ok.asLog(),
                "cookies" to cookieCount())
        }
    }
    fun scheduleFlush(reason: Int) { processScope.launch { flush(reason) } }

    private fun cookieCount(): Int = runCatching {
        CookieManager.getInstance().getCookie(SITE).orEmpty().split(';').count { it.contains('=') }
    }.getOrDefault(-1)

    companion object {
        private val processScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val flushLock = Mutex()
    }
}
