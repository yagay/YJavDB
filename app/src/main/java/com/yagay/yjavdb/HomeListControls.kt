package com.yagay.yjavdb

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Keep only navigation and a short status row above the grid. Detailed controls live in the sheet. */
@Composable
internal fun HomeListControls(
    options: HomeOptions?, fallback: SiteFilters?, loading: Boolean,
    columns: Int, onOpen: (String) -> Unit, onAllOptions: () -> Unit
) {
    val tabs = options?.tabs.orEmpty()
    val groups = homeFilterGroups(options, fallback)
    val sort = groups.filter { it.role == GroupRole.SORT }.flatMap { it.links }.firstOrNull { it.selected }
    val selected = groups.filter { it.role == GroupRole.FILTER }.flatMap { it.links }
        .filter { it.selected }.distinctBy { it.url }.size
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
        if (tabs.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEach { option ->
                    FilterChip(selected = option.selected, enabled = !loading && !option.disabled,
                        onClick = { onOpen(option.url) },
                        label = { Text(homeOptionLabel(option.title), maxLines = 1) })
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(sort?.title ?: "默认排序", modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onAllOptions, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Icon(Icons.Default.Tune, null, Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (selected > 0) "筛选 ($selected)" else "筛选")
            }
            TextButton(onClick = onAllOptions, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text("$columns 列")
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
