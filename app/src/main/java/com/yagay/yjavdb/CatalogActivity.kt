@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yagay.yjavdb

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlin.coroutines.resume
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

private val light = lightColorScheme(primary = Color(0xFF4A8C2A), background = Color(0xFFFDFDF8))
private val dark = darkColorScheme(primary = Color(0xFF7CC24A), background = Color(0xFF121410))

internal enum class PageTab(val title: String) {
    HOME("首页"), LIST("分类"), HISTORY("历史"), RANK("排行"), SEARCH("搜索"), SAVED("收藏"), MINE("我的")
}

class CatalogActivity : ComponentActivity() {
    private var incomingLink by mutableStateOf<Pair<Long, String>?>(null)
    private var linkSequence = 0L
    private var launcherEntry by mutableStateOf<Pair<Long, String>?>(null)
    private var positionStore: CatalogPositionStore? = null
    private var controller: CatalogWebController? = null
    private var linkController: Y115LinkController? = null
    private var logs: CatalogDiagnostics? = null
    private var accountSession: AccountSession? = null
    override fun onResume() { super.onResume(); logs?.event("app_resume"); linkController?.resume() }
    override fun onStop() { positionStore?.flush(); logs?.event("app_stop"); accountSession?.scheduleFlush(3); linkController?.pause(); super.onStop() }
    override fun onDestroy() { logs?.event("app_destroy"); accountSession?.scheduleFlush(4); controller?.destroy(); controller = null; linkController = null; super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) {
        positionStore?.flush()
        controller?.currentRoute()?.takeIf(::valid)?.let { outState.putString("catalog_route", it) }
        super.onSaveInstanceState(outState)
    }
    private fun receiveLink(intent: Intent?) {
        intent?.dataString?.takeIf(::valid)?.let { incomingLink = (++linkSequence) to it }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            val prefs = getSharedPreferences("startup_filter", MODE_PRIVATE)
            val filter = DefaultFilter.restore(prefs.getString("url",null),prefs.getString("label",null))
            // The launcher may reuse the Activity; restore the exact saved page, not page one.
            BrowseResumeStore(this).launcherRoute(filter)?.let { launcherEntry = (++linkSequence) to it }
        } else receiveLink(intent)
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= 29) window.decorView.isForceDarkAllowed = false
        if (savedInstanceState == null) receiveLink(intent)
        val listPrefs = getSharedPreferences("list_display", MODE_PRIVATE)
        val navPrefs = getSharedPreferences("navigation_cache", MODE_PRIVATE)
        val startupPrefs = getSharedPreferences("startup_filter", MODE_PRIVATE)
        val browseResume = BrowseResumeStore(this)
        val resumeBrowsing = mutableStateOf(browseResume.enabled())
        val savedFilter = mutableStateOf(DefaultFilter.restore(
            startupPrefs.getString("url", null), startupPrefs.getString("label", null)))
        fun saveDefaultFilter(value: DefaultFilter?) {
            val editor = startupPrefs.edit()
            if (value == null) editor.remove("url").remove("label")
            else editor.putString("url", value.url).putString("label", value.label)
            // A user explicitly requesting persistence must see only a committed result.
            val written = editor.commit()
            val verified = DefaultFilter.restore(startupPrefs.getString("url",null),startupPrefs.getString("label",null))
            val success = written && verified == value
            if (success) {
                savedFilter.value = verified
                // Explicitly changing the startup filter takes priority over an old browsing session.
                browseResume.clear()
            }
            logs?.event("default_filter_save","success" to success.asLog(),"configured" to (value != null).asLog())
            android.widget.Toast.makeText(this,
                if (!success) "默认筛选保存失败，请重试" else if (value == null) "已取消默认筛选" else "默认筛选已保存",
                android.widget.Toast.LENGTH_SHORT).show()
        }
        val diagnostics = CatalogDiagnostics.get(this)
        logs = diagnostics
        val session = AccountSession(this, diagnostics)
        accountSession = session
        diagnostics.event("app_create", "restored" to (savedInstanceState != null).asLog(), "sdk" to android.os.Build.VERSION.SDK_INT)
        val model = ViewModelProvider(this)[CatalogPageModel::class.java]
        val retained = model.retainedInProcess()
        model.initialize(this, listPrefs.getBoolean("mobile_page", false))
        val repository = CatalogDataRepository(this, lifecycleScope, diagnostics)
        val preview = ResourcePreviewController(this, lifecycle, lifecycleScope, session, repository, diagnostics)
        repository.refresh()
        val link = Y115LinkController(this, lifecycleScope, diagnostics, repository::rememberOwned)
        linkController = link
        val positions = CatalogPositionStore(this, diagnostics)
        positionStore = positions
        val loginMode = mutableStateOf(false)
        val loginFinishing = mutableStateOf(false)
        val loginReturnUrl = mutableStateOf(SITE)
        val web = CatalogWebController(this, lifecycleScope, model,
            { listPrefs.getBoolean("mobile_page", false) }, { loginMode.value }, diagnostics, session,
            onSnapshot = { snapshot ->
                if (snapshot.kind == PageKind.DETAIL && !snapshot.blocked) {
                    repository.observe(snapshot,link.state.value.mirror)
                    if (!snapshot.magnetRows.isNullOrEmpty()) link.enterDetail(snapshot.url)
                } else link.leaveDetail()
                model.state.value.navigation?.let {
                    val raw = it.toJson()
                    if (navPrefs.getString("sections_v4", null) != raw)
                        navPrefs.edit().putString("sections_v4", raw).apply()
                }
            },
            onVisit = { url, title -> repository.visit(url, title) }, onRendererRetry = { recreate() })
        controller = web
        val browser = web.webView
        val reports = CatalogReportExporter(this, model, browser, diagnostics,
            { listPrefs.getBoolean("mobile_page", false) }, { loginMode.value })
        fun exportStructureReport() = reports.export()
        val previousList = browseResume.lastRoute()
        val initialRoute = BrowseResumePolicy.startup(incomingLink?.second,
            savedInstanceState?.getString("catalog_route"), savedFilter.value, retained, resumeBrowsing.value, previousList)
        val restoringList = !retained && incomingLink == null && resumeBrowsing.value && previousList == initialRoute
        val applyingDefault = !retained && incomingLink == null && !restoringList && savedFilter.value?.url == initialRoute
        diagnostics.event("browse_resume_start","restored" to restoringList.asLog())
        // The cold start has already consumed the initial deep link; don't replay it in Compose.
        incomingLink = null
        web.open(initialRoute)
        diagnostics.event("startup_filter", "configured" to (savedFilter.value != null).asLog(),
            "applied" to applyingDefault.asLog(), "retained" to retained.asLog())
        fun openSite(url: String) { if (valid(url)) web.open(url) }
        fun openLogin() {
            if (!loginMode.value) {
                diagnostics.event("login_open")
                loginReturnUrl.value = browser.url?.takeIf { valid(it) && !it.contains("/login") } ?: SITE
                preview.suspendForLogin()
                link.leaveDetail()
                web.pauseParsing()
                loginMode.value = true
            }
        }
        fun finishLogin() {
            if (!loginMode.value || loginFinishing.value) return
            loginFinishing.value = true
            diagnostics.event("login_return")
            lifecycleScope.launch {
                try {
                    session.flush(5)
                    if (!loginMode.value || isDestroyed || isFinishing) return@launch
                    session.checking()
                    preview.accountChanged()
                    model.clear(clearNavigation = true)
                    navPrefs.edit().remove("sections_v4").apply()
                    loginMode.value = false
                    web.open(loginReturnUrl.value.takeIf { valid(it) } ?: SITE)
                } finally { loginFinishing.value = false }
            }
        }
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light) {
                val page by model.state.collectAsState()
                val db by repository.state.collectAsState()
                val linked by link.state.collectAsState()
                val accountStatus by session.status.collectAsState()
                val link115 = linked.settings.enabled
                val hideOwned = linked.settings.hideOwned
                val resourceSettings by preview.settings.collectAsState()
                val resourceState = remember(db.works, db.ownedEvidence, linked.mirror, linked.settings) {
                    ResourceState(db.works, linked.mirror.copy(allowedLocations = linked.settings.locations()),
                        db.ownedEvidence, link115)
                }
                LaunchedEffect(page.url) { if (SitePolicy.kind(page.url) != PageKind.DETAIL) link.leaveDetail() }
                var hideVisited by remember { mutableStateOf(listPrefs.getBoolean("hide_visited",false)) }
                var ltxMode by remember { mutableStateOf(runCatching { HistoryPresence.valueOf(listPrefs.getString("filter_ltx","ANY") ?: "ANY") }.getOrDefault(HistoryPresence.ANY)) }
                var onlyOwned by remember { mutableStateOf(listPrefs.getBoolean("filter_only_owned",false)) }
                var onlyVisited by remember { mutableStateOf(listPrefs.getBoolean("filter_only_visited",false)) }
                val ownedMode = if (!link115) HistoryPresence.ANY else if (hideOwned) HistoryPresence.NO else if (onlyOwned) HistoryPresence.YES else HistoryPresence.ANY
                val visitedMode = if (hideVisited) HistoryPresence.NO else if (onlyVisited) HistoryPresence.YES else HistoryPresence.ANY
                fun setLtxMode(value: HistoryPresence) {
                    ltxMode = value
                    listPrefs.edit().putString("filter_ltx",value.name).apply()
                }
                fun setOwnedMode(value: HistoryPresence) {
                    onlyOwned = value == HistoryPresence.YES
                    listPrefs.edit().putBoolean("filter_only_owned",onlyOwned).apply()
                    if (linked.settings.hideOwned != (value == HistoryPresence.NO))
                        link.update(linked.settings.copy(hideOwned = value == HistoryPresence.NO))
                }
                fun setVisitedMode(value: HistoryPresence) {
                    hideVisited = value == HistoryPresence.NO
                    onlyVisited = value == HistoryPresence.YES
                    listPrefs.edit().putBoolean("hide_visited",hideVisited).putBoolean("filter_only_visited",onlyVisited).apply()
                }
                var autoSkipEnabled by remember { mutableStateOf(listPrefs.getBoolean("auto_skip_hidden",true)) }
                var autoSkipLimit by remember { mutableIntStateOf(listPrefs.getInt("auto_skip_limit",10).coerceIn(1,20)) }
                val visibility = remember(visitedMode,db.visitedWorks,ownedMode,ltxMode,resourceState) {
                    CatalogVisibility(visitedMode == HistoryPresence.NO,db.visitedWorks,ownedMode == HistoryPresence.NO,
                        resourceState, ltxMode, ownedMode == HistoryPresence.YES, visitedMode == HistoryPresence.YES)
                }
                var visitedStyle by remember { mutableStateOf(listPrefs.getBoolean("visited_style",true)) }
                var visitedOpacity by remember { mutableIntStateOf(listPrefs.getInt("visited_opacity",65).coerceIn(30,100)) }
                var swipeDetails by remember { mutableStateOf(listPrefs.getBoolean("detail_swipe",true)) }
                var crossPageDetails by remember { mutableStateOf(listPrefs.getBoolean("detail_cross_page",true)) }
                val visitedAppearance = remember(db.visitedWorks,visitedStyle,visitedOpacity) { VisitedAppearance(db.visitedWorks,visitedStyle,visitedOpacity) }
                CompositionLocalProvider(LocalResourceState provides resourceState, LocalCatalogDiagnostics provides diagnostics,
                    LocalVisitedAppearance provides visitedAppearance) {
                val ui = rememberSaveable(saver = CatalogUiState.Saver) { CatalogUiState() }
                var tab by ui.tab
                var coverColumns by remember { mutableIntStateOf(listPrefs.getInt("cover_columns", if (listPrefs.getBoolean("large_cover", false)) 1 else 3).coerceIn(1, 3)) }
                var mobilePage by remember { mutableStateOf(listPrefs.getBoolean("mobile_page", false)) }
                var showSiteMenu by ui.showSiteMenu
                val siteExpansion = rememberSectionExpansion()
                val filterExpansion = rememberSectionExpansion()
                val tagPageScroll = rememberLazyListState()
                var showDirectory by ui.showDirectory
                var search by ui.search
                var selected by ui.selected
                var detailSequence by remember { mutableStateOf<DetailBrowseSession?>(null) }
                var sequenceId by remember { mutableIntStateOf(0) }
                var pendingNextRoute by remember { mutableStateOf<String?>(null) }
                var nextPageError by remember { mutableStateOf<String?>(null) }
                var savedAnchor by remember { mutableStateOf<String?>(null) }
                var historyAnchor by remember { mutableStateOf<String?>(null) }
                var historyOwned by rememberSaveable { mutableStateOf(HistoryPresence.ANY.name) }
                var historyLtx by rememberSaveable { mutableStateOf(HistoryPresence.ANY.name) }
                var historySort by remember { mutableStateOf(HistorySort.restore(listPrefs.getString("history_sort",null))) }
                var historyRandomSeed by remember {
                    mutableLongStateOf(listPrefs.getLong("history_random_seed", kotlin.random.Random.nextLong()))
                }
                LaunchedEffect(historyRandomSeed) {
                    listPrefs.edit().putLong("history_random_seed",historyRandomSeed).apply()
                }
                val historyGrid = rememberLazyGridState()
                fun clearSequence(){detailSequence=null;pendingNextRoute=null;nextPageError=null}
                var webDetail by ui.webDetail
                var webMode by ui.webMode
                var webAddress by ui.webAddress
                var showMagnets by ui.showMagnets
                val detailResourceKey = selected?.url?.let(::workKey)
                var autoMagnetsHandled by remember(detailResourceKey) { mutableStateOf(false) }
                var autoMagnetsOnly by remember(detailResourceKey) { mutableStateOf(false) }
                fun showAllMagnets() {
                    autoMagnetsHandled = true
                    autoMagnetsOnly = false
                    showMagnets = true
                }
                var selectedMagnet by remember(page.url, selected?.url) { mutableStateOf<Magnet?>(null) }
                fun closeMagnets() {
                    selectedMagnet = null
                    showMagnets = false
                }
                fun openMagnet(magnet: Magnet) {
                    diagnostics.event("resource_select")
                    val origin = magnet.pageUrl.takeIf { workKey(it) != null }
                        ?: selected?.url?.takeIf { workKey(it) != null }
                    if (origin != null) repository.rememberOpenedMagnet(magnet.copy(pageUrl = origin))
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(magnet.uri)).apply {
                        addCategory(Intent.CATEGORY_BROWSABLE)
                    }
                    try {
                        // No package restriction or custom chooser: Android resolves the target,
                        // respecting the user's default handler and showing its resolver if needed.
                        startActivity(intent)
                        diagnostics.event("resource_open_external")
                        closeMagnets()
                    } catch (_: android.content.ActivityNotFoundException) {
                        diagnostics.event("resource_open_failed")
                        android.widget.Toast.makeText(this@CatalogActivity,
                            "没有可打开磁力的应用，长按链接可复制", android.widget.Toast.LENGTH_LONG).show()
                    } catch (_: SecurityException) {
                        diagnostics.event("resource_open_failed")
                        android.widget.Toast.makeText(this@CatalogActivity,
                            "无法打开磁力链接，长按链接可复制", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                fun magnetOptions(magnet: Magnet) {
                    diagnostics.event("resource_long_press")
                    selectedMagnet = magnet
                }
                var showFilters by ui.showFilters
                var skip by remember { mutableStateOf(AutoSkipSession()) }
                var foreground by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
                DisposableEffect(lifecycle) {
                    val observer = LifecycleEventObserver { _, _ -> foreground=lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }
                fun resetSkip(){skip=AutoSkipSession()}
                fun stopSkip(){skip=skip.stop("已手动停止自动翻页")}
                fun manualListOpen(url:String){resetSkip();openSite(url)}
                fun manualRefresh(){resetSkip();web.reload()}
                LaunchedEffect(ltxMode,ownedMode,visitedMode,autoSkipEnabled,autoSkipLimit){resetSkip()}
                val skipAllowed=autoSkipEnabled&&visibility.hasFilters&&selected==null&&!webMode&&!webDetail&&
                    !loginMode.value&&!showFilters&&!showSiteMenu&&!showMagnets&&foreground&&
                    tab in setOf(PageTab.HOME,PageTab.LIST,PageTab.RANK)&&!(tab==PageTab.LIST&&showDirectory)
                LaunchedEffect(skipAllowed,page,visibility,skip,autoSkipLimit) {
                    if(!skipAllowed||skip.stopped||page.loading)return@LaunchedEffect
                    if(page.error!=null||page.rendererGone||page.stale||page.snapshot?.blocked==true){
                        if(skip.count>0)skip=skip.stop("网络或网站异常，已停止自动翻页")
                        return@LaunchedEffect
                    }
                    if(skip.expected!=null&&skip.expected!=page.url){skip=skip.stop("页面地址发生跳转，已停止自动翻页");return@LaunchedEffect}
                    if(!page.freshSnapshot)return@LaunchedEffect
                    val snapshot=page.snapshot?.takeIf{it.url==page.url&&!it.blocked}?:return@LaunchedEffect
                    val listing=snapshot.listing?:return@LaunchedEffect
                    val all=listing.cards.filter{valid(it.url)}
                    if(all.isEmpty()){
                        if(skip.count>0)skip=skip.stop("网站没有返回影片，已停止自动翻页")
                        return@LaunchedEffect
                    }
                    if(visibility.cards(all).isNotEmpty()){
                        if(skip.count>0)resetSkip()
                        return@LaunchedEffect
                    }
                    val next=skip.advance(page.url,listOf(listing.nextUrl,snapshot.pagination?.next.orEmpty()),autoSkipLimit)
                    if(next.stopped){skip=next;return@LaunchedEffect}
                    // Avoid back-to-back requests; cancellation follows UI, route and lifecycle changes.
                    delay(650)
                    if(model.state.value.url!=page.url||model.state.value.loading||!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return@LaunchedEffect
                    skip=next
                    diagnostics.event("auto_skip_hidden_page","count" to next.count)
                    next.expected?.let{openSite(it)}
                }
                LaunchedEffect(tab, webMode, selected, loginMode.value, page.url) {
                    if (tab != PageTab.HOME || webMode || selected != null || loginMode.value) return@LaunchedEffect
                    while (true) {
                        delay(1500)
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) web.poll()
                    }
                }
                fun showNativeRoute(url: String, resetDirectory: Boolean = false, defaultResults: Boolean = false) {
                    val decision = resolveNativeRoute(url, tab, showDirectory, selected, page.snapshot?.details, resetDirectory)
                    val host = ui.filterHost.value
                    val inlineResult = host != null && decision.selected == null &&
                        SitePolicy.kind(url) in setOf(PageKind.HOME, PageKind.LIST)
                    ui.applyRoute(when {
                        inlineResult -> decision.copy(tab = host!!, showDirectory = false)
                        defaultResults -> decision.copy(showDirectory = false)
                        else -> decision
                    })
                }
                fun openDefaultHome() {
                    val target = DefaultFilter.homeRoute(savedFilter.value)
                    resetSkip()
                    clearSequence()
                    ui.enterNative()
                    showNativeRoute(target, resetDirectory = true, defaultResults = savedFilter.value != null)
                    diagnostics.event("default_filter_home","configured" to (savedFilter.value != null).asLog())
                    if (model.state.value.url != target || browser.url != target || model.state.value.error != null)
                        openSite(target)
                }
                LaunchedEffect(Unit) {
                    if (applyingDefault || restoringList) {
                        ui.enterNative()
                        showNativeRoute(initialRoute, resetDirectory = true, defaultResults = true)
                    } else if (!retained) {
                        // Hydrate native presentation for cold-start external destinations too.
                        ui.enterNative()
                        showNativeRoute(initialRoute, resetDirectory = true)
                    }
                }
                var startupCheck by remember { mutableStateOf(applyingDefault) }
                LaunchedEffect(page.url, page.loading, page.snapshot, page.error) {
                    if (startupCheck && !page.loading && (page.snapshot != null || page.error != null)) {
                        startupCheck = false
                        val matched = DefaultFilter.sameDestination(page.url, initialRoute)
                        diagnostics.event("startup_filter_result","routeMatch" to matched.asLog(),
                            "blocked" to (page.snapshot?.blocked == true).asLog(),
                            "error" to (page.error != null).asLog())
                        if (!matched) android.widget.Toast.makeText(this@CatalogActivity,
                            "默认筛选地址发生跳转，已保留保存的条件",android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                fun openCategory(url: String) {
                    diagnostics.event("category_open", "kind" to SitePolicy.kind(url).ordinal)
                    if (!valid(url)) return
                    resetSkip()
                    clearSequence()
                    ui.enterNative()
                    showNativeRoute(url, resetDirectory = true)
                    openSite(url)
                }
                fun openFilter(url: String) {
                    val current = model.state.value
                    val snapshot = current.snapshot?.takeIf { it.url == current.url && !it.blocked }
                    val tabLink = snapshot?.home?.tabs.orEmpty().any { !it.disabled && it.url == url } &&
                        valid(url) && isHomeList(url)
                    if (current.loading || snapshot == null ||
                        (!tabLink && !CategoryRepository.canOpen(snapshot, current.url, url))) {
                        diagnostics.event("filter_rejected", "loading" to current.loading.asLog())
                        return
                    }
                    if (url == current.url) return
                    diagnostics.event("filter_apply")
                    resetSkip()
                    positions.resetForFilter(url)
                    web.beginFilter(url, snapshot)
                    ui.filterHost.value = tab
                    showDirectory = false
                    openSite(url)
                }
                fun resetInlineFilters() {
                    setLtxMode(HistoryPresence.ANY)
                    setOwnedMode(HistoryPresence.ANY)
                    setVisitedMode(HistoryPresence.ANY)
                    resetSkip()
                    val target = when (tab) {
                        PageTab.HOME -> SITE
                        PageTab.RANK -> SITE + "rankings"
                        else -> SITE + "tags"
                    }
                    val current = model.state.value
                    if (current.url != target && !current.loading) {
                        ui.filterHost.value = tab
                        showDirectory = false
                        positions.resetForFilter(target)
                        openSite(target)
                    }
                }
                fun loadDetail(card:MovieCard){
                    if(workKey(card.url)==null)return
                    ui.enterNative(keepFilterHost = true)
                    selected=card
                    repository.remember(card)
                    openSite(card.url)
                }
                fun openMovie(card: MovieCard) {
                    if(workKey(card.url)==null)return
                    clearSequence()
                    diagnostics.event("detail_open")
                    loadDetail(card)
                }
                fun openFromSequence(card:MovieCard,session:DetailBrowseSession){
                    if(session.indexOf(card.url)<0){openMovie(card);return}
                    clearSequence()
                    detailSequence=session;sequenceId++
                    diagnostics.event("detail_sequence_open","count" to session.entries.size)
                    positions.flush()
                    loadDetail(card)
                }
                fun openListMovie(card:MovieCard){
                    val snapshot=page.snapshot?.takeIf{it.url==page.url&&!it.blocked}
                    val cards=visibility.cards(snapshot?.listing?.cards.orEmpty())
                    openFromSequence(card,DetailBrowseSession.create(cards,tab,page.url,snapshot?.listing?.nextUrl))
                }
                fun openSavedMovie(card:MovieCard,pages:List<Page>,origin:PageTab){
                    val cards=pages.filter{workKey(it.url)!=null}.map{MovieCard(it.url,it.title,it.code,it.cover)}
                    openFromSequence(card,DetailBrowseSession.create(cards,origin))
                }
                fun requestNext(){
                    val target=detailSequence?.next(crossPageDetails)?:return
                    if(pendingNextRoute!=null)return
                    nextPageError=null;pendingNextRoute=target
                    diagnostics.event("detail_sequence_next_page")
                    openSite(target)
                }
                fun settleDetail(index:Int){
                    val sequence=detailSequence?:return
                    val entry=sequence.entries.getOrNull(index)
                    if(entry==null){if(nextPageError==null)requestNext();return}
                    val pending=pendingNextRoute!=null||nextPageError!=null
                    pendingNextRoute=null;nextPageError=null
                    if(pending||workKey(selected?.url.orEmpty())!=workKey(entry.movie.url)){
                        diagnostics.event("detail_sequence_settle","index" to index)
                        loadDetail(entry.movie)
                    }
                }
                LaunchedEffect(pendingNextRoute,page.url,page.loading,page.snapshot,page.error){
                    val target=pendingNextRoute?:return@LaunchedEffect
                    if(page.loading)return@LaunchedEffect
                    if(page.url!=target){
                        nextPageError="下一页地址发生跳转，未切换影片";pendingNextRoute=null
                        return@LaunchedEffect
                    }
                    if(page.error!=null||page.snapshot?.blocked==true){
                        nextPageError=page.error?:"下一页暂不可用";pendingNextRoute=null
                        return@LaunchedEffect
                    }
                    val snapshot=page.snapshot?.takeIf{it.url==target&&it.usable()&&it.listing!=null}?:return@LaunchedEffect
                    val listing=snapshot.listing?:return@LaunchedEffect
                    val sequence=detailSequence?:return@LaunchedEffect
                    val cards=visibility.cards(listing.cards)
                    val appended=sequence.append(target,cards,listing.nextUrl)
                    pendingNextRoute=null
                    if(appended==null){
                        val advanced=sequence.advanceEmpty(target,listing.nextUrl)
                        if(advanced?.next(crossPageDetails)!=null){
                            detailSequence=advanced
                            nextPageError="这一页没有符合筛选的影片，可继续下一页"
                        }else nextPageError="下一页没有新的可浏览影片"
                        return@LaunchedEffect
                    }
                    detailSequence=appended
                    browseResume.rememberRoute(target)
                    loadDetail(appended.entries[sequence.entries.size].movie)
                }
                fun returnToSequence():Boolean{
                    val sequence=detailSequence?:return false
                    val movie=selected?:return false
                    val entry=sequence.entries.getOrNull(sequence.indexOf(movie.url))?:return false
                    resetSkip();clearSequence();ui.enterNative(keepFilterHost = true);selected=null
                    tab=sequence.originTab;showDirectory=false
                    if(entry.route!=null){
                        // A just-visited movie can now be filtered out. Anchor to the nearest surviving card.
                        val samePage=sequence.entries.filter{it.route==entry.route}
                        val remaining=samePage.filterNot{visibility.hides(it.movie.url)}
                        val anchor=remaining.firstOrNull{it.listIndex>=entry.listIndex}?:remaining.lastOrNull()
                        val position=if(anchor!=null) GridPosition(remaining.indexOf(anchor),0,positionDigest(anchor.movie.url)) else GridPosition(0,0)
                        positions.save(entry.route+"#list:"+coverColumns,position,true)
                        browseResume.rememberRoute(entry.route)
                        openSite(entry.route)
                    }else{
                        if(sequence.originTab==PageTab.SAVED)savedAnchor=movie.url else historyAnchor=movie.url
                        web.abandonNavigation()
                    }
                    return true
                }
                fun openWeb(url: String) {
                    diagnostics.event("web_mode_open", "kind" to SitePolicy.kind(url).ordinal)
                    if (!valid(url)) return
                    ui.enterWebsite(url)
                    if (browser.url != url) openSite(url)
                }
                fun nativePage(url: String) {
                    diagnostics.event("native_mode_open")
                    val target = url.takeIf(::valid) ?: SITE
                    clearSequence()
                    ui.enterNative()
                    if (!page.loading || browser.url != target) {
                        showNativeRoute(target, resetDirectory = target != page.url)
                    }
                    if (browser.url != target) openSite(target)
                }
                fun goBackInSite() {
                    diagnostics.event("navigation_back")
                    stopSkip()
                    if (page.rendererGone) web.reload()
                    else if (selected!=null&&!webMode&&!webDetail&&returnToSequence()) Unit
                    else if (browser.canGoBack()) browser.goBack()
                    else if (selected == null && DefaultFilter.sameDestination(page.url, DefaultFilter.homeRoute(savedFilter.value))) finish()
                    else openDefaultHome()
                }
                LaunchedEffect(launcherEntry) {
                    launcherEntry?.let { (_, url) ->
                        // Do not reset the scroll or reload when returning to the same visible list.
                        if (!loginMode.value) {
                            resetSkip()
                            clearSequence()
                            ui.enterNative()
                            showNativeRoute(url, resetDirectory = true, defaultResults = true)
                            if (model.state.value.url != url || browser.url != url || model.state.value.error != null)
                                openSite(url)
                            diagnostics.event("browse_resume_launcher")
                        }
                        launcherEntry = null
                    }
                }
                LaunchedEffect(incomingLink) {
                    incomingLink?.let { (_, url) ->
                        if (loginMode.value) {
                            session.scheduleFlush(6)
                            preview.accountChanged()
                            loginMode.value = false
                        }
                        nativePage(url)
                        incomingLink = null
                    }
                }
                LaunchedEffect(tab) { diagnostics.event("tab_changed", "tab" to tab.ordinal) }
                LaunchedEffect(showDirectory, webMode, webDetail) { diagnostics.event("display_state", "directory" to showDirectory.asLog(), "web" to webMode.asLog(), "webDetail" to webDetail.asLog()) }
                LaunchedEffect(showFilters, showSiteMenu, showMagnets) {
                    diagnostics.event("overlay_state", "filters" to showFilters.asLog(), "menu" to showSiteMenu.asLog(), "resources" to showMagnets.asLog())
                }
                LaunchedEffect(page.url) {
                    ui.onRouteChanged(page.url, keepFilters = ui.filterHost.value != null && SitePolicy.kind(page.url) in setOf(PageKind.HOME, PageKind.LIST))
                }
                LaunchedEffect(page.url, page.loading, webMode, webDetail, loginMode.value) {
                    if (detailSequence!=null && selected!=null) return@LaunchedEffect
                    if (!page.loading && !webMode && !webDetail && !loginMode.value &&
                        (selected != null || tab != PageTab.SAVED && tab != PageTab.HISTORY && tab != PageTab.MINE && tab != PageTab.SEARCH) &&
                        valid(page.url)) {
                        showNativeRoute(page.url)
                    }
                }
                // Only the currently displayed native detail may open the sheet automatically.
                val currentDetailMagnets = page.snapshot?.takeIf { snapshot ->
                    selected?.url?.let { sameMoviePage(snapshot.url, it) && sameMoviePage(page.url, it) } == true &&
                        !snapshot.blocked
                }?.magnets.orEmpty().filter { it.pageUrl == page.url }
                val nativeDetail = selected != null && !webMode && !webDetail && !loginMode.value && !page.rendererGone
                val hasDetailLtx = currentDetailMagnets.any { resourceState.flags(it).ltx }
                val canAutoShowMagnets = detailResourceKey != null && !webMode && !webDetail &&
                    !loginMode.value && !page.rendererGone && !page.stale && page.error == null &&
                    !page.loading && foreground && !showFilters && !showSiteMenu
                LaunchedEffect(detailResourceKey, page.url, hasDetailLtx, canAutoShowMagnets, showMagnets) {
                    if (canAutoShowMagnets && hasDetailLtx && !autoMagnetsHandled && !showMagnets) {
                        autoMagnetsHandled = true
                        autoMagnetsOnly = true
                        showMagnets = true
                    }
                }
                val defaultRoot = savedFilter.value?.let {
                    DefaultFilter.sameDestination(page.url,it.url) && !showDirectory &&
                        tab == resolveNativeRoute(it.url,PageTab.HOME,false,null,null,true).tab
                } == true
                BackHandler(showFilters || page.rendererGone || loginMode.value || webMode || webDetail || selected != null ||
                    (!defaultRoot && tab != PageTab.HOME) || page.canGoBack && page.url != SITE) {
                    when {
                        page.rendererGone -> web.reload()
                        loginMode.value -> finishLogin()
                        webMode || webDetail -> {
                            if (browser.canGoBack()) browser.goBack()
                            else nativePage(browser.url ?: page.url)
                        }
                        nativeDetail && showMagnets -> closeMagnets()
                        showFilters -> { showFilters = false }
                        selected != null -> goBackInSite()
                        !defaultRoot && tab == PageTab.LIST && !showDirectory &&
                            Uri.parse(page.url).path?.trimEnd('/') == "/tags" -> showDirectory = true
                        tab == PageTab.SAVED || tab == PageTab.HISTORY || tab == PageTab.MINE ||
                            tab == PageTab.LIST && showDirectory -> openDefaultHome()
                        else -> goBackInSite()
                    }
                }
                Scaffold(
                    topBar = {
                        CatalogTopBar(tab, loginMode.value, webMode, webDetail, selected != null,
                            page.rendererGone, page.loading, onRestore = web::reload, onFinishLogin = ::finishLogin,
                            onNative = { nativePage(browser.url ?: page.url) }, onBack = ::goBackInSite,
                            onMenu = { showSiteMenu = true }, onToggleWebDetail = { closeMagnets(); webDetail = true },
                            onFilter = { showFilters = !showFilters }, onSearch = { ui.selectTab(PageTab.SEARCH) },
                            onLogin = ::openLogin, onWeb = { openWeb(page.url) }, onDiagnostics = ::exportStructureReport,
                            onRefresh = ::manualRefresh, onMagnets = ::showAllMagnets)
                    },
                    bottomBar = {
                        if (!page.rendererGone && !loginMode.value && !webMode && selected == null)
                            CatalogBottomBar(tab) { item ->
                                resetSkip()
                                clearSequence()
                                if(item!=PageTab.SAVED)savedAnchor=null
                                ui.selectTab(item)
                                when (item) {
                                    PageTab.HOME -> openDefaultHome()
                                    PageTab.LIST -> { showDirectory = true; openSite(SITE + "tags") }
                                    PageTab.RANK -> { showDirectory = false; openSite(SITE + "rankings") }
                                    else -> Unit
                                }
                            }
                    }
                ) { insets ->
                    Column(Modifier.fillMaxSize().padding(insets)) {
                        if (page.loading && !loginMode.value && (tab != PageTab.HISTORY || selected != null || webMode)) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (!page.rendererGone && (webMode || webDetail) && !loginMode.value) {
                            CatalogBrowserBar(webAddress, { webAddress = it }, page.canGoBack, page.canGoForward,
                                onBack = { browser.goBack() }, onForward = { browser.goForward() },
                                onNavigate = { value -> openWeb(if (valid(value)) value else SITE + "search?q=" + Uri.encode(value)) },
                                onRefresh = web::reload)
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
                            val loginEntry = remember { if (accountStatus == AccountStatus.SIGNED_IN) SITE else SITE + "login" }
                            OfficialLoginPanel(
                                loginUrl = loginEntry,
                                session = session,
                                userAgent = browser.settings.userAgentString,
                                finishing = loginFinishing.value,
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
                                    diagnostics.event("page_share")
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, url)
                                    }
                                    startActivity(Intent.createChooser(share, "分享"))
                                }, enabled = valid(url)) { Text("分享") }
                                Button(onClick = ::showAllMagnets, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Link, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("磁力")
                                }
                            }
                        } else if (selected != null) {
                            val movie = selected!!
                            val renderDetail: @Composable (MovieCard)->Unit = { item ->
                            val info = page.snapshot?.details?.takeIf { sameMoviePage(it.url, item.url) }
                            FullDetailScreen(
                                movie = item,
                                info = info,
                                extras = page.snapshot?.extras?.takeIf { sameMoviePage(it.url, item.url) },
                                detailStatus = page.detailStatus,
                                visitTimes = workKey(item.url)?.let { db.visitTimes[it] },
                                onRetry = web::reload,
                                magnets = page.snapshot?.takeIf { sameMoviePage(it.url, item.url) && !it.blocked }?.magnets.orEmpty(),
                                bookmarked = db.bookmarks.any { it.url == item.url },
                                userAgent = browser.settings.userAgentString,
                                onBookmark = {
                                    repository.toggleBookmark(item.url, info?.title ?: item.title, item)
                                },
                                onMagnets = ::showAllMagnets,
                                showResourceSheet = showMagnets && nativeDetail,
                                ltxOnlyOnOpen = autoMagnetsOnly,
                                ltxFirst = resourceSettings.ltxFirst,
                                sheetMagnets = currentDetailMagnets,
                                onDismissResources = ::closeMagnets,
                                onMagnet = ::openMagnet,
                                onMagnetLongPress = ::magnetOptions,
                                onCategory = { url -> openCategory(url) },
                                onRelated = { card -> openMovie(card) }
                            )

                            }
                            val sequence=detailSequence
                            if(swipeDetails&&sequence!=null&&sequence.indexOf(movie.url)>=0){
                                key(sequenceId){
                                    DetailBrowsePager(sequence,movie,crossPageDetails,pendingNextRoute!=null,nextPageError,
                                        onSelect=::settleDetail,onRetry=::requestNext,modifier=Modifier.weight(1f),
                                        content=renderDetail)
                                }
                            }else key(movie.url){renderDetail(movie)}

                        } else when (tab) {
                            PageTab.HOME, PageTab.LIST, PageTab.RANK -> CatalogBrowseScreen(
                                page, tab, showDirectory, coverColumns, browser.settings.userAgentString,
                                visibility, positions, tagPageScroll, filterExpansion,
                                autoSkip = skip.takeIf { autoSkipEnabled && visibility.hasFilters },
                                onStopSkip = ::stopSkip, onContinueSkip = ::resetSkip,
                                onOpen = ::manualListOpen, onCategory = ::openCategory, onFilter = ::openFilter,
                                onMovie = ::openListMovie, onShowFilters = { showFilters = !showFilters },
                                filtersExpanded = showFilters,
                                onColumns = { value -> coverColumns = value; listPrefs.edit().putInt("cover_columns", value).apply() },
                                inlineFilters = {
                                    InlineCatalogFilters(page, ltxMode, ownedMode, visitedMode, link115,
                                        ::setLtxMode, ::setOwnedMode, ::setVisitedMode, ::openFilter,
                                        ::resetInlineFilters, savedFilter.value, ::saveDefaultFilter,
                                        onDismiss = { showFilters = false })
                                },
                                onDirectory = { showDirectory = it;resetSkip() }, onRetry = ::manualRefresh,
                                onImageFailure = {}, onBrowseReady = { url -> browseResume.rememberRoute(url) })
                            PageTab.SEARCH -> CatalogSearchScreen(search, { search = it }) { value ->
                                diagnostics.event("search_submit")
                                resetSkip()
                                ui.selectTab(PageTab.LIST)
                                showDirectory = false
                                openSite(SITE.trimEnd('/') + "/search?q=" + Uri.encode(value))
                            }
                            PageTab.SAVED -> {
                                LaunchedEffect(tab) { repository.refresh() }
                                SavedCatalogScreen(db.bookmarks, hideOwned, resourceState, browser.settings.userAgentString,
                                    { card -> openSavedMovie(card,db.bookmarks.filterNot{hideOwned&&resourceState.flags(it.url).owned},PageTab.SAVED) }, ::openCategory, savedAnchor)
                            }
                            PageTab.HISTORY -> {
                                LaunchedEffect(tab) { repository.refresh() }
                                HistoryCatalogScreen(
                                    pages = db.history, resources = resourceState, columns = coverColumns,
                                    userAgent = browser.settings.userAgentString, state = historyGrid,
                                    owned = HistoryPresence.valueOf(historyOwned), ltx = HistoryPresence.valueOf(historyLtx),
                                    onOwned = { historyOwned = it.name }, onLtx = { historyLtx = it.name },
                                    sort = historySort, randomSeed = historyRandomSeed,
                                    onSort = { value ->
                                        historySort = value
                                        listPrefs.edit().putString("history_sort",value.name).apply()
                                    },
                                    onShuffle = { historyRandomSeed = kotlin.random.Random.nextLong() },
                                    onMovie = { card, visible -> openSavedMovie(card,visible,PageTab.HISTORY) },
                                    onCategory = ::openCategory
                                )
                            }
                            PageTab.MINE -> {
                                LaunchedEffect(tab) { repository.refresh() }
                                CatalogSettingsScreen(db, linked, mobilePage, page.loading,
                                    browser.settings.userAgentString, link::update, link::refresh, ::openLogin, accountStatus,
                                    preview = preview,
                                    swipeDetails = swipeDetails, crossPageDetails = crossPageDetails,
                                    onSwipeDetails = { value -> swipeDetails=value;listPrefs.edit().putBoolean("detail_swipe",value).apply() },
                                    onCrossPageDetails = { value -> crossPageDetails=value;listPrefs.edit().putBoolean("detail_cross_page",value).apply() },
                                    historyAnchor = historyAnchor,
                                    autoSkipEnabled = autoSkipEnabled, autoSkipLimit = autoSkipLimit,
                                    onAutoSkipEnabled = { value -> autoSkipEnabled=value;listPrefs.edit().putBoolean("auto_skip_hidden",value).apply() },
                                    onAutoSkipLimit = { value -> autoSkipLimit=value;listPrefs.edit().putInt("auto_skip_limit",value).apply() },
                                    visitedStyle = visitedStyle, visitedOpacity = visitedOpacity,
                                    onVisitedStyle = { value -> visitedStyle = value; listPrefs.edit().putBoolean("visited_style",value).apply() },
                                    onVisitedOpacity = { value -> visitedOpacity = value; listPrefs.edit().putInt("visited_opacity",value).apply() },
                                    defaultFilter = savedFilter.value,
                                    resumeBrowsing = resumeBrowsing.value,
                                    onResumeBrowsing = { value ->
                                        browseResume.setEnabled(value)
                                        resumeBrowsing.value = value
                                    },
                                    onClearBrowseResume = { browseResume.clear() },
                                    onClearDefaultFilter = { saveDefaultFilter(null) },
                                    onOpenDefaultFilter = { _ -> openDefaultHome() },
                                    onMobilePage = { value ->
                                        if (mobilePage != value && !page.loading) {
                                            mobilePage = value
                                            listPrefs.edit().putBoolean("mobile_page", value).apply()
                                            navPrefs.edit().remove("sections_v4").apply()
                                            web.switchMode()
                                        }
                                    },
                                    onClearWeb = { diagnostics.event("web_cache_clear"); browser.clearCache(true); model.clear(); web.reload() },
                                    onClearCategories = {
                                        diagnostics.event("category_cache_clear")
                                        model.clear(clearNavigation = true)
                                        navPrefs.edit().remove("sections_v1").remove("sections_v2").remove("sections_v3").remove("sections_v4").apply()
                                        web.reload()
                                    }, onDiagnostics = ::exportStructureReport, diagnostics = diagnostics, onOpenMovie = { card -> openSavedMovie(card,db.history,PageTab.HISTORY) }, onOpenCategory = ::openCategory,
                                    onCopy = { item -> diagnostics.event("resource_copy"); getSystemService(ClipboardManager::class.java)
                                        .setPrimaryClip(ClipData.newPlainText("Magnet", item.uri)) },
                                    onOpenHistory = { resetSkip(); clearSequence(); ui.selectTab(PageTab.HISTORY) })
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
                // Keep the original manual resource sheet for website mode only.
                if (showMagnets && !nativeDetail && !loginMode.value && !page.rendererGone) {
                    val origin = page.url.takeIf { valid(it) }
                    val magnets = resourceState.prioritize(
                        page.snapshot?.magnets.orEmpty().filter { origin != null && it.pageUrl == origin }, resourceSettings.ltxFirst)
                    ModalBottomSheet(onDismissRequest = ::closeMagnets) {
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
                                    MagnetResourceRow(magnet, resourceState.flags(magnet), onClick = { openMagnet(magnet) }, onLongClick = { magnetOptions(magnet) })
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
                selectedMagnet?.let { magnet ->
                        AlertDialog(
                            onDismissRequest = { selectedMagnet = null },
                            title = { Text("磁力链接") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(MagnetTools.displayName(magnet), maxLines = 4)
                                    ResourceBadges(resourceState.flags(magnet))
                                    TextButton(onClick = { repository.saveMagnet(magnet) }) { Text("收藏链接") }

                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { openMagnet(magnet) }) { Text("打开") }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    diagnostics.event("resource_copy")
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

