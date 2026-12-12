package com.yagay.yjavdb

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun SavedCatalogScreen(pages: List<Page>, hideOwned: Boolean, resources: ResourceState,
    userAgent: String, onMovie: (MovieCard) -> Unit, onCategory: (String) -> Unit, anchor:String?=null) {
    val visible = remember(pages, hideOwned, resources) { pages.filterNot { hideOwned && resources.flags(it.url).owned } }
    if (visible.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (pages.isEmpty()) "暂无收藏" else "当前收藏均已隐藏")
        }
    } else LazyColumn(contentPadding = PaddingValues(CatalogStyle.pagePadding),
        state=rememberLazyListState(initialFirstVisibleItemIndex=visible.indexOfFirst{it.url==anchor}.coerceAtLeast(0))) {
        items(visible, key = { it.url }) { item ->
            SavedPageRow(item, userAgent) {
                if (sameMoviePage(item.url,item.url)) onMovie(MovieCard(item.url,item.title,item.code,item.cover))
                else onCategory(item.url)
            }
        }
    }
}

@Composable
internal fun CatalogSettingsScreen(db: CatalogDataState, linked: LinkState, mobilePage: Boolean,
    loading: Boolean, userAgent: String, onLinkUpdate: (LinkSettings) -> Unit,
    onLinkRefresh: () -> Unit, onLogin: () -> Unit, accountStatus: AccountStatus, preview: ResourcePreviewController, onMobilePage: (Boolean) -> Unit,
    swipeDetails:Boolean,crossPageDetails:Boolean,onSwipeDetails:(Boolean)->Unit,onCrossPageDetails:(Boolean)->Unit,historyAnchor:String?,
    visitedStyle: Boolean, visitedOpacity: Int, onVisitedStyle: (Boolean) -> Unit, onVisitedOpacity: (Int) -> Unit,
    defaultFilter: DefaultFilter?, resumeBrowsing: Boolean, onResumeBrowsing: (Boolean) -> Unit,
    autoSkipEnabled: Boolean, autoSkipLimit: Int, onAutoSkipEnabled: (Boolean) -> Unit, onAutoSkipLimit: (Int) -> Unit,
    onClearBrowseResume: () -> Unit, onClearDefaultFilter: () -> Unit, onOpenDefaultFilter: (DefaultFilter) -> Unit,
    onClearWeb: () -> Unit, onClearCategories: () -> Unit, onDiagnostics: () -> Unit, diagnostics: CatalogDiagnostics, onOpenMovie: (MovieCard) -> Unit,
    onOpenCategory: (String) -> Unit, onCopy: (Magnet) -> Unit, onOpenHistory: () -> Unit) {
    var openSection by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("account") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(CatalogStyle.pagePadding)) {
        item {
            SettingsSection("账号", openSection == "account", { openSection = if (openSection == "account") "" else "account" }) {
                ListItem(headlineContent = { Text("JavDB 账号") },
                    supportingContent = { Text(accountStatus.label + " · 点击管理账号") },
                    leadingContent = { Icon(Icons.Default.AccountCircle, null) },
                    modifier = Modifier.clickable(onClick = onLogin))
            }
        }
        item {
            SettingsSection("Y115 联动", openSection == "link", { openSection = if (openSection == "link") "" else "link" }) {
                val counts = remember(db.works, db.ownedEvidence) { Y115MatchCounts.from(db.works, db.ownedEvidence) }
                Y115SettingsPanel(linked, counts, onLinkUpdate, onLinkRefresh)
            }
        }
        item {
            SettingsSection("115云端备份", openSection == "backup", { openSection = if (openSection == "backup") "" else "backup" }) {
                CatalogCloudBackupSettings()
            }
        }
        item {
            SettingsSection("资源标记检测", openSection == "preview", { openSection = if (openSection == "preview") "" else "preview" }) {
                ResourceScanSettingsPanel(preview)
            }
        }
        item {
            SettingsSection("启动设置", openSection == "startup", { openSection = if (openSection == "startup") "" else "startup" }) {
                ListItem(headlineContent = { Text("恢复上次浏览位置") },
                    supportingContent = { Text("记住上次列表、页码及滚动位置。关闭后启动时使用默认筛选。") },
                    trailingContent = { Switch(resumeBrowsing,onResumeBrowsing) })
                if (resumeBrowsing) TextButton(onClick = onClearBrowseResume) { Text("清除上次浏览记录") }
                ListItem(headlineContent = { Text("默认筛选") },
                    supportingContent = { Text(defaultFilter?.label ?: "未设置 · 请在分类与筛选中保存") },
                    modifier = if (defaultFilter != null) Modifier.clickable { onOpenDefaultFilter(defaultFilter) } else Modifier)
                if (defaultFilter != null) TextButton(onClick = onClearDefaultFilter) { Text("取消默认筛选") }
            }
        }
        item {
            SettingsSection("浏览外观", openSection == "appearance", { openSection = if (openSection == "appearance") "" else "appearance" }) {
                ListItem(headlineContent={Text("详情页左右滑动切换")},
                    supportingContent={Text("按原列表顺序切换，成功读取的详情永久标记为已浏览。")},
                    trailingContent={Switch(swipeDetails,onSwipeDetails)})
                if(swipeDetails)ListItem(headlineContent={Text("跨页连续浏览")},
                    supportingContent={Text("滑到末尾才读取下一页列表，不预加载详情。")},
                    trailingContent={Switch(crossPageDetails,onCrossPageDetails)})
                ListItem(headlineContent = { Text("已浏览样式") },
                    supportingContent = { Text("已打开的详情：番号及标题变紫色，封面弱化，资源标记保持原色。") },
                    trailingContent = { Switch(visitedStyle,onVisitedStyle) })
                if (visitedStyle) Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("已浏览封面不透明度：$visitedOpacity%")
                    Slider(value = visitedOpacity.toFloat(),onValueChange = { onVisitedOpacity(it.toInt()) },
                        valueRange = 30f..100f,steps = 13)
                }
                Text("永久已浏览记录：${db.visitedWorks.size} 部 · 清除历史或缓存不影响标记",Modifier.padding(horizontal = 16.dp),style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            SettingsSection("高级设置", openSection == "advanced", { openSection = if (openSection == "advanced") "" else "advanced" }) {
                ListItem(headlineContent = { Text("自动跳过空白页") },
                    supportingContent = { Text("按本地筛选条件查找下一页") },
                    trailingContent = { Switch(autoSkipEnabled,onAutoSkipEnabled) })
                if (autoSkipEnabled) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text("单次自动翻页上限：$autoSkipLimit 页",style = MaterialTheme.typography.bodySmall)
                    Slider(value = autoSkipLimit.toFloat(), onValueChange = { onAutoSkipLimit(it.toInt()) },
                        valueRange = 1f..20f, steps = 18)
                }
                WebModeSetting(mobilePage, onMobilePage, loading)
                ListItem(headlineContent = { Text("清除网页缓存") }, modifier = Modifier.clickable(onClick = onClearWeb))
                ListItem(headlineContent = { Text("清除分类缓存") }, modifier = Modifier.clickable(onClick = onClearCategories))
                ListItem(headlineContent = { Text("版本信息") },
                    supportingContent = { Text(BuildConfig.VERSION_NAME + " · " + BuildConfig.BUILD_BRANCH + " · " + BuildConfig.BUILD_REVISION) })
            }
        }
        item {
            SettingsSection("日志与诊断", openSection == "logs", { openSection = if (openSection == "logs") "" else "logs" }) {
                CatalogLogSettings(diagnostics, onDiagnostics)
            }
        }
        item {
            SettingsSection("磁力库 · " + db.magnets.size, openSection == "magnets",
                { openSection = if (openSection == "magnets") "" else "magnets" }) {}
        }
        if (openSection == "magnets") items(db.magnets, key = { it.uri }) { item ->
            ListItem(headlineContent = { Text(MagnetTools.displayName(item), maxLines = 2) },
                supportingContent = { Text(listOf(item.size,item.date).filter { it.isNotBlank() }.joinToString(" · ")) }, modifier = Modifier.clickable { onCopy(item) })
        }
        item {
            ListItem(headlineContent = { Text("浏览历史 · " + db.history.size) },
                supportingContent = { Text("封面浏览、115 / LTX 筛选") },
                leadingContent = { Icon(Icons.Default.History,null) },
                trailingContent = { Icon(Icons.Default.ChevronRight,null) },
                modifier = Modifier.clickable(onClick = onOpenHistory))
        }
    }
}
@Composable
private fun SettingsSection(title: String, expanded: Boolean, toggle: () -> Unit, content: @Composable () -> Unit) {
    Column {
        ListItem(headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) },
            trailingContent = { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                if (expanded) "收起" else "展开") }, modifier = Modifier.clickable(onClick = toggle))
        if (expanded) content()
        HorizontalDivider()
    }
}
