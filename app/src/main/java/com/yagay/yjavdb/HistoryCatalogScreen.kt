package com.yagay.yjavdb

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Filter the complete local index before lazy rendering; no network scans. */
@Composable
internal fun HistoryCatalogScreen(
    pages: List<Page>, resources: ResourceState, columns: Int, userAgent: String, state: LazyGridState,
    owned: HistoryPresence, ltx: HistoryPresence, onOwned: (HistoryPresence) -> Unit, onLtx: (HistoryPresence) -> Unit,
    sort: HistorySort, randomSeed: Long, onSort: (HistorySort) -> Unit, onShuffle: () -> Unit,
    onMovie: (MovieCard,List<Page>) -> Unit, onCategory: (String) -> Unit
) {
    val flags = remember(pages,resources) { pages.associate { it.url to resources.flags(it.url) } }
    // Membership and ordering have separate inputs and caches.
    val filtered = remember(pages,flags,owned,ltx) { filterHistory(pages,flags,owned,ltx) }
    val visible = remember(filtered,flags,sort,randomSeed) { sortHistory(filtered,flags,sort,randomSeed) }
    val scope = rememberCoroutineScope()
    val counts = remember(flags) { Triple(flags.values.count { it.owned },flags.values.count { it.ltx },flags.values.count { it.owned && it.ltx }) }
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    var sortingExpanded by remember { mutableStateOf(false) }
    val filterCount = listOf(owned,ltx).count { it != HistoryPresence.ANY }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { filtersExpanded = !filtersExpanded }) {
                Icon(Icons.Default.Tune, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (filterCount == 0) "筛选" else "筛选 ($filterCount)")
                Icon(if (filtersExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            Box {
                TextButton(onClick = { sortingExpanded = true }) {
                    Text(sort.label)
                    Icon(Icons.Default.ArrowDropDown, "排序")
                }
                DropdownMenu(expanded = sortingExpanded, onDismissRequest = { sortingExpanded = false }) {
                    HistorySort.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(option.label) },
                            onClick = {
                                sortingExpanded = false
                                if (sort != option) {
                                    onSort(option)
                                    scope.launch { state.scrollToItem(0) }
                                }
                            },
                            leadingIcon = { if (option == sort) Icon(Icons.Default.Check, null) })
                    }
                }
            }
            if (sort.isRandom) IconButton(onClick = {
                onShuffle()
                scope.launch { state.scrollToItem(0) }
            }) { Icon(Icons.Default.Shuffle, "重新随机") }
        }
        AnimatedVisibility(visible = filtersExpanded) {
        Column {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),verticalAlignment = Alignment.CenterVertically) {
            HistoryPresence.entries.forEach { value ->
                FilterChip(selected = owned == value,onClick = { onOwned(value); scope.launch { state.scrollToItem(0) } },
                    label = { Text(when(value) { HistoryPresence.ANY -> "全部115"; HistoryPresence.YES -> "115已标记"; HistoryPresence.NO -> "未标记115" }) })
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),verticalAlignment = Alignment.CenterVertically) {
            HistoryPresence.entries.forEach { value ->
                FilterChip(selected = ltx == value,onClick = { onLtx(value); scope.launch { state.scrollToItem(0) } },
                    label = { Text(when(value) { HistoryPresence.ANY -> "全部LTX"; HistoryPresence.YES -> "LTX已标记"; HistoryPresence.NO -> "未标记LTX" }) })
            }
        }
        }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),verticalAlignment = Alignment.CenterVertically) {
            Text("显示 ${visible.size} / ${pages.size} · 115 ${counts.first} · LTX ${counts.second} · 两者 ${counts.third}",
                Modifier.weight(1f),style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = { scope.launch { state.animateScrollToItem(0) } }) { Text("顶部") }
        }
        if(owned != HistoryPresence.ANY || ltx != HistoryPresence.ANY)
            Text("仅按本地已知标记筛选，未标记不代表不存在。", Modifier.padding(horizontal = 12.dp),style = MaterialTheme.typography.bodySmall)
        if(visible.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment = Alignment.Center) {
            Text(if(pages.isEmpty()) "暂无浏览历史" else "没有符合筛选的历史")
        } else CompositionLocalProvider(LocalVisitedAppearance provides VisitedAppearance(enabled = false)) {
            LazyVerticalGrid(columns = GridCells.Fixed(columns), state = state, modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(CatalogStyle.gridPadding),
                horizontalArrangement = Arrangement.spacedBy(CatalogStyle.gridGap),
                verticalArrangement = Arrangement.spacedBy(CatalogStyle.rowGap)) {
                items(visible,key = { it.url },span = { item -> GridItemSpan(if(workKey(item.url) == null) maxLineSpan else 1) }) { item ->
                    if(workKey(item.url) == null) SavedPageRow(item,userAgent) { onCategory(item.url) }
                    else {
                        val card = MovieCard(item.url,item.title,item.code,item.cover)
                        Column {
                            PosterCard(card,userAgent,onImageFailure = {},largeCover = columns == 1) { onMovie(card,visible) }
                            if(item.visitedAt>0) Text("最近浏览：" + formatVisitTime(item.visitedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                        }
                    }
                }
            }
        }
    }
}
