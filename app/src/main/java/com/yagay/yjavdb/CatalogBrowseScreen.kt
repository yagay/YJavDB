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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun CatalogBrowseScreen(page: CatalogPageState, tab: PageTab, showDirectory: Boolean,
    coverColumns: Int, userAgent: String, hideOwned: Boolean, resourceState: ResourceState,
    gridStates: PageCache<LazyGridState>, positions: CatalogPositionStore, tagPageScroll: LazyListState,
    filterExpansion: SectionExpansion, onOpen: (String) -> Unit, onCategory: (String) -> Unit,
    onFilter: (String) -> Unit, onMovie: (MovieCard) -> Unit, onShowFilters: () -> Unit,
    onDirectory: (Boolean) -> Unit, onRetry: () -> Unit, onImageFailure: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (tab == PageTab.LIST && showDirectory) {
            LazyColumn(Modifier.fillMaxSize(), state = tagPageScroll,
                contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    MobilePortal(page.url, page.navigation, page.snapshot?.filters,
                        rankingMode = false, expansion = filterExpansion, onOpen = { link ->
                            val isTags = Uri.parse(page.url).path?.trimEnd('/') == "/tags"
                            if (isTags && Uri.parse(link).path?.trimEnd('/') == "/tags")
                                onFilter(link)
                            else if (!isTags) onCategory(link)
                        },
                        onFilters = { onShowFilters() },
                        onPrimary = { link ->
                            if (!page.loading) {
                                onCategory(link)
                                if (Uri.parse(link).path?.trimEnd('/') == "/tags") onDirectory(true)
                            }
                        })
                    Button(onClick = { onDirectory(false) },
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
        val allCards = page.snapshot?.listing?.takeIf { it.url == page.url }
            ?.cards.orEmpty().filter { valid(it.url) }
        val cards = allCards.filterNot { hideOwned && resourceState.flags(it.url).owned }
        val entityEntries = page.snapshot?.directory?.takeIf { it.url == page.url }
            ?.items.orEmpty()
        val pageControls = page.snapshot?.pagination?.takeIf { it.url == page.url }
        val gridKey = page.url + if (allCards.isEmpty() && entityEntries.isNotEmpty()) "#directory" else "#list:$coverColumns"
        val gridState = remember(gridKey) {
            gridStates[gridKey] ?: positions.restore(gridKey).also { gridStates.put(gridKey, it) }
        }
        if (cards.isNotEmpty() || entityEntries.isNotEmpty())
            RememberGridPosition(gridKey, gridState, positions)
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
        } else LazyVerticalGrid(columns = GridCells.Fixed(coverColumns),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = gridState,
            contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
