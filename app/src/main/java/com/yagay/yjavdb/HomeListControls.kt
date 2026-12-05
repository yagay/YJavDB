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

internal fun homeOptionLabel(title: String): String = when (title.trim().lowercase()) {
    "all" -> "全部"
    "censored" -> "有码"
    "uncensored" -> "无码"
    "western" -> "欧美"
    "anime" -> "动画"
    "sorted by magnet updated date", "sort by magnet updated date" -> "磁力更新时间"
    "sorted by released date", "sort by released date" -> "发行日期"
    "sorted by release date", "sort by release date" -> "发行日期"
    "sorted by rating", "sort by rating" -> "评分"
    else -> title
}

/** Combine both page extractors without losing the hierarchy or original destinations. */
internal fun homeFilterGroups(options: HomeOptions?, fallback: SiteFilters?): List<FilterGroup> {
    val parsed = fallback?.groups.orEmpty()
    val covered = parsed.flatMap { it.links }.map { it.url }.toSet()
    fun supplement(items: List<HomeOption>, role: GroupRole): List<FilterGroup> =
        items.filterNot { it.url in covered }.groupBy { it.group to it.path }.map { (key, values) ->
            val path = key.second.ifEmpty { listOf(if (role == GroupRole.SORT) "排序" else "筛选 ${key.first + 1}") }
            FilterGroup(path.last(), values.map {
                FilterLink(homeOptionLabel(it.title), it.url, it.selected,
                    kind = if (role == GroupRole.SORT) ControlKind.SORT else ControlKind.LINK,
                    disabled = it.disabled)
            }, path, "home:${role.name}:${key.first}:${path.joinToString("/")}", role)
        }
    return parsed.map { group ->
        if (group.role != GroupRole.SORT) group else group.copy(links = group.links.map {
            it.copy(title = homeOptionLabel(it.title))
        })
    } + supplement(options?.filters.orEmpty(), GroupRole.FILTER) + supplement(options?.sorting.orEmpty(), GroupRole.SORT)
}

/** Keep only navigation and a short status row above the grid. Detailed controls live in the sheet. */
@Composable
internal fun HomeListControls(
    options: HomeOptions?, fallback: SiteFilters?, loading: Boolean,
    largeCover: Boolean, onOpen: (String) -> Unit, onAllOptions: () -> Unit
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
                Text(if (largeCover) "大封面" else "小封面")
            }
        }
    }
    HorizontalDivider()
}

@Composable
internal fun ListDisplayOptions(largeCover: Boolean, onCover: (Boolean) -> Unit,
    mobilePage: Boolean, onMobilePage: (Boolean) -> Unit, loading: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("列表显示", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = largeCover, onClick = { onCover(true) }, label = { Text("大封面") })
            FilterChip(selected = !largeCover, onClick = { onCover(false) }, label = { Text("小封面") })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("移动网页模式")
                Text("切换网页数据读取方式", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = mobilePage, onCheckedChange = onMobilePage, enabled = !loading)
        }
        HorizontalDivider()
    }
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
