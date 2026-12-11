package com.yagay.yjavdb

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Compact shared toolbar. Sorting and column menus are anchored to their own buttons. */
@Composable
internal fun HomeListControls(
    groups: List<FilterGroup>, loading: Boolean, columns: Int, expanded: Boolean,
    visibility: CatalogVisibility, onOpen: (String) -> Unit, onAllOptions: () -> Unit, onColumns: (Int) -> Unit
) {
    var sortOpen by remember { mutableStateOf(false) }
    var columnsOpen by remember { mutableStateOf(false) }
    val sorting = groups.filter { it.role == GroupRole.SORT }
        .flatMap { it.links }.distinctBy { it.title to it.url }
    val selectedSort = sorting.firstOrNull { it.selected }
    val selected = groups.filter { it.role == GroupRole.FILTER }.flatMap { it.links }
        .filter { it.selected }.distinctBy { it.url }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onAllOptions, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Icon(Icons.Default.Tune, null, Modifier.size(17.dp))
                Text("筛选")
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            Box {
                TextButton(onClick = { sortOpen = true }, enabled = sorting.isNotEmpty() && !loading,
                    contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(selectedSort?.title ?: "排序", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 124.dp))
                    Icon(Icons.Default.ExpandMore, null, Modifier.size(18.dp))
                }
                DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                    sorting.forEach { option ->
                        DropdownMenuItem(text = { Text(homeOptionLabel(option.title)) },
                            enabled = !loading && !option.disabled,
                            onClick = { sortOpen = false; onOpen(option.url) },
                            leadingIcon = { if (option.selected) Icon(Icons.Default.Check, null) })
                    }
                }
            }
            Box {
                TextButton(onClick = { columnsOpen = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Icon(Icons.Default.GridView, null, Modifier.size(17.dp))
                    Text("$columns 列")
                }
                DropdownMenu(expanded = columnsOpen, onDismissRequest = { columnsOpen = false }) {
                    (1..3).forEach { count ->
                        DropdownMenuItem(text = { Text("$count 列") },
                            onClick = { columnsOpen = false; onColumns(count) },
                            leadingIcon = { if (columns == count) Icon(Icons.Default.Check, null) })
                    }
                }
            }
        }
        val labels = buildList {
            addAll(selected.map { homeOptionLabel(it.title) })
            if (visibility.ltxMode == HistoryPresence.YES) add("仅LTX")
            if (visibility.ltxMode == HistoryPresence.NO) add("隐藏LTX")
            if (visibility.hideOwned) add("隐藏115已有")
            if (visibility.onlyOwned) add("仅115已有")
            if (visibility.hideVisited) add("未浏览")
            if (visibility.onlyVisited) add("已浏览")
        }.distinct()
        if (!expanded && labels.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                labels.forEach { label -> AssistChip(onClick = onAllOptions, label = { Text(label) }) }
            }
        }
    }
    HorizontalDivider()
}

@Composable
internal fun ListDisplayOptions(columns: Int, onCover: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("列表显示", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..3).forEach { count ->
                FilterChip(selected = columns == count, onClick = { onCover(count) }, label = { Text("$count 列") })
            }
        }
        HorizontalDivider()
    }
}

@Composable
internal fun WebModeSetting(mobilePage: Boolean, onMobilePage: (Boolean) -> Unit, loading: Boolean) {
    ListItem(headlineContent = { Text("移动网页模式") },
        supportingContent = { Text("切换网页数据读取方式") },
        trailingContent = { Switch(checked = mobilePage, onCheckedChange = onMobilePage, enabled = !loading) })
}

@Composable
internal fun PageNavigation(pagination: SitePagination?, nextFallback: String?, loading: Boolean,
    onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val next = pagination?.next?.ifBlank { nextFallback.orEmpty() } ?: nextFallback.orEmpty()
    val previous = pagination?.previous.orEmpty()
    val pages = pagination?.pages.orEmpty()
    if (next.isBlank() && previous.isBlank() && pages.isEmpty()) return
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onOpen(previous) }, enabled = !loading && previous.isNotBlank(),
            contentPadding = PaddingValues(horizontal = 4.dp)) {
            Icon(Icons.Default.ChevronLeft, null, Modifier.size(18.dp))
            Text("上一页")
        }
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.Center) {
            pages.forEach { page ->
                TextButton(onClick = { onOpen(page.url) }, enabled = !loading && page.url != pagination?.url,
                    modifier = Modifier.widthIn(min = 38.dp), contentPadding = PaddingValues(horizontal = 5.dp)) {
                    Text(page.title, maxLines = 1)
                }
            }
        }
        TextButton(onClick = { onOpen(next) }, enabled = !loading && next.isNotBlank(),
            contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text("下一页")
            Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp))
        }
    }
}
