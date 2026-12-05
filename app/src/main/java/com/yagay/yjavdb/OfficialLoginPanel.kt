package com.yagay.yjavdb

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.View
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** Visible login surface, independent of the hidden data WebView.
 * Android's shared CookieManager retains the user's session. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun OfficialLoginPanel(
    loginUrl: String,
    isAllowed: (String) -> Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val diagnostics = LocalCatalogDiagnostics.current
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var sessionHint by remember { mutableStateOf("请在网页完成登录；返回 App 后会重新加载会话。") }
    val allow by rememberUpdatedState(isAllowed)
    val login = remember(context, loginUrl) {
        createLightWebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progress = newProgress
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString() ?: return true
                    return !allow(url)
                }
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    error = null
                    loading = true
                    progress = 0
                    diagnostics?.event("login_page_start")
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    loading = false
                    diagnostics?.event("login_page_finish")
                    view?.evaluateJavascript("""(() => {
                        const signedIn = !!document.querySelector('a[href*="/logout"], form[action*="/logout"]');
                        const form = !!document.querySelector('input[type="password"]');
                        return signedIn ? "signed_in" : form ? "form" : "unknown";
                    })()""") { result ->
                        if (view?.url != url) return@evaluateJavascript
                        diagnostics?.event("login_session_hint", "status" to when { result.orEmpty().contains("signed_in") -> 1; result.orEmpty().contains("form") -> 2; else -> 0 })
                        sessionHint = when {
                            result.orEmpty().contains("signed_in") -> "检测到网站退出登录入口，可以返回 App。"
                            result.orEmpty().contains("form") -> "登录表单仍显示，请完成网站登录。"
                            else -> "无法确认登录状态，请在网页确认后返回 App。"
                        }
                    }
                    // Report rendering metadata only; never collect form values or cookies.
                    view?.evaluateJavascript(
                        """JSON.stringify({dark:matchMedia('(prefers-color-scheme: dark)').matches,bodyBackground:document.body?getComputedStyle(document.body).backgroundColor:null,bodyColor:document.body?getComputedStyle(document.body).color:null,htmlFilter:getComputedStyle(document.documentElement).filter,bodyOpacity:document.body?getComputedStyle(document.body).opacity:null})"""
                    ) { result -> diagnostics?.event("login_render_probe", "available" to (!result.isNullOrBlank()).asLog()) }
                }
                override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, response: WebResourceResponse?) {
                    if (request?.isForMainFrame == true) {
                        val code = response?.statusCode ?: 0
                        error = "登录网页 HTTP $code，请检查网站状态后重试。"
                        loading = false
                        diagnostics?.event("login_http_error", "code" to code)
                    }
                }
                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, problem: WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        val code = problem?.errorCode ?: 0
                        error = "登录网页加载失败（$code），请检查网络后重试。"
                        loading = false
                        diagnostics?.event("login_network_error", "code" to code)
                    }
                }
            }
            addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int,
                    oldL: Int, oldT: Int, oldR: Int, oldB: Int) {
                    if (r <= l || b <= t) return
                    v.removeOnLayoutChangeListener(this)
                    diagnostics?.event("login_layout", "width" to (r-l), "height" to (b-t))
                    if (allow(loginUrl)) loadUrl(loginUrl)
                }
            })
        }
    }
    Column(modifier) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        AndroidView(factory = { login }, modifier = Modifier.fillMaxWidth().weight(1f),
            onRelease = { view ->
                CookieManager.getInstance().flush()
                view.stopLoading()
                view.webChromeClient = null
                view.webViewClient = WebViewClient()
                view.destroy()
            })
        Column(Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (loading) "正在加载官方登录页… $progress%" else
                error ?: sessionHint,
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    diagnostics?.event("login_reload")
                    error = null
                    loading = true
                    if (login.url.isNullOrBlank()) login.loadUrl(loginUrl) else login.reload()
                }, modifier = Modifier.weight(1f)) { Text("刷新登录页") }
                Button(onClick = {
                    CookieManager.getInstance().flush()
                    onDone()
                }, modifier = Modifier.weight(1f)) { Text("返回 App") }
            }
        }
    }
}
