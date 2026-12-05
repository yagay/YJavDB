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
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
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

private val light = lightColorScheme(primary = Color(0xFF4A8C2A), background = Color(0xFFFDFDF8))
private val dark = darkColorScheme(primary = Color(0xFF7CC24A), background = Color(0xFF121410))

private enum class PageTab(val title: String) {
    HOME("首页"), LIST("分类"), RANK("排行"), SEARCH("搜索"), SAVED("收藏"), MINE("我的")
}

class CatalogActivity : ComponentActivity() {
    private var incomingLink by mutableStateOf<Pair<Long, String>?>(null)
    private var linkSequence = 0L
    private var controller: CatalogWebController? = null
    private var linkController: Y115LinkController? = null
    override fun onResume() { super.onResume(); linkController?.resume() }
    override fun onStop() { linkController?.pause(); super.onStop() }
    override fun onDestroy() { controller?.destroy(); controller = null; linkController = null; super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) {
        controller?.currentRoute()?.takeIf(::valid)?.let { outState.putString("catalog_route", it) }
        super.onSaveInstanceState(outState)
    }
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
        if (savedInstanceState == null) receiveLink(intent)
        val listPrefs = getSharedPreferences("list_display", MODE_PRIVATE)
        val navPrefs = getSharedPreferences("navigation_cache", MODE_PRIVATE)
        val diagnostics = CatalogDiagnostics()
        val model = ViewModelProvider(this)[CatalogPageModel::class.java]
        model.initialize(this, listPrefs.getBoolean("mobile_page", false))
        val repository = CatalogDataRepository(this, lifecycleScope, diagnostics)
        repository.refresh()
        val link = Y115LinkController(this, lifecycleScope, diagnostics)
        linkController = link
        val positions = CatalogPositionStore(this)
        val imageFailures = mutableIntStateOf(0)
        val loginMode = mutableStateOf(false)
        val loginReturnUrl = mutableStateOf(SITE)
        val structureJs = assets.open("diagnose_page_structure.js").bufferedReader().use { it.readText() }
        val web = CatalogWebController(this, lifecycleScope, model,
            { listPrefs.getBoolean("mobile_page", false) }, { loginMode.value }, diagnostics,
            onSnapshot = { snapshot ->
                if (snapshot.kind == PageKind.DETAIL) repository.observe(snapshot)
                model.state.value.navigation?.let {
                    val raw = it.toJson()
                    if (navPrefs.getString("sections_v4", null) != raw)
                        navPrefs.edit().putString("sections_v4", raw).apply()
                }
            },
            onVisit = { url, title -> repository.visit(url, title) }, onRendererRetry = { recreate() })
        controller = web
        val browser = web.webView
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
            val current = model.state.value
            if (!valid(url) || current.loading || loginMode.value || pendingStructureReport != null) {
                android.widget.Toast.makeText(this, "请先打开并加载普通网页", android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            browser.evaluateJavascript(structureJs) { value ->
                if (browser.url != url || loginMode.value || isDestroyed || isFinishing) return@evaluateJavascript
                val report = runCatching { org.json.JSONObject(JSONArray("[$value]").getString(0)) }.getOrNull()
                    ?: org.json.JSONObject()
                report.put("appVersion", BuildConfig.VERSION_NAME)
                report.put("revision", BuildConfig.BUILD_REVISION)
                report.put("mode", if (listPrefs.getBoolean("mobile_page", false)) "mobile" else "desktop")
                report.put("recognizedTabs", model.state.value.snapshot?.home?.tabs?.size ?: 0)
                report.put("recognizedFilters", model.state.value.snapshot?.filters?.groups?.size ?: 0)
                report.put("events", diagnostics.export())
                pendingStructureReport = report.toString(2)
                saveStructureReport.launch("YJavDB-diagnostics-" + System.currentTimeMillis() + ".json")
            }
        }
        web.open(incomingLink?.second ?: savedInstanceState?.getString("catalog_route")?.takeIf(::valid) ?: SITE)
        fun openSite(url: String) { if (valid(url)) web.open(url) }
        fun openLogin() {
            if (!loginMode.value) {
                loginReturnUrl.value = browser.url?.takeIf { valid(it) && !it.contains("/login") } ?: SITE
                web.pauseParsing()
                loginMode.value = true
            }
        }
        fun finishLogin() {
            CookieManager.getInstance().flush()
            model.clear(clearNavigation = true)
            navPrefs.edit().remove("sections_v4").apply()
            loginMode.value = false
            web.open(loginReturnUrl.value.takeIf { valid(it) } ?: SITE)
        }
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light) {
                val page by model.state.collectAsState()
                val db by repository.state.collectAsState()
                val linked by link.state.collectAsState()
                val link115 = linked.settings.enabled
                val hideOwned = linked.settings.hideOwned
                val resourceState = ResourceState(db.works, if (link115) linked.mirror else Y115Snapshot())
                CompositionLocalProvider(LocalResourceState provides resourceState) {
                var tab by remember { mutableStateOf(PageTab.HOME) }
                val gridStates = remember { PageCache<LazyGridState>() }
                var coverColumns by remember { mutableIntStateOf(listPrefs.getInt("cover_columns", if (listPrefs.getBoolean("large_cover", false)) 1 else 3).coerceIn(1, 3)) }
                val largeCover = coverColumns == 1
                var mobilePage by remember { mutableStateOf(listPrefs.getBoolean("mobile_page", false)) }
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
                LaunchedEffect(tab, webMode, selected, loginMode.value, page.url) {
                    if (tab != PageTab.HOME || webMode || selected != null || loginMode.value) return@LaunchedEffect
                    while (true) {
                        delay(1500)
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) web.poll()
                    }
                }
                fun showNativeRoute(url: String, resetDirectory: Boolean = false) {
                    val path = Uri.parse(url).path.orEmpty().trimEnd('/')
                    if (sameMoviePage(url, url)) {
                        if (selected?.url?.let { sameMoviePage(it, url) } != true) {
                            val info = page.snapshot?.details?.takeIf { sameMoviePage(it.url, url) }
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
                    val current = model.state.value
                    val snapshot = current.snapshot?.takeIf { it.url == current.url }
                    if (current.loading || !CategoryRepository.canOpen(snapshot, current.url, url)) return
                    val target = Uri.parse(url)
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
                    repository.remember(card)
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
                    if (!page.loading || browser.url != target) {
                        showNativeRoute(target, resetDirectory = target != page.url)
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
                LaunchedEffect(page.url) { webAddress = page.url }
                LaunchedEffect(page.url, page.loading, webMode, webDetail, loginMode.value) {
                    if (!page.loading && !webMode && !webDetail && !loginMode.value &&
                        (selected != null || tab != PageTab.SAVED && tab != PageTab.MINE) &&
                        valid(page.url)) {
                        showNativeRoute(page.url)
                    }
                }
                BackHandler(loginMode.value || webMode || webDetail || selected != null ||
                    tab != PageTab.HOME || page.canGoBack && page.url != SITE) {
                    when {
                        loginMode.value -> finishLogin()
                        webMode || webDetail -> {
                            if (browser.canGoBack()) browser.goBack()
                            else nativePage(browser.url ?: page.url)
                        }
                        selected != null -> goBackInSite()
                        tab == PageTab.LIST && !showDirectory &&
                            Uri.parse(page.url).path?.trimEnd('/') == "/tags" -> showDirectory = true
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
                                if (page.rendererGone) IconButton(onClick = web::reload) {
                                    Icon(Icons.Default.Refresh, "恢复网页")
                                } else if (loginMode.value) IconButton(onClick = { finishLogin() }) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = "返回 App")
                                } else if (webMode || webDetail) IconButton(onClick = { nativePage(browser.url ?: page.url) }) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = "返回原生界面")
                                } else if (selected != null) IconButton(onClick = { goBackInSite() }) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                                } else IconButton(onClick = { showSiteMenu = true }) {
                                    Icon(Icons.Default.Menu, contentDescription = "网站栏目")
                                }
                            },
                            actions = {
                                if (!loginMode.value && !page.rendererGone) {
                                    if (webMode) IconButton(onClick = { nativePage(browser.url ?: page.url) }) {
                                        Icon(Icons.Default.ViewAgenda, contentDescription = "原生显示")
                                    }
                                    if (selected != null && !webMode) IconButton(onClick = { if (webDetail) nativePage(browser.url ?: page.url) else webDetail = true }) {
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
                                                onClick = { showMoreActions = false; openWeb(page.url) },
                                                leadingIcon = { Icon(Icons.Default.OpenInBrowser, null) })
                                            DropdownMenuItem(text = { Text("导出应用诊断") },
                                                enabled = !page.loading,
                                                onClick = { showMoreActions = false; exportStructureReport() },
                                                leadingIcon = { Icon(Icons.Default.Info, null) })
                                            DropdownMenuItem(text = { Text("刷新数据") },
                                                onClick = { showMoreActions = false; web.reload() },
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
                        if (!page.rendererGone && !loginMode.value && !webMode && selected == null) NavigationBar(modifier = Modifier.height(64.dp)) {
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
                        if (page.loading && !loginMode.value) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (!page.rendererGone && (webMode || webDetail) && !loginMode.value) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                IconButton(enabled = page.canGoBack, onClick = { browser.goBack() }) {
                                    Icon(Icons.Default.ChevronLeft, "网页后退")
                                }
                                IconButton(enabled = page.canGoForward, onClick = { browser.goForward() }) {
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
                        if (!page.rendererGone) AndroidView(
                            factory = { browser },
                            modifier = if (!loginMode.value && (webMode || selected != null && webDetail))
                                Modifier.fillMaxWidth().weight(1f)
                            else Modifier.fillMaxWidth().height(1.dp)
                        )
                        if (page.rendererGone) {
                            CatalogEmptyState(false, page.error, page.pageStatus, Modifier.weight(1f), web::reload)
                        } else if (loginMode.value) {
                            OfficialLoginPanel(
                                loginUrl = SITE + "login",
                                isAllowed = ::valid,
                                onDone = ::finishLogin,
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                        } else if (webMode || selected != null && webDetail) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val url = page.url
                                val saved = db.bookmarks.any { it.url == url }
                                OutlinedButton(onClick = {
                                    repository.toggleBookmark(url, browser.title ?: selected?.title ?: url, selected)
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
                            val info = page.snapshot?.details?.takeIf { sameMoviePage(it.url, movie.url) }
                            FullDetailScreen(
                                movie = movie,
                                info = info,
                                extras = page.snapshot?.extras?.takeIf { sameMoviePage(it.url, movie.url) },
                                detailStatus = page.detailStatus,
                                onRetry = web::reload,
                                magnetCount = page.snapshot?.takeIf { sameMoviePage(it.url, movie.url) }?.magnets.orEmpty().size,
                                bookmarked = db.bookmarks.any { it.url == movie.url },
                                userAgent = browser.settings.userAgentString,
                                onBookmark = {
                                    repository.toggleBookmark(movie.url, info?.title ?: movie.title, movie)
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
                                                MobilePortal(page.url, page.navigation, page.snapshot?.filters,
                                                    rankingMode = false, expansion = filterExpansion, onOpen = { link ->
                                                        val isTags = Uri.parse(page.url).path?.trimEnd('/') == "/tags"
                                                        if (isTags && Uri.parse(link).path?.trimEnd('/') == "/tags")
                                                            openFilter(link)
                                                        else if (!isTags) openCategory(link)
                                                    },
                                                    onFilters = { showFilters = true },
                                                    onPrimary = { link ->
                                                        if (!page.loading) {
                                                            openCategory(link)
                                                            if (Uri.parse(link).path?.trimEnd('/') == "/tags") showDirectory = true
                                                        }
                                                    })
                                                Button(onClick = { showDirectory = false },
                                                    enabled = !page.loading && page.snapshot?.url == page.url,
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                                                    Text("查看筛选结果")
                                                }
                                            }
                                        }
                                    } else {
                                    if (tab == PageTab.HOME) {
                                        val options = page.snapshot?.home?.takeIf { it.url == page.url }
                                        HomeListControls(
                                            options = options,
                                            fallback = page.snapshot?.filters?.takeIf { it.url == page.url },
                                            loading = page.loading,
                                            columns = coverColumns,
                                            onOpen = { url -> if (!page.loading && valid(url)) openSite(url) },
                                            onAllOptions = { showFilters = true }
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
                                            page.snapshot?.filters?.groups.orEmpty()
                                                .flatMap { it.links }
                                                .filter { it.selected }
                                                .distinctBy { it.url }
                                                .forEach { item ->
                                                    FilterChip(selected = true,
                                                        onClick = { openFilter(item.url) },
                                                        label = { Text(item.title, maxLines = 1) })
                                                }
                                            if (Uri.parse(page.url).path == "/tags" &&
                                                !Uri.parse(page.url).query.isNullOrEmpty()) {
                                                AssistChip(onClick = { openCategory(SITE + "tags") },
                                                    label = { Text("清除条件") })
                                            }
                                        }
                                    }
                                    if (page.snapshot?.listing?.let { "已识别 ${it.cards.size} 项" }.orEmpty().isNotBlank() && imageFailures.value > 0) {
                                        Text(page.snapshot?.listing?.let { "已识别 ${it.cards.size} 项" }.orEmpty(), style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                    }
                                    val allCards = page.snapshot?.listing?.takeIf { it.url == page.url }
                                        ?.cards.orEmpty().filter { valid(it.url) }
                                    val cards = allCards.filterNot { hideOwned && resourceState.flags(it.url).owned }
                                    val entityEntries = page.snapshot?.directory?.takeIf { it.url == page.url }
                                        ?.items.orEmpty()
                                    val pageControls = page.snapshot?.pagination?.takeIf { it.url == page.url }
                                    val gridKey = page.url + if (cards.isEmpty() && entityEntries.isNotEmpty()) "#directory" else "#list:$coverColumns"
                                    val gridState = remember(gridKey) {
                                        gridStates[gridKey] ?: positions.restore(gridKey).also { gridStates.put(gridKey, it) }
                                    }
                                    if (!page.loading && (cards.isNotEmpty() || entityEntries.isNotEmpty()))
                                        RememberGridPosition(gridKey, gridState, positions)
                                    if (cards.isEmpty() && entityEntries.isNotEmpty()) {
                                        NativeDirectoryGrid(
                                            entries = entityEntries,
                                            currentUrl = page.url,
                                            userAgent = browser.settings.userAgentString,
                                            onOpen = { openCategory(it) },
                                            modifier = Modifier.weight(1f),
                                            state = gridState
                                        )
                                        PageNavigation(pageControls, page.snapshot?.listing?.nextUrl, page.loading,
                                            { url -> if (valid(url)) openSite(url) })
                                    } else if (cards.isEmpty()) {
                                        CatalogEmptyState(page.loading, page.error, if (allCards.isNotEmpty()) "当前资源均已隐藏" else page.pageStatus, Modifier.weight(1f), web::reload)
                                        PageNavigation(pageControls, page.snapshot?.listing?.nextUrl, page.loading,
                                            { url -> if (valid(url)) openSite(url) })
                                    } else LazyVerticalGrid(columns = GridCells.Fixed(coverColumns),
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        state = gridState,
                                        contentPadding = PaddingValues(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(cards, key = { it.url }) { movie ->
                                            PosterCard(movie, browser.settings.userAgentString, onImageFailure = { imageFailures.value++ }, largeCover = largeCover) { openMovie(movie) }
                                        }
                                        item(span = { GridItemSpan(maxLineSpan) }) {
                                            Column {
                                                PageNavigation(pageControls, page.snapshot?.listing?.nextUrl, page.loading,
                                                    { url -> if (valid(url)) openSite(url) })
                                                val scrollScope = rememberCoroutineScope()
                                                TextButton(onClick = { scrollScope.launch { gridState.animateScrollToItem(0) } },
                                                    modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("返回顶部") }
                                            }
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
                                LaunchedEffect(tab) { repository.refresh() }
                                LazyColumn(contentPadding = PaddingValues(16.dp)) {
                                    items(db.bookmarks.filterNot { hideOwned && resourceState.flags(it.url).owned }, key = { it.url }) { item ->
                                        SavedPageRow(item, browser.settings.userAgentString) {
                                            if (sameMoviePage(item.url, item.url)) openMovie(MovieCard(item.url, item.title, item.code, item.cover))
                                            else openCategory(item.url)
                                        }
                                    }
                                }
                            }
                            PageTab.MINE -> {
                                LaunchedEffect(tab) { repository.refresh() }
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
                                        Y115SettingsPanel(linked, link::update, link::refresh)
                                    }
                                    item {
                                        Text("高级设置", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
                                        WebModeSetting(mobilePage, { value ->
                                            if (mobilePage != value && !page.loading) {
                                                mobilePage = value
                                                listPrefs.edit().putBoolean("mobile_page", value).apply()
                                                navPrefs.edit().remove("sections_v4").apply()
                                                web.switchMode()
                                            }
                                        }, page.loading)
                                        ListItem(headlineContent = { Text("版本信息") },
                                            supportingContent = { Text(BuildConfig.VERSION_NAME + " · " + BuildConfig.BUILD_BRANCH + " · " + BuildConfig.BUILD_REVISION) })
                                    }
                                    item {
                                        ListItem(headlineContent = { Text("清除网页缓存") },
                                            modifier = Modifier.clickable { browser.clearCache(true); model.clear(); web.reload() })
                                        ListItem(headlineContent = { Text("清除分类缓存") },
                                            modifier = Modifier.clickable {
                                                model.clear(clearNavigation = true)
                                                navPrefs.edit().remove("sections_v1").remove("sections_v2").remove("sections_v3").remove("sections_v4").apply()
                                                web.reload()
                                            })
                                    }
                                    item { Text("磁力库 · " + db.magnets.size, style = MaterialTheme.typography.titleLarge) }
                                    items(db.magnets) { item ->
                                        ListItem(headlineContent = { Text(item.label, maxLines = 2) },
                                            supportingContent = { Text(item.size) },
                                            modifier = Modifier.clickable {
                                                getSystemService(ClipboardManager::class.java)
                                                    .setPrimaryClip(ClipData.newPlainText("Magnet", item.uri))
                                            })
                                    }
                                    item { Text("浏览历史", style = MaterialTheme.typography.titleLarge) }
                                    items(db.history.take(30), key = { it.url }) { item ->
                                        SavedPageRow(item, browser.settings.userAgentString) {
                                            if (sameMoviePage(item.url, item.url)) openMovie(MovieCard(item.url, item.title, item.code, item.cover))
                                            else openCategory(item.url)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (showSiteMenu) {
                    NativeSiteMenu(navigation = page.navigation, expansion = siteExpansion,
                        onOpen = { url ->
                            showSiteMenu = false
                            openCategory(url)
                        },
                        onDismiss = { showSiteMenu = false })
                }
                if (showFilters) {
                    ModalBottomSheet(onDismissRequest = { showFilters = false }) {
                        val groups = CategoryRepository.groups(page.snapshot?.takeIf { it.url == page.url })
                        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
                            Text("网站分类与筛选", style = MaterialTheme.typography.titleLarge)
                            Text("点击标签应用或取消条件；已选标签会显示高亮。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            LazyColumn(Modifier.weight(1f), state = filterSheetScroll,
                                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                item {
                                    ListDisplayOptions(coverColumns) { value ->
                                        coverColumns = value
                                        listPrefs.edit().putInt("cover_columns", value).apply()
                                    }
                                }
                                item {
                                    CategoryFilterGroups(groups, page.url.substringBefore('?').trimEnd('/'),
                                        filterExpansion, ::openFilter, enabled = !page.loading)
                                }
                            }
                            Button(onClick = {
                                showFilters = false
                                openWeb(page.url)
                            }, modifier = Modifier.fillMaxWidth()) { Text("在网站查看全部筛选项") }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
                if (showMagnets) {
                    val origin = page.url.takeIf { valid(it) }
                    val magnets = page.snapshot?.magnets.orEmpty().filter { origin != null && it.pageUrl == origin }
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
                                    TextButton(onClick = { repository.saveMagnet(magnet) }) { Text("收藏链接") }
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

