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
    mobilePage: Boolean, onMobilePage: (Boolean) -> Unit, onWebOptions: () -> Unit
) {
    val tabs = options?.tabs.orEmpty()
    val parsedFilters = fallback?.groups.orEmpty().filter { it.role == GroupRole.FILTER }
    val coveredUrls = parsedFilters.flatMap { it.links }.map { it.url }.toSet()
    val supplemental = options?.filters.orEmpty().filterNot { it.url in coveredUrls }
        .groupBy { it.group }.map { (id, values) ->
            val path = values.first().path.ifEmpty { listOf("筛选 ${id + 1}") }
            FilterGroup(path.last(), values.map { FilterLink(it.title, it.url, it.selected, disabled = it.disabled) },
                path, "home:$id")
        }
    val filters = parsedFilters + supplemental
    val expansion = rememberSectionExpansion()
    val route = (options?.url ?: fallback?.url.orEmpty()).substringBefore('?').trimEnd('/')
    val sorting = options?.sorting.orEmpty().ifEmpty {
        fallback?.groups.orEmpty().filter { it.role == GroupRole.SORT }
            .flatMapIndexed { index, group -> group.links.map { HomeOption(it.title,it.url,it.selected,index) } }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (tabs.isEmpty()) Text("首页", modifier = Modifier.padding(8.dp))
                tabs.groupBy { it.group }.values.forEach { group ->
                    HomeOptionRow(group, loading, onOpen)
                }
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
            if (filters.isNotEmpty()) CategoryFilterGroups(filters, "home|$route", expansion, onOpen,
                showSearch = false, enabled = !loading)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                FilterChip(selected = largeCover, onClick = { onCover(true) }, label = { Text("大封面") })
                FilterChip(selected = !largeCover, onClick = { onCover(false) }, label = { Text("小封面") })
                Spacer(Modifier.weight(1f))
                FilterChip(selected = mobilePage, enabled = !loading, onClick = { onMobilePage(!mobilePage) },
                    label = { Text(if (mobilePage) "移动网页" else "桌面网页") })
            }
            sorting.groupBy { it.group }.values.forEach { group ->
                HomeOptionRow(group, loading, onOpen)
            }
            if ((options?.unrecognized ?: 0) > 0) {
                TextButton(enabled = !loading, onClick = onWebOptions) { Text("在网页操作其他选项") }
            }
        }
    }
    HorizontalDivider()
}

@Composable
private fun HomeOptionRow(options: List<HomeOption>, loading: Boolean, onOpen: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option.selected,
                enabled = !loading && !option.disabled,
                onClick = { onOpen(option.url) },
                label = { Text(option.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
        }
    }
}
