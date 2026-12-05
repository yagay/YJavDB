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

@Composable
internal fun HomeListControls(
    options: HomeOptions?, fallback: SiteFilters?, loading: Boolean,
    expanded: Boolean, onExpand: (Boolean) -> Unit,
    largeCover: Boolean, onCover: (Boolean) -> Unit,
    onOpen: (String) -> Unit, onMenu: () -> Unit, onAllOptions: () -> Unit,
    mobilePage: Boolean, onMobilePage: (Boolean) -> Unit
) {
    val tabs = options?.tabs.orEmpty()
    val filters = options?.filters.orEmpty().ifEmpty {
        fallback?.groups.orEmpty().filter { it.role == GroupRole.FILTER }
            .flatMap { it.links }.map { HomeOption(it.title,it.url,it.selected) }.distinctBy { it.title to it.url }
    }
    val sorting = options?.sorting.orEmpty().ifEmpty {
        fallback?.groups.orEmpty().filter { it.role == GroupRole.SORT }
            .flatMap { it.links }.map { HomeOption(it.title,it.url,it.selected) }.distinctBy { it.title to it.url }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                tabs.forEach { option ->
                    FilterChip(selected = option.selected, enabled = !loading,
                        onClick = { onOpen(option.url) }, label = { Text(option.title, maxLines = 1) })
                }
                if (tabs.isEmpty()) Text("首页", modifier = Modifier.padding(8.dp))
            }
            IconButton(onClick = onMenu) { Icon(Icons.Default.MoreHoriz, "网站栏目") }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onExpand(!expanded) }, modifier = Modifier.weight(1f)) {
                Text("列表选项", modifier = Modifier.weight(1f))
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            TextButton(onClick = onAllOptions) { Text("全部选项") }
        }
        if (expanded) {
            // Compact horizontal rows stay within the visible list viewport.
            if (filters.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                filters.forEach { option ->
                    FilterChip(selected = option.selected, enabled = !loading,
                        onClick = { onOpen(option.url) }, label = { Text(option.title, maxLines = 1) })
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                FilterChip(selected = largeCover, onClick = { onCover(true) }, label = { Text("大封面") })
                FilterChip(selected = !largeCover, onClick = { onCover(false) }, label = { Text("小封面") })
                Spacer(Modifier.weight(1f))
                FilterChip(selected = mobilePage, enabled = !loading, onClick = { onMobilePage(!mobilePage) },
                    label = { Text(if (mobilePage) "移动网页" else "桌面网页") })
            }
            if (sorting.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                sorting.forEach { option ->
                    FilterChip(selected = option.selected, enabled = !loading,
                        onClick = { onOpen(option.url) }, label = { Text(option.title) })
                }
            }
        }
        HorizontalDivider()
    }
}
