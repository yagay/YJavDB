@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun CatalogBrowseScreen(page: CatalogPageState, tab: PageTab, showDirectory: Boolean,
    coverColumns: Int, userAgent: String, visibility: CatalogVisibility,
    positions: CatalogPositionStore, tagPageScroll: LazyListState,
    filterExpansion: SectionExpansion, autoSkip: AutoSkipSession?, onStopSkip: () -> Unit, onContinueSkip: () -> Unit,
    onOpen: (String) -> Unit, onCategory: (String) -> Unit,
    onFilter: (String) -> Unit, onMovie: (MovieCard) -> Unit, onShowFilters: () -> Unit,
    onDirectory: (Boolean) -> Unit, onRetry: () -> Unit, onImageFailure: () -> Unit,
    onBrowseReady: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (tab == PageTab.LIST && showDirectory) {
            MobilePortal(page.url, page.navigation, page.snapshot?.filters,
                rankingMode = false, expansion = filterExpansion, onOpen = { link ->
                    val isTags = SitePolicy.path(page.url) == "/tags"
                    if (isTags && SitePolicy.path(link) == "/tags") onFilter(link)
                    else if (!isTags) onCategory(link)
                }, onFilters = onShowFilters, onPrimary = { link ->
                    if (!page.loading) {
                        onCategory(link)
                        if (SitePolicy.path(link) == "/tags") onDirectory(true)
                    }
                }, state = tagPageScroll, loading = page.loading, resultsReady = page.snapshot?.url == page.url, onResults = { onDirectory(false) })
        } else {
        if (tab == PageTab.HOME) {
            val options = page.snapshot?.home?.takeIf { it.url == page.url }
            HomeListControls(
                options = options,
                fallback = page.snapshot?.filters?.takeIf { it.url == page.url },
                loading = page.loading,
                columns = coverColumns,
                onOpen = { url -> if (!page.loading && valid(url)) onOpen(url) },
                onAllOptions = { onShowFilters() }
            )
        }
        if (tab == PageTab.LIST || tab == PageTab.RANK) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                AssistChip(onClick = { onShowFilters() },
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
                            onClick = { onFilter(item.url) },
                            label = { Text(item.title, maxLines = 1) })
                    }
                if (Uri.parse(page.url).path == "/tags" &&
                    !Uri.parse(page.url).query.isNullOrEmpty()) {
                    AssistChip(onClick = { onCategory(SITE + "tags") },
                        label = { Text("清除条件") })
                }
            }
        }
        val verifiedList = !page.loading && !page.stale && page.error == null &&
            page.snapshot?.let { it.url == page.url && !it.blocked && it.listing != null } == true
        LaunchedEffect(page.url,verifiedList) {
            if (verifiedList) onBrowseReady(page.url)
        }
        val allCards = page.snapshot?.listing?.takeIf { it.url == page.url }
            ?.cards.orEmpty().filter { valid(it.url) }
        val cards = remember(allCards,visibility) { visibility.cards(allCards) }
        val diagnostics = LocalCatalogDiagnostics.current
        if (page.stale && allCards.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(page.error ?: "网页数据暂未更新，显示上次结果", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = onRetry) { Text("重试") }
            }
        }
        LaunchedEffect(page.url, page.loading, allCards.size, cards.size, visibility.hideOwned, visibility.hideVisited) {
            if (!page.loading && page.snapshot?.url == page.url) {
                diagnostics?.event("list_display", "website" to allCards.size, "visible" to cards.size,
                    "hidden" to (allCards.size - cards.size), "hideEnabled" to visibility.hideOwned.asLog(),
                    "hideVisited" to visibility.hideVisited.asLog())
            }
        }
        if (visibility.hideVisited) {
            Text("隐藏已浏览已开启", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
        }
        if (allCards.size > cards.size) {
            Text("网页 ${allCards.size} 项 · 本地隐藏 ${allCards.size - cards.size} 项",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }
        if (autoSkip != null && (autoSkip.count > 0 || autoSkip.stopped) && (cards.isEmpty() || page.loading)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(autoSkip.message ?: "正在寻找未隐藏的影片 · 已跳过 ${autoSkip.count} 页",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                if (!autoSkip.stopped) TextButton(onClick = onStopSkip) { Text("停止") }
                else if (autoSkip.message?.startsWith("已达到") == true || autoSkip.message?.startsWith("已手动") == true)
                    TextButton(onClick = onContinueSkip) { Text("继续寻找") }
            }
        }
        val entityEntries = page.snapshot?.directory?.takeIf { it.url == page.url }
            ?.items.orEmpty()
        val pageControls = page.snapshot?.pagination?.takeIf { it.url == page.url }
        val gridKey = page.url + if (allCards.isEmpty() && entityEntries.isNotEmpty()) "#directory" else "#list:$coverColumns"
        val keys = if (allCards.isEmpty()) entityEntries.map { it.url } else cards.map { it.url }
        // The initial empty/loading composition must not reuse a zero-position grid
        // once the actual list arrives. Keep the restored state stable across DOM polls.
        val gridState = remember(gridKey, keys.isNotEmpty()) {
            if (keys.isNotEmpty()) positions.restore(gridKey, keys) else LazyGridState()
        }
        if (keys.isNotEmpty()) RememberGridPosition(gridKey, gridState, positions, keys)
        if (allCards.isEmpty() && entityEntries.isNotEmpty()) {
            NativeDirectoryGrid(
                entries = entityEntries,
                currentUrl = page.url,
                userAgent = userAgent,
                onOpen = { onCategory(it) },
                modifier = Modifier.weight(1f),
                state = gridState
            )
            PageNavigation(pageControls, page.snapshot?.listing?.nextUrl, page.loading,
                { url -> if (valid(url)) onOpen(url) })
        } else if (cards.isEmpty()) {
            CatalogEmptyState(page.loading, page.error, if (allCards.isNotEmpty()) "当前资源均已隐藏" else page.pageStatus, Modifier.weight(1f), onRetry)
            PageNavigation(pageControls, page.snapshot?.listing?.nextUrl, page.loading,
                { url -> if (valid(url)) onOpen(url) })
        } else PullToRefreshBox(isRefreshing = page.loading, onRefresh = onRetry,
            modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(columns = GridCells.Fixed(coverColumns),
            modifier = Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = PaddingValues(CatalogStyle.gridPadding),
            horizontalArrangement = Arrangement.spacedBy(CatalogStyle.gridGap),
            verticalArrangement = Arrangement.spacedBy(CatalogStyle.rowGap)) {
            items(cards, key = { it.url }) { movie ->
                PosterCard(movie, userAgent, onImageFailure = onImageFailure, largeCover = coverColumns == 1) { onMovie(movie) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    PageNavigation(pageControls, page.snapshot?.listing?.nextUrl, page.loading,
                        { url -> if (valid(url)) onOpen(url) })
                    val scrollScope = rememberCoroutineScope()
                    TextButton(onClick = { scrollScope.launch { gridState.animateScrollToItem(0) } },
                        modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("返回顶部") }
                }
            }
        }
        }
        }
    }
}
