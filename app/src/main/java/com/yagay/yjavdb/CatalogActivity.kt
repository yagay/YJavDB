@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yagay.yjavdb

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebSettings
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebResourceError
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import org.json.JSONArray
import java.net.URI
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle

private const val SITE = "https://javdb.com/"
private val homeListPaths = setOf("", "/censored", "/uncensored", "/western", "/fc2", "/anime")
private fun isHomeList(url: String): Boolean = Uri.parse(url).path.orEmpty().trimEnd('/') in homeListPaths

private fun desktopUserAgent(context: android.content.Context): String =
    WebSettings.getDefaultUserAgent(context)
        .replace(Regex("\\(Linux; Android[^)]*\\)"), "(Windows NT 10.0; Win64; x64)")
        .replace(" Mobile Safari/", " Safari/")
private val light = lightColorScheme(primary = Color(0xFF4A8C2A), background = Color(0xFFFDFDF8))
private val dark = darkColorScheme(primary = Color(0xFF7CC24A), background = Color(0xFF121410))
private fun valid(url: String): Boolean = try {
    val uri = URI(url)
    uri.scheme == "https" && uri.userInfo == null && (uri.host == "javdb.com" || uri.host?.endsWith(".javdb.com") == true)
} catch (_: Exception) { false }

private fun sameMoviePage(first: String, second: String): Boolean {
    if (!valid(first) || !valid(second)) return false
    val path1 = Uri.parse(first).path?.trimEnd('/') ?: return false
    val path2 = Uri.parse(second).path?.trimEnd('/') ?: return false
    return path1 == path2 && (path1.startsWith("/v/") || path1.startsWith("/video/") || path1.startsWith("/videos/"))
}

private enum class PageTab(val title: String) {
    HOME("首页"), LIST("分类"), RANK("排行"), SEARCH("搜索"), SAVED("收藏"), MINE("我的")
}

class CatalogActivity : ComponentActivity() {
    private var incomingLink by mutableStateOf<Pair<Long, String>?>(null)
    private var linkSequence = 0L
    private fun receiveLink(intent: Intent?) {
        intent?.dataString?.takeIf(::valid)?.let { incomingLink = (++linkSequence) to it }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveLink(intent)
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= 29) window.decorView.isForceDarkAllowed = false
        receiveLink(intent)
        val store = Store(this)
        val workIndex = WorkMagnetIndex(this)
        val observedWorks = mutableStateOf(workIndex.load())
        val y115Mirror = Y115Mirror(this)
        val mirrorState = mutableStateOf(Y115Snapshot())
        val mirrorPrefs = getSharedPreferences("y115_link", MODE_PRIVATE)
        val cardsJs = assets.open("extract_cards.js").bufferedReader().use { it.readText() }
        val detailsJs = assets.open("extract_details.js").bufferedReader().use { it.readText() }
        val extrasJs = assets.open("extract_detail_extras.js").bufferedReader().use { it.readText() }
        val extras = mutableStateOf<DetailExtras?>(null)
        val magnetsJs = assets.open("extract_magnets.js").bufferedReader().use { it.readText() }
        val navJs = assets.open("extract_navigation.js").bufferedReader().use { it.readText() }
        val filtersJs = assets.open("extract_filters.js").bufferedReader().use { it.readText() }
        val statusJs = assets.open("extract_status.js").bufferedReader().use { it.readText() }
        val directoryJs = assets.open("extract_directory.js").bufferedReader().use { it.readText() }
        val directory = mutableStateOf<SiteDirectory?>(null)
        val siteFilters = mutableStateOf<SiteFilters?>(null)
        val filterCache = PageCache<SiteFilters>()
        val listPrefs = getSharedPreferences("list_display", MODE_PRIVATE)
        val homeOptions = mutableStateOf<HomeOptions?>(null)
        val homeOptionsJs = assets.open("extract_home_options.js").bufferedReader().use { it.readText() }
        val structureJs = assets.open("diagnose_page_structure.js").bufferedReader().use { it.readText() }
        val paginationJs = assets.open("extract_pagination.js").bufferedReader().use { it.readText() }
        val homeChangesJs = assets.open("observe_home_changes.js").bufferedReader().use { it.readText() }
        fun expression(script: String) = script.trim().removeSuffix(";")
        val homeSnapshotJs = """
            (() => {
              const changed = ${expression(homeChangesJs)};
              if (!changed && !FORCE) return null;
              return JSON.stringify([
                ${expression(homeOptionsJs)}, ${expression(paginationJs)}, ${expression(cardsJs)}
              ]);
            })();
        """.trimIndent()
        val pagination = mutableStateOf<SitePagination?>(null)
        var failedMainFrame = false
        var parseSequence = 0
        val canGoBack = mutableStateOf(false)
        val canGoForward = mutableStateOf(false)
        val navPrefs = getSharedPreferences("navigation_cache", MODE_PRIVATE)
        val navigation = mutableStateOf<SiteNavigation?>(runCatching {
            navPrefs.getString("sections_v3", null)?.let { SiteNavigation.parse(it) }
        }.getOrNull())
        val movieList = mutableStateOf<MovieListing?>(null)
        val details = mutableStateOf<MovieDetails?>(null)
        val magnetList = mutableStateOf<List<Magnet>>(emptyList())
        val savedPages = mutableStateOf(store.pages("bookmarks"))
        val visits = mutableStateOf(store.pages("history"))
        val savedMagnets = mutableStateOf(store.magnets())
        val loading = mutableStateOf(false)
        val currentUrl = mutableStateOf(SITE)
        val scanInfo = mutableStateOf("")
        val imageFailures = mutableStateOf(0)
        val detailStatus = mutableStateOf("正在连接桌面网页...")
        val pageStatus = mutableStateOf("正在加载桌面网站...")
        val loginMode = mutableStateOf(false)
        val loginReturnUrl = mutableStateOf(SITE)
        var generation = 0
        fun decode(value: String): String? = runCatching { JSONArray("[" + value + "]").getString(0) }.getOrNull()
        lateinit var browser: WebView
        var pendingStructureReport: String? = null
        val saveStructureReport = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
        ) { destination ->
            val report = pendingStructureReport
            pendingStructureReport = null
            if (destination != null && report != null) {
                val success = runCatching {
                    contentResolver.openOutputStream(destination)?.use { stream ->
                        stream.write(report.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open destination")
                }.isSuccess
                android.widget.Toast.makeText(this, if (success) "诊断报告已保存" else "保存失败",
                    android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        fun exportStructureReport() {
            val url = browser.url ?: return
            if (!valid(url) || loading.value || loginMode.value || failedMainFrame || pendingStructureReport != null) {
                android.widget.Toast.makeText(this, "请先打开并加载普通网页", android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            val request = generation
            browser.evaluateJavascript(structureJs) { value ->
                if (request != generation || browser.url != url || loginMode.value || isDestroyed || isFinishing) return@evaluateJavascript
                val raw = decode(value)
                val report = raw?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
                if (report == null || report.optBoolean("excluded")) {
                    android.widget.Toast.makeText(this, "当前页面不支持结构报告", android.widget.Toast.LENGTH_SHORT).show()
                    return@evaluateJavascript
                }
                report.put("appVersion", BuildConfig.VERSION_NAME)
                report.put("revision", BuildConfig.BUILD_REVISION)
                report.put("mode", if (listPrefs.getBoolean("mobile_page", false)) "mobile" else "desktop")
                report.put("recognizedTabs", homeOptions.value?.takeIf { it.url == url }?.tabs?.size ?: 0)
                report.put("recognizedFilters", homeOptions.value?.takeIf { it.url == url }?.filters?.size ?: 0)
                report.put("recognizedSorting", homeOptions.value?.takeIf { it.url == url }?.sorting?.size ?: 0)
                pendingStructureReport = report.toString(2)
                saveStructureReport.launch("YJavDB-page-structure-" + System.currentTimeMillis() + ".json")
            }
        }
        fun refreshHomePage(force: Boolean = false) {
            val url = browser.url ?: return
            if (!valid(url) || !isHomeList(url) || loading.value || loginMode.value ||
                failedMainFrame || isDestroyed || isFinishing || url != currentUrl.value) return
            val request = generation
            browser.evaluateJavascript(homeSnapshotJs.replace("FORCE", force.toString())) { value ->
                if (request != generation || failedMainFrame ||
                    browser.url != url || loginMode.value || isDestroyed || isFinishing ||
                    value == "null") return@evaluateJavascript
                val raw = decode(value) ?: return@evaluateJavascript
                val (options, page, listing) = runCatching {
                    val data = JSONArray(raw)
                    Triple(HomeOptions.parse(data.getString(0)), SitePagination.parse(data.getString(1)),
                        MovieListing.parse(data.getString(2)))
                }.getOrNull() ?: return@evaluateJavascript
                if (options.url != url || page.url != url || listing.url != url) return@evaluateJavascript
                Snapshot.withMutableSnapshot {
                    homeOptions.value = options.copy(
                        tabs = options.tabs.filter { valid(it.url) },
                        filters = options.filters.filter { valid(it.url) },
                        sorting = options.sorting.filter { valid(it.url) }
                    )
                    pagination.value = page.copy(previous = page.previous.takeIf(::valid).orEmpty(),
                        next = page.next.takeIf(::valid).orEmpty(), pages = page.pages.filter { valid(it.url) })
                    movieList.value = listing
                    scanInfo.value = "已识别 ${listing.cards.size} 部影片；${listing.cards.count { it.cover.isBlank() }} 部缺少封面地址"
                }
            }
        }
        fun parsePage() {
            val url = browser.url ?: return
            if (!valid(url) || loginMode.value || failedMainFrame || isDestroyed || isFinishing) return
            val request = generation
            val sequence = ++parseSequence
            browser.evaluateJavascript(statusJs) { value ->
                if (request == generation && sequence == parseSequence && !failedMainFrame && browser.url == url) {
                    decode(value)?.let { raw ->
                        runCatching { org.json.JSONObject(raw) }.getOrNull()?.let { status ->
                            pageStatus.value = when {
                                status.optBoolean("challenge") ->
                                    "网站要求验证，请从右上角网页入口完成验证后返回"
                                status.optInt("movieCards") > 0 ->
                                    "桌面片单已加载 · " + status.optInt("movieCards") + " 项"
                                status.optInt("infoFields") > 0 ->
                                    "桌面详情已加载 · " + status.optInt("infoFields") + " 项资料"
                                status.optInt("directory") > 0 ->
                                    "桌面目录已加载 · " + status.optInt("directory") + " 项"
                                status.optInt("bodyLength") < 150 ->
                                    "桌面网页内容为空或仍在加载，可刷新重试"
                                else -> "桌面网页已加载，未发现适配内容：" + status.optString("title")
                            }
                        }
                    }
                }
            }
            store.history(url, browser.title ?: url)
            visits.value = store.pages("history")
            browser.evaluateJavascript(filtersJs) { value ->
                if (request == generation && sequence == parseSequence && !failedMainFrame && browser.url == url) {
                    decode(value)?.let { raw ->
                        runCatching { SiteFilters.parse(raw) }.getOrNull()?.takeIf { it.url == url }?.let {
                            val parsed = it.copy(groups = it.groups.map { group ->
                                group.copy(links = group.links.filter { link -> valid(link.url) })
                            }.filter { group -> group.links.isNotEmpty() })
                            if (parsed.groups.isNotEmpty() || siteFilters.value?.url != url) {
                                siteFilters.value = parsed
                                if (parsed.groups.isNotEmpty()) filterCache.put(url, parsed)
                            }
                            android.util.Log.d("YJavDB", "Category groups=${parsed.groups.size}, options=${parsed.groups.sumOf { it.links.size }}, depth=${parsed.groups.maxOfOrNull { it.path.size } ?: 0}")
                        }
                    }
                }
            }
            browser.evaluateJavascript(navJs) { value ->
                if (request == generation && sequence == parseSequence && !failedMainFrame && browser.url == url) {
                    decode(value)?.let { raw ->
                        runCatching { SiteNavigation.parse(raw) }.getOrNull()?.takeIf { it.url == url }?.let {
                            val fresh = it.copy(links = it.links.filter { link -> valid(link.url) },
                                categories = it.categories.filter { link -> valid(link.url) },
                                menu = it.menu.filter { link -> valid(link.url) })
                            if (fresh.links.isNotEmpty() || fresh.categories.isNotEmpty() || fresh.menu.isNotEmpty()) {
                                navigation.value = navigation.value?.merge(fresh) ?: fresh
                                navPrefs.edit().putString("sections_v3", navigation.value?.toJson()).apply()
                            }
                        }
                    }
                }
            }
            if (!isHomeList(url)) browser.evaluateJavascript(paginationJs) { value ->
                if (request == generation && sequence == parseSequence && !failedMainFrame && browser.url == url) {
                    decode(value)?.let { raw ->
                        runCatching { SitePagination.parse(raw) }.getOrNull()?.takeIf { it.url == url }?.let { page ->
                            pagination.value = page.copy(previous = page.previous.takeIf(::valid).orEmpty(),
                                next = page.next.takeIf(::valid).orEmpty(), pages = page.pages.filter { valid(it.url) })
                        }
                    }
                }
            }
            browser.evaluateJavascript(directoryJs) { value ->
                if (request == generation && sequence == parseSequence && !failedMainFrame && browser.url == url) {
                    decode(value)?.let { raw ->
                        runCatching { SiteDirectory.parse(raw) }.getOrNull()?.takeIf { it.url == url }?.let {
                            directory.value = it.copy(items = it.items.filter { item -> valid(item.url) })
                        }
                    }
                }
            }
            if (!isHomeList(url)) browser.evaluateJavascript(cardsJs) { value ->
                if (request == generation && sequence == parseSequence && !failedMainFrame && browser.url == url) {
                    decode(value)?.let { raw ->
                        runCatching { MovieListing.parse(raw) }.getOrNull()?.takeIf { it.url == url }?.let {
                            movieList.value = it
                            scanInfo.value = "已识别 ${it.cards.size} 部影片；${it.cards.count { card -> card.cover.isBlank() }} 部缺少封面地址"
                        }
                    }
                }
            }
            browser.evaluateJavascript(detailsJs) { value ->
                if (request != generation || sequence != parseSequence || failedMainFrame || browser.url != url) return@evaluateJavascript
                val raw = decode(value)
                val parsed = raw?.let { runCatching { MovieDetails.parse(it) }.getOrNull() }
                if (parsed != null && sameMoviePage(parsed.url, url)) {
                    details.value = parsed
                    detailStatus.value = if (parsed.code.isNotBlank() || parsed.actors.isNotBlank() ||
                        parsed.studio.isNotBlank() || parsed.releaseDate.isNotBlank() ||
                        parsed.duration.isNotBlank()) "桌面版影片资料已读取"
                    else "桌面网页已加载，但没有识别到影片字段；可重试或打开网页检查验证状态"
                } else {
                    detailStatus.value = "无法从当前桌面网页提取影片信息；请检查网页登录或重试"
                }
            }
            browser.evaluateJavascript(extrasJs) { value ->
                if (request == generation && sequence == parseSequence && !failedMainFrame && browser.url == url) {
                    decode(value)?.let { raw ->
                        runCatching { DetailExtras.parse(raw) }.getOrNull()?.takeIf { it.url == url }?.let {
                            extras.value = it
                        }
                    }
                }
            }
            browser.evaluateJavascript(magnetsJs) { value ->
                if (request == generation && sequence == parseSequence && !failedMainFrame && browser.url == url) {
                    decode(value)?.let { raw ->
                        runCatching {
                            val array = JSONArray(raw)
                            (0 until minOf(array.length(), 300)).mapNotNull { i ->
                                array.optJSONObject(i)?.let {
                                    Magnet(it.optString("uri"), it.optString("label"), it.optString("size"), url)
                                }
                            }
                        }.getOrNull()?.let { rows ->
                            observedWorks.value = workIndex.record(observedWorks.value, url, rows)
                            magnetList.value = MagnetTools.deduplicate(rows)
                        }
                    }
                }
            }
        }
        browser = createLightWebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = true
            // The hidden data WebView reads the full desktop DOM, while the user-facing
            // screen stays native and mobile sized. No separate scraping requests.
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.userAgentString = if (listPrefs.getBoolean("mobile_page", false))
                WebSettings.getDefaultUserAgent(this@CatalogActivity) else desktopUserAgent(this@CatalogActivity)
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString() ?: return true
                    return !valid(url)
                }
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    generation++
                    failedMainFrame = false
                    pagination.value = null
                    homeOptions.value = null
                    loading.value = true
                    detailStatus.value = "正在读取桌面版 JavDB 网页..."
                    pageStatus.value = "正在读取桌面网站..."
                    movieList.value = null
                    siteFilters.value = url?.let { filterCache[it] }
                    scanInfo.value = ""
                    extras.value = null
                    directory.value = null
                    details.value = null
                    magnetList.value = emptyList()
                }
                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    if (view == null || url == null || !valid(url) || view.url != url) return
                    canGoBack.value = view.canGoBack()
                    canGoForward.value = view.canGoForward()
                    if (loading.value || url == currentUrl.value) return
                    generation++
                    currentUrl.value = url
                    homeOptions.value = null
                    pagination.value = null
                    movieList.value = null
                    siteFilters.value = filterCache[url]
                    details.value = null
                    extras.value = null
                    directory.value = null
                    magnetList.value = emptyList()
                    scanInfo.value = ""
                    refreshHomePage(force = true)
                    parsePage()
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (view == null || url == null || view.url != url) return
                    loading.value = false
                    currentUrl.value = url
                    canGoBack.value = view.canGoBack()
                    canGoForward.value = view.canGoForward()
                    if (failedMainFrame) return
                    if (loginMode.value) return
                    detailStatus.value = "网页加载完成，正在解析桌面详情..."
                    refreshHomePage(force = true)
                    parsePage()
                    val expectedUrl = url
                    val expectedGeneration = generation
                    // Desktop pages may hydrate lists, filters or details after onPageFinished.
                    listOf(650L, 1750L, 3500L).forEach { delay ->
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            if (!isDestroyed && !isFinishing && expectedGeneration == generation && browser.url == expectedUrl &&
                                valid(expectedUrl.orEmpty())) parsePage()
                        }, delay)
                    }
                }
                override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?) {
                    if (request?.isForMainFrame == true) {
                        failedMainFrame = true
                        loading.value = false
                        detailStatus.value = "网页 HTTP ${errorResponse?.statusCode ?: 0}，资料未加载；请在网页模式检查"
                        pageStatus.value = detailStatus.value
                    }
                }
                override fun onReceivedError(view: WebView?, request: WebResourceRequest?,
                    error: WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        failedMainFrame = true
                        loading.value = false
                        detailStatus.value = "网页加载失败：${error?.description ?: "网络错误"}"
                        pageStatus.value = detailStatus.value
                    }
                }
            }
        }
        browser.loadUrl(incomingLink?.second ?: SITE)
        fun openSite(url: String) {
            if (valid(url)) browser.loadUrl(url)
        }
        fun openLogin() {
            if (!loginMode.value) {
                loginReturnUrl.value = browser.url?.takeIf { valid(it) && !it.contains("/login") } ?: SITE
                loginMode.value = true
            }
        }
        fun finishLogin() {
            CookieManager.getInstance().flush()
            loginMode.value = false
            browser.loadUrl(loginReturnUrl.value.takeIf { valid(it) } ?: SITE)
        }
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light) {
                var link115 by remember { mutableStateOf(mirrorPrefs.getBoolean("enabled", true)) }
                var hideOwned by remember { mutableStateOf(mirrorPrefs.getBoolean("hide_owned", false)) }
                var syncRequest by remember { mutableStateOf(0) }
                DisposableEffect(link115) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) syncRequest++
                        if (event == Lifecycle.Event.ON_STOP) mirrorState.value = Y115Snapshot(message = "等待重新同步")
                    }
                    val contentObserver = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) { syncRequest++ }
                    }
                    val registered = link115 && runCatching {
                        contentResolver.registerContentObserver(Y115Mirror.URI, true, contentObserver)
                    }.isSuccess
                    if (link115) lifecycle.addObserver(observer)
                    onDispose {
                        lifecycle.removeObserver(observer)
                        if (registered) contentResolver.unregisterContentObserver(contentObserver)
                    }
                }
                LaunchedEffect(link115, syncRequest) {
                    if (!link115) mirrorState.value = Y115Snapshot(message = "联动已关闭")
                    else {
                        val previous = mirrorState.value
                        val snapshot = withContext(Dispatchers.IO) { y115Mirror.sync(previous) }
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mirrorState.value = snapshot
                    }
                }
                val resourceState = ResourceState(observedWorks.value, if (link115) mirrorState.value else Y115Snapshot())
                CompositionLocalProvider(LocalResourceState provides resourceState) {
                var tab by remember { mutableStateOf(PageTab.HOME) }
                val gridStates = remember { PageCache<LazyGridState>() }
                var largeCover by remember { mutableStateOf(listPrefs.getBoolean("large_cover", false)) }
                var mobilePage by remember { mutableStateOf(listPrefs.getBoolean("mobile_page", false)) }
                var homeFiltersExpanded by remember { mutableStateOf(true) }
                var showSiteMenu by remember { mutableStateOf(false) }
                val siteExpansion = rememberSectionExpansion()
                val filterExpansion = rememberSectionExpansion()
                val tagPageScroll = rememberLazyListState()
                val filterSheetScroll = rememberLazyListState()
                var showMoreActions by remember { mutableStateOf(false) }
                var showDirectory by remember { mutableStateOf(true) }
                var search by remember { mutableStateOf("") }
                var selected by remember { mutableStateOf<MovieCard?>(null) }
                var webDetail by remember { mutableStateOf(false) }
                var webMode by remember { mutableStateOf(false) }
                var webAddress by remember { mutableStateOf("") }
                var showMagnets by remember { mutableStateOf(false) }
                var showFilters by remember { mutableStateOf(false) }
                LaunchedEffect(tab, webMode, selected, loginMode.value, currentUrl.value) {
                    if (tab != PageTab.HOME || webMode || selected != null || loginMode.value) return@LaunchedEffect
                    while (true) {
                        delay(750)
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) refreshHomePage()
                    }
                }
                fun showNativeRoute(url: String, resetDirectory: Boolean = false) {
                    val path = Uri.parse(url).path.orEmpty().trimEnd('/')
                    if (sameMoviePage(url, url)) {
                        if (selected?.url?.let { sameMoviePage(it, url) } != true) {
                            val info = details.value?.takeIf { sameMoviePage(it.url, url) }
                            selected = MovieCard(url, info?.title ?: "影片详情",
                                info?.code.orEmpty(), info?.cover.orEmpty())
                        }
                        return
                    }
                    val previousTab = tab
                    selected = null
                    tab = when {
                        isHomeList(url) -> PageTab.HOME
                        path == "/rankings" || path.startsWith("/rankings/") -> PageTab.RANK
                        previousTab == PageTab.SEARCH && path == "/search" -> PageTab.SEARCH
                        else -> PageTab.LIST
                    }
                    showDirectory = path == "/tags" &&
                        ((resetDirectory && Uri.parse(url).query.isNullOrEmpty()) ||
                            (!resetDirectory && previousTab == PageTab.LIST && showDirectory))
                }
                fun openCategory(url: String) {
                    if (!valid(url)) return
                    webMode = false
                    webDetail = false
                    showFilters = false
                    showNativeRoute(url, resetDirectory = true)
                    openSite(url)
                }
                fun openFilter(url: String) {
                    if (!valid(url) || loading.value || siteFilters.value?.url != currentUrl.value) return
                    val target = Uri.parse(url)
                    val source = Uri.parse(currentUrl.value)
                    // Filter chips on the tag page must stay within /tags.
                    if (source.path?.trimEnd('/') == "/tags" &&
                        target.path?.trimEnd('/') != "/tags") return
                    if (target.path?.startsWith("/actors") == true ||
                        target.path?.startsWith("/makers") == true ||
                        target.path?.startsWith("/directors") == true) return
                    val keepChooser = tab == PageTab.LIST && showDirectory &&
                        target.path?.trimEnd('/') == "/tags"
                    val keepSheet = showFilters
                    openCategory(url)
                    if (keepChooser) showDirectory = true
                    if (keepSheet) showFilters = true
                }
                fun openMovie(card: MovieCard) {
                    if (!valid(card.url)) return
                    webMode = false
                    webDetail = false
                    selected = card
                    details.value = null
                    extras.value = null
                    magnetList.value = emptyList()
                    openSite(card.url)
                }
                fun openWeb(url: String) {
                    if (!valid(url)) return
                    webMode = true
                    webAddress = url
                    showFilters = false
                    showSiteMenu = false
                    showMoreActions = false
                    if (browser.url != url) openSite(url)
                }
                fun nativePage(url: String) {
                    val target = url.takeIf(::valid) ?: SITE
                    webMode = false
                    webDetail = false
                    showFilters = false
                    if (!loading.value || browser.url != target) {
                        showNativeRoute(target, resetDirectory = target != currentUrl.value)
                    }
                    if (browser.url != target) openSite(target)
                }
                fun goBackInSite() {
                    if (browser.canGoBack()) browser.goBack() else openCategory(SITE)
                }
                LaunchedEffect(incomingLink) {
                    incomingLink?.let { (_, url) ->
                        if (loginMode.value) {
                            loginMode.value = false
                        }
                        nativePage(url)
                    }
                }
                LaunchedEffect(currentUrl.value) { webAddress = currentUrl.value }
                LaunchedEffect(currentUrl.value, loading.value, webMode, webDetail, loginMode.value) {
                    if (!loading.value && !webMode && !webDetail && !loginMode.value &&
                        (selected != null || tab != PageTab.SAVED && tab != PageTab.MINE) &&
                        valid(currentUrl.value)) {
                        showNativeRoute(currentUrl.value)
                    }
                }
                BackHandler(loginMode.value || webMode || webDetail || selected != null ||
                    tab != PageTab.HOME || canGoBack.value && currentUrl.value != SITE) {
                    when {
                        loginMode.value -> finishLogin()
                        webMode || webDetail -> {
                            if (browser.canGoBack()) browser.goBack()
                            else nativePage(browser.url ?: currentUrl.value)
                        }
                        selected != null -> goBackInSite()
                        tab == PageTab.LIST && !showDirectory &&
                            Uri.parse(currentUrl.value).path?.trimEnd('/') == "/tags" -> showDirectory = true
                        tab == PageTab.SAVED || tab == PageTab.MINE ||
                            tab == PageTab.LIST && showDirectory -> openCategory(SITE)
                        else -> goBackInSite()
                    }
                }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(if (loginMode.value) "JavDB 账号登录" else if (webMode || webDetail) "网页浏览" else if (selected == null) tab.title else "影片详情", fontWeight = FontWeight.Bold) },
                            navigationIcon = {
                                if (loginMode.value) IconButton(onClick = { finishLogin() }) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = "返回 App")
                                } else if (webMode || webDetail) IconButton(onClick = { nativePage(browser.url ?: currentUrl.value) }) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = "返回原生界面")
                                } else if (selected != null) IconButton(onClick = { goBackInSite() }) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                                } else IconButton(onClick = { showSiteMenu = true }) {
                                    Icon(Icons.Default.Menu, contentDescription = "网站栏目")
                                }
                            },
                            actions = {
                                if (!loginMode.value) {
                                    if (webMode) IconButton(onClick = { nativePage(browser.url ?: currentUrl.value) }) {
                                        Icon(Icons.Default.ViewAgenda, contentDescription = "原生显示")
                                    }
                                    if (selected != null && !webMode) IconButton(onClick = { if (webDetail) nativePage(browser.url ?: currentUrl.value) else webDetail = true }) {
                                        Icon(if (webDetail) Icons.Default.ViewAgenda else Icons.Default.Language,
                                            contentDescription = "切换网页显示")
                                    }
                                    if (!webMode && selected == null && (tab == PageTab.LIST || tab == PageTab.RANK || tab == PageTab.HOME)) {
                                        IconButton(onClick = { showFilters = true }) {
                                            Icon(Icons.Default.Tune, contentDescription = "分类筛选")
                                        }
                                    }
                                    if (!webMode && selected == null) IconButton(onClick = { tab = PageTab.SEARCH }) {
                                        Icon(Icons.Default.Search, contentDescription = "搜索")
                                    }
                                    Box {
                                        IconButton(onClick = { showMoreActions = true }) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
                                        }
                                        DropdownMenu(expanded = showMoreActions, onDismissRequest = { showMoreActions = false }) {
                                            DropdownMenuItem(text = { Text("JavDB 登录") },
                                                onClick = { showMoreActions = false; openLogin() },
                                                leadingIcon = { Icon(Icons.Default.AccountCircle, null) })
                                            DropdownMenuItem(text = { Text("浏览完整网页") },
                                                onClick = { showMoreActions = false; openWeb(currentUrl.value) },
                                                leadingIcon = { Icon(Icons.Default.OpenInBrowser, null) })
                                            DropdownMenuItem(text = { Text("导出网页结构诊断") },
                                                enabled = !loading.value,
                                                onClick = { showMoreActions = false; exportStructureReport() },
                                                leadingIcon = { Icon(Icons.Default.Info, null) })
                                            DropdownMenuItem(text = { Text("刷新数据") },
                                                onClick = { showMoreActions = false; browser.reload() },
                                                leadingIcon = { Icon(Icons.Default.Refresh, null) })
                                            if (selected != null) DropdownMenuItem(text = { Text("磁力资源") },
                                                onClick = { showMoreActions = false; showMagnets = true },
                                                leadingIcon = { Icon(Icons.Default.Link, null) })
                                        }
                                    }
                                }
                            }
                        )
                    },
                    bottomBar = {
                        if (!loginMode.value && !webMode && selected == null) NavigationBar(modifier = Modifier.height(64.dp)) {
                            PageTab.entries.filter { it != PageTab.SEARCH }.forEach { item ->
                                NavigationBarItem(
                                    selected = tab == item,
                                    onClick = {
                                        tab = item
                                        when (item) {
                                            PageTab.HOME -> openSite(SITE)
                                            PageTab.LIST -> {
                                                showDirectory = true
                                                openSite(SITE + "tags")
                                            }
                                            PageTab.RANK -> {
                                                showDirectory = false
                                                openSite(SITE + "rankings")
                                            }
                                            else -> Unit
                                        }
                                    },
                                    icon = {
                                        Icon(when (item) {
                                            PageTab.HOME -> Icons.Default.Home
                                            PageTab.LIST -> Icons.Default.GridView
                                            PageTab.RANK -> Icons.Default.EmojiEvents
                                            PageTab.SEARCH -> Icons.Default.Search
                                            PageTab.SAVED -> Icons.Default.Bookmark
                                            PageTab.MINE -> Icons.Default.Person
                                        }, contentDescription = item.title)
                                    },
                                    label = { Text(item.title) }
                                )
                            }
                        }
                    }
                ) { insets ->
                    Column(Modifier.fillMaxSize().padding(insets)) {
                        if (loading.value && !loginMode.value) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if ((webMode || webDetail) && !loginMode.value) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                IconButton(enabled = canGoBack.value, onClick = { browser.goBack() }) {
                                    Icon(Icons.Default.ChevronLeft, "网页后退")
                                }
                                IconButton(enabled = canGoForward.value, onClick = { browser.goForward() }) {
                                    Icon(Icons.Default.ChevronRight, "网页前进")
                                }
                                OutlinedTextField(webAddress, { webAddress = it }, singleLine = true,
                                    modifier = Modifier.weight(1f), label = { Text("网址") })
                                TextButton(onClick = {
                                    val value = webAddress.trim()
                                    openWeb(if (valid(value)) value else SITE + "search?q=" + Uri.encode(value))
                                }, enabled = webAddress.isNotBlank()) { Text("前往") }
                                IconButton(onClick = { browser.reload() }) { Icon(Icons.Default.Refresh, "刷新") }
                            }
                        }
                        // One persistent WebView keeps login cookies and performs only user-driven page loading.
                        AndroidView(
                            factory = { browser },
                            modifier = if (!loginMode.value && (webMode || selected != null && webDetail))
                                Modifier.fillMaxWidth().weight(1f)
                            else Modifier.fillMaxWidth().height(1.dp)
                        )
                        if (loginMode.value) {
                            OfficialLoginPanel(
                                loginUrl = SITE + "login",
                                isAllowed = ::valid,
                                onDone = ::finishLogin,
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                        } else if (webMode || selected != null && webDetail) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val url = currentUrl.value
                                val saved = savedPages.value.any { it.url == url }
                                OutlinedButton(onClick = {
                                    if (store.hasBookmark(url)) store.removeBookmark(url)
                                    else store.bookmark(url, browser.title ?: selected?.title ?: url)
                                    savedPages.value = store.pages("bookmarks")
                                }, modifier = Modifier.weight(1f), enabled = valid(url)) {
                                    Icon(if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (saved) "已收藏" else "收藏")
                                }
                                OutlinedButton(onClick = {
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, url)
                                    }
                                    startActivity(Intent.createChooser(share, "分享"))
                                }, enabled = valid(url)) { Text("分享") }
                                Button(onClick = { showMagnets = true }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Link, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("磁力")
                                }
                            }
                        } else if (selected != null) {
                            val movie = selected!!
                            val info = details.value?.takeIf { sameMoviePage(it.url, movie.url) }
                            FullDetailScreen(
                                movie = movie,
                                info = info,
                                extras = extras.value?.takeIf { sameMoviePage(it.url, movie.url) },
                                detailStatus = detailStatus.value,
                                onRetry = { browser.reload() },
                                magnetCount = magnetList.value.size,
                                bookmarked = savedPages.value.any { it.url == movie.url },
                                userAgent = browser.settings.userAgentString,
                                onBookmark = {
                                    if (store.hasBookmark(movie.url)) store.removeBookmark(movie.url)
                                    else store.bookmark(movie.url, info?.title ?: movie.title)
                                    savedPages.value = store.pages("bookmarks")
                                },
                                onMagnets = { showMagnets = true },
                                onWebsite = { url -> if (valid(url)) openWeb(url) },
                                onCategory = { url -> openCategory(url) },
                                onRelated = { card -> openMovie(card) }
                            )

                        } else when (tab) {
                            PageTab.HOME, PageTab.LIST, PageTab.RANK -> {
                                Column {
                                    if (tab == PageTab.LIST && showDirectory) {
                                        LazyColumn(Modifier.fillMaxSize(), state = tagPageScroll,
                                            contentPadding = PaddingValues(bottom = 20.dp)) {
                                            item {
                                                MobilePortal(currentUrl.value, navigation.value, siteFilters.value,
                                                    rankingMode = false, expansion = filterExpansion, onOpen = { link ->
                                                        val isTags = Uri.parse(currentUrl.value).path?.trimEnd('/') == "/tags"
                                                        if (isTags && Uri.parse(link).path?.trimEnd('/') == "/tags")
                                                            openFilter(link)
                                                        else if (!isTags) openCategory(link)
                                                    },
                                                    onFilters = { showFilters = true },
                                                    onPrimary = { link ->
                                                        if (!loading.value) {
                                                            openCategory(link)
                                                            if (Uri.parse(link).path?.trimEnd('/') == "/tags") showDirectory = true
                                                        }
                                                    })
                                                Button(onClick = { showDirectory = false },
                                                    enabled = !loading.value && siteFilters.value?.url == currentUrl.value,
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                                                    Text("查看筛选结果")
                                                }
                                            }
                                        }
                                    } else {
                                    if (tab == PageTab.HOME) {
                                        val options = homeOptions.value?.takeIf { it.url == currentUrl.value }
                                        HomeListControls(
                                            options = options,
                                            fallback = siteFilters.value?.takeIf { it.url == currentUrl.value },
                                            loading = loading.value,
                                            expanded = homeFiltersExpanded,
                                            onExpand = { homeFiltersExpanded = it },
                                            largeCover = largeCover,
                                            onCover = {
                                                largeCover = it
                                                listPrefs.edit().putBoolean("large_cover", it).apply()
                                            },
                                            onOpen = { url ->
                                                if (!loading.value && valid(url)) openSite(url)
                                            },
                                            onMenu = { showSiteMenu = true },
                                            onAllOptions = { showFilters = true },
                                            onWebOptions = { openWeb(currentUrl.value) },
                                            mobilePage = mobilePage,
                                            onMobilePage = {
                                                if (mobilePage != it && !loading.value) {
                                                    mobilePage = it
                                                    listPrefs.edit().putBoolean("mobile_page", it).apply()
                                                    filterCache.clear()
                                                    browser.settings.userAgentString = if (it)
                                                        WebSettings.getDefaultUserAgent(this@CatalogActivity)
                                                    else desktopUserAgent(this@CatalogActivity)
                                                    browser.reload()
                                                }
                                            }
                                        )
                                    }
                                    if (tab == PageTab.LIST || tab == PageTab.RANK) {
                                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            AssistChip(onClick = { showFilters = true },
                                                label = { Text("筛选 / 排序") },
                                                leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(16.dp)) })
                                            // Show only active criteria here. Showing the first
                                            // ten arbitrary tags confuses categories with filters.
                                            siteFilters.value?.groups.orEmpty()
                                                .flatMap { it.links }
                                                .filter { it.selected }
                                                .distinctBy { it.url }
                                                .forEach { item ->
                                                    FilterChip(selected = true,
                                                        onClick = { openFilter(item.url) },
                                                        label = { Text(item.title, maxLines = 1) })
                                                }
                                            if (Uri.parse(currentUrl.value).path == "/tags" &&
                                                !Uri.parse(currentUrl.value).query.isNullOrEmpty()) {
                                                AssistChip(onClick = { openCategory(SITE + "tags") },
                                                    label = { Text("清除条件") })
                                            }
                                        }
                                    }
                                    if (scanInfo.value.isNotBlank() && imageFailures.value > 0) {
                                        Text(scanInfo.value, style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                    }
                                    val cards = movieList.value?.takeIf { it.url == currentUrl.value }
                                        ?.cards.orEmpty().filter { valid(it.url) }
                                        .filterNot { hideOwned && resourceState.flags(it.url).owned }
                                    val entityEntries = directory.value?.takeIf { it.url == currentUrl.value }
                                        ?.items.orEmpty()
                                    val pageControls = pagination.value?.takeIf { it.url == currentUrl.value }
                                    if (pageControls != null && (pageControls.previous.isNotEmpty() ||
                                        pageControls.next.isNotEmpty() || pageControls.pages.isNotEmpty())) {
                                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(onClick = { openSite(pageControls.previous) },
                                                enabled = !loading.value && pageControls.previous.isNotEmpty()) { Text("上一页") }
                                            pageControls.pages.forEach { page ->
                                                TextButton(onClick = { openSite(page.url) }, enabled = !loading.value) { Text(page.title) }
                                            }
                                            TextButton(onClick = { openSite(pageControls.next) },
                                                enabled = !loading.value && pageControls.next.isNotEmpty()) { Text("下一页") }
                                        }
                                    }
                                    val gridKey = currentUrl.value + if (cards.isEmpty()) "#directory" else "#list"
                                    val gridState = remember(gridKey) {
                                        gridStates[gridKey] ?: LazyGridState().also { gridStates.put(gridKey, it) }
                                    }
                                    if (cards.isEmpty() && entityEntries.isNotEmpty()) {
                                        NativeDirectoryGrid(
                                            entries = entityEntries,
                                            currentUrl = currentUrl.value,
                                            userAgent = browser.settings.userAgentString,
                                            onOpen = { openCategory(it) },
                                            modifier = Modifier.weight(1f),
                                            state = gridState
                                        )
                                    } else if (cards.isEmpty()) Text(pageStatus.value,
                                        modifier = Modifier.padding(16.dp))
                                    else LazyVerticalGrid(columns = GridCells.Fixed(if (largeCover) 1 else 3),
                                        state = gridState,
                                        contentPadding = PaddingValues(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(cards, key = { it.url }) { movie ->
                                            PosterCard(movie, browser.settings.userAgentString, onImageFailure = { imageFailures.value++ }, largeCover = largeCover) { openMovie(movie) }
                                        }
                                        item {
                                            OutlinedButton(
                                                enabled = !loading.value && valid((pageControls?.next ?: movieList.value?.nextUrl).orEmpty()),
                                                onClick = { (pageControls?.next ?: movieList.value?.nextUrl)?.let(::openSite) }
                                            ) { Text("下一页") }
                                        }
                                    }
                                    }
                                }
                            }
                            PageTab.SEARCH -> Column(Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedTextField(search, { search = it }, singleLine = true,
                                    label = { Text("番号 / 演员 / 关键词") }, modifier = Modifier.fillMaxWidth())
                                Button(onClick = {
                                    if (search.isNotBlank()) {
                                        openSite(SITE.trimEnd('/') + "/search?q=" + Uri.encode(search.trim()))
                                        showDirectory = false
                                        tab = PageTab.LIST
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("搜索") }
                                Text("使用网站自身的搜索结果，不执行后台批量抓取。")
                            }
                            PageTab.SAVED -> {
                                LaunchedEffect(tab) { savedPages.value = store.pages("bookmarks") }
                                LazyColumn(contentPadding = PaddingValues(16.dp)) {
                                    items(savedPages.value.filterNot { hideOwned && resourceState.flags(it.url).owned }, key = { it.url }) { item ->
                                        ListItem(headlineContent = { Text(item.title) },
                                            supportingContent = { Text(item.url, maxLines = 1) },
                                            trailingContent = { ResourceBadges(resourceState.flags(item.url)) },
                                            modifier = Modifier.clickable {
                                                if (sameMoviePage(item.url, item.url)) openMovie(MovieCard(item.url, item.title, "", ""))
                                                else openCategory(item.url)
                                            })
                                    }
                                }
                            }
                            PageTab.MINE -> {
                                LaunchedEffect(tab) {
                                    visits.value = store.pages("history")
                                    savedMagnets.value = store.magnets()
                                }
                                LazyColumn(contentPadding = PaddingValues(16.dp)) {
                                    item {
                                        ListItem(
                                            headlineContent = { Text("JavDB 账号") },
                                            supportingContent = { Text("通过官方登录页登录或刷新会话") },
                                            leadingContent = { Icon(Icons.Default.AccountCircle, contentDescription = null) },
                                            trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                                            modifier = Modifier.clickable { openLogin() }
                                        )
                                    }
                                    item {
                                        ListItem(headlineContent = { Text("Y115 联动") },
                                            supportingContent = { Text(mirrorState.value.message) },
                                            trailingContent = { Switch(checked = link115, onCheckedChange = {
                                                link115 = it
                                                mirrorPrefs.edit().putBoolean("enabled", it).apply()
                                            }) })
                                        ListItem(headlineContent = { Text("隐藏 115 已有资源") },
                                            trailingContent = { Switch(checked = hideOwned, enabled = link115, onCheckedChange = {
                                                hideOwned = it
                                                mirrorPrefs.edit().putBoolean("hide_owned", it).apply()
                                            }) })
                                        TextButton(enabled = link115, onClick = { syncRequest++ }) { Text("刷新 Y115 索引") }
                                    }
                                    item {
                                        ListItem(headlineContent = { Text("版本信息") },
                                            supportingContent = { Text(BuildConfig.VERSION_NAME + " · " + BuildConfig.BUILD_BRANCH + " · " + BuildConfig.BUILD_REVISION) })
                                    }
                                    item {
                                        ListItem(headlineContent = { Text("清除网页缓存") },
                                            modifier = Modifier.clickable { browser.clearCache(true) })
                                        ListItem(headlineContent = { Text("清除分类缓存") },
                                            modifier = Modifier.clickable {
                                                navigation.value = null
                                                filterCache.clear()
                                                navPrefs.edit().remove("sections_v1").remove("sections_v2").remove("sections_v3").apply()
                                                browser.reload()
                                            })
                                    }
                                    item { Text("磁力库 · " + savedMagnets.value.size, style = MaterialTheme.typography.titleLarge) }
                                    items(savedMagnets.value) { item ->
                                        ListItem(headlineContent = { Text(item.label, maxLines = 2) },
                                            supportingContent = { Text(item.size) },
                                            modifier = Modifier.clickable {
                                                getSystemService(ClipboardManager::class.java)
                                                    .setPrimaryClip(ClipData.newPlainText("Magnet", item.uri))
                                            })
                                    }
                                    item { Text("浏览历史", style = MaterialTheme.typography.titleLarge) }
                                    items(visits.value.take(30)) { item ->
                                        ListItem(headlineContent = { Text(item.title, maxLines = 1) },
                                            trailingContent = { ResourceBadges(resourceState.flags(item.url)) },
                                            modifier = Modifier.clickable { openWeb(item.url) })
                                    }
                                }
                            }
                        }
                    }
                }
                if (showSiteMenu) {
                    NativeSiteMenu(navigation = navigation.value, expansion = siteExpansion,
                        onOpen = { url ->
                            showSiteMenu = false
                            openCategory(url)
                        },
                        onDismiss = { showSiteMenu = false })
                }
                if (showFilters) {
                    ModalBottomSheet(onDismissRequest = { showFilters = false }) {
                        val groups = siteFilters.value?.groups.orEmpty()
                        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
                            Text("网站分类与筛选", style = MaterialTheme.typography.titleLarge)
                            Text("点击标签应用或取消条件；已选标签会显示高亮。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            if (groups.isEmpty()) {
                                Text("当前网页没有检测到分类控件。可打开网站分类页后返回，或使用网页模式。",
                                    modifier = Modifier.padding(vertical = 12.dp))
                            }
                            LazyColumn(Modifier.weight(1f), state = filterSheetScroll) {
                                item {
                                    CategoryFilterGroups(groups, currentUrl.value.substringBefore('?').trimEnd('/'),
                                        filterExpansion, ::openFilter)
                                }
                            }
                            Button(onClick = {
                                showFilters = false
                                openWeb(currentUrl.value)
                            }, modifier = Modifier.fillMaxWidth()) { Text("在网站查看全部筛选项") }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
                if (showMagnets) {
                    val origin = currentUrl.value.takeIf { valid(it) }
                    val magnets = magnetList.value.filter { origin != null && it.pageUrl == origin }
                    var selectedMagnet by remember { mutableStateOf<Magnet?>(null) }
                    var openError by remember { mutableStateOf(false) }
                    ModalBottomSheet(onDismissRequest = {
                        selectedMagnet = null
                        showMagnets = false
                    }) {
                        Column(Modifier.fillMaxWidth().fillMaxHeight(0.80f).padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("磁力资源 · ${magnets.size}", style = MaterialTheme.typography.titleLarge)
                            if (magnets.isEmpty()) {
                                Text("当前影片暂无可读取的磁力链接。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                items(magnets, key = { it.uri }) { magnet ->
                                    ListItem(
                                        headlineContent = { Text(magnet.label.ifBlank { "磁力链接" }, maxLines = 3) },
                                        trailingContent = {
                                            Icon(Icons.Default.ChevronRight, contentDescription = "打开操作")
                                        },
                                        modifier = Modifier.clickable {
                                            selectedMagnet = magnet
                                            openError = false
                                        }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    selectedMagnet?.let { magnet ->
                        AlertDialog(
                            onDismissRequest = { selectedMagnet = null },
                            title = { Text("磁力链接") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(magnet.label.ifBlank { "请选择操作" }, maxLines = 4)
                                    ResourceBadges(ResourceFlags(LtxMetadata.qualified(magnet),
                                        MagnetTools.hash(magnet.uri)?.let { resourceState.mirror.owns(it) } == true))
                                    if (link115) TextButton(onClick = {
                                        val target = Intent(Intent.ACTION_VIEW, Uri.parse(magnet.uri)).apply {
                                            setPackage(Y115Mirror.PACKAGE)
                                            addCategory(Intent.CATEGORY_BROWSABLE)
                                        }
                                        try {
                                            startActivity(target)
                                            selectedMagnet = null
                                            showMagnets = false
                                        } catch (_: android.content.ActivityNotFoundException) { openError = true }
                                    }) { Text("使用 Y115 打开") }
                                    if (openError) Text(
                                        "未找到能够打开磁力链接的应用，请先安装支持磁力链接的客户端，或复制链接。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error)
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(magnet.uri)).apply {
                                        addCategory(Intent.CATEGORY_BROWSABLE)
                                    }
                                    try {
                                        startActivity(intent)
                                        selectedMagnet = null
                                        showMagnets = false
                                    } catch (_: android.content.ActivityNotFoundException) {
                                        openError = true
                                    }
                                }) { Text("打开") }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    getSystemService(ClipboardManager::class.java).setPrimaryClip(
                                        ClipData.newPlainText("Magnet", magnet.uri))
                                    selectedMagnet = null
                                }) { Text("复制") }
                            }
                        )
                    }
                }
                }
            }
        }
    }
}

@Composable
internal fun CoverImage(url: String, referrer: String, userAgent: String, title: String,
                       modifier: Modifier = Modifier, onFailure: () -> Unit = {}, workUrl: String? = null) {
    val context = LocalContext.current
    var failed by remember(url) { mutableStateOf(false) }
    val request = remember(url, referrer, userAgent) {
        if (!url.startsWith("https://")) null else ImageRequest.Builder(context)
            .data(url)
            .setHeader("Referer", referrer.takeIf { valid(it) } ?: SITE)
            .setHeader("User-Agent", userAgent)
            .build()
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceVariant) {}
        if (request != null) {
            AsyncImage(
                model = request, contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = {
                    failed = true
                    onFailure()
                },
                onSuccess = { failed = false })
        }
        if (request == null || failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.BrokenImage, contentDescription = "封面暂不可用",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("暂无封面", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (workUrl != null) ResourceBadges(LocalResourceState.current.flags(workUrl),
            Modifier.align(Alignment.TopEnd).padding(4.dp))
    }
}

@Composable
internal fun ResourceBadges(flags: ResourceFlags, modifier: Modifier = Modifier) {
    if (!flags.ltx && !flags.owned) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (flags.ltx) Surface(color = Color(0xFF405C95), shape = RoundedCornerShape(5.dp)) {
            Text("LTX", color = Color.White, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
        }
        if (flags.owned) Surface(color = Color(0xFF287A43), shape = RoundedCornerShape(5.dp)) {
            Text("115", color = Color.White, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
        }
    }
}

@Composable
private fun PosterCard(movie: MovieCard, userAgent: String, onImageFailure: () -> Unit, largeCover: Boolean = false, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp)) {
        CoverImage(url = movie.cover, referrer = movie.url, userAgent = userAgent,
            title = movie.title, modifier = Modifier.fillMaxWidth().aspectRatio(if (largeCover) 1.45f else 0.70f),
            onFailure = onImageFailure, workUrl = movie.url)
        Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            Text(movie.code.ifBlank { "影片" }, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(movie.title, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
