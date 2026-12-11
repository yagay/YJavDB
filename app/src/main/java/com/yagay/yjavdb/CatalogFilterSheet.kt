@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yagay.yjavdb

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One in-place panel, no modal window, category accordion, or navigation stack. */
@Composable
internal fun InlineCatalogFilters(
    page: CatalogPageState, ltx: HistoryPresence, owned: HistoryPresence, visited: HistoryPresence,
    linkEnabled: Boolean, onLtx: (HistoryPresence) -> Unit, onOwned: (HistoryPresence) -> Unit,
    onVisited: (HistoryPresence) -> Unit, onFilter: (String) -> Unit, onReset: () -> Unit,
    defaultFilter: DefaultFilter?, onSaveDefault: (DefaultFilter?) -> Unit, onDismiss: () -> Unit
) {
    val snapshot = page.snapshot?.takeIf { it.url == page.url && !it.blocked }
    val freshGroups = remember(snapshot) { CategoryRepository.groups(snapshot).filter { it.role == GroupRole.FILTER } }
    // Retain old controls during navigation, but never execute their stale URLs.
    var previousGroups by remember { mutableStateOf(emptyList<FilterGroup>()) }
    var previousTabs by remember { mutableStateOf(emptyList<HomeOption>()) }
    val freshTabs = snapshot?.home?.tabs.orEmpty()
    LaunchedEffect(snapshot) {
        if (snapshot != null) {
            previousGroups = freshGroups
            previousTabs = freshTabs
        }
    }
    val groups = if (snapshot != null) freshGroups else previousGroups
    val tabs = if (snapshot != null) freshTabs else previousTabs
    val enabled = snapshot != null && !page.loading && !page.stale
    val tabUrls = tabs.map { it.url }.toSet()
    val flatGroups = groups.map { it.copy(links = it.links.filterNot { link -> link.url in tabUrls }) }
        .filter { it.links.isNotEmpty() }
    val current = DefaultFilter.fromPage(page)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(vertical = 4.dp)) {
                if (tabs.isNotEmpty()) item(key = "home-tabs") {
                    Text("分类", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        tabs.forEach { option ->
                            FilterChip(selected = option.selected, enabled = enabled && !option.disabled,
                                onClick = { onFilter(option.url) }, label = { Text(homeOptionLabel(option.title)) })
                        }
                    }
                }
                item(key = "local") {
                    PresenceRow("LTX", ltx, "仅LTX", "隐藏LTX", true, onLtx)
                    PresenceRow("115", owned, "仅已有", "隐藏已有", linkEnabled, onOwned)
                    PresenceRow("浏览", visited, "已浏览", "未浏览", true, onVisited)
                    HorizontalDivider()
                }
                items(flatGroups, key = { group -> group.id + "|" + group.categoryPath().joinToString("/") + "|" + group.links.first().url }) { group ->
                    Text(group.categoryPath().joinToString(" / "), style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        group.links.forEach { option ->
                            FilterChip(selected = option.selected, enabled = enabled && !option.disabled,
                                onClick = { onFilter(option.url) }, label = { Text(homeOptionLabel(option.title)) })
                        }
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onReset, enabled = !page.loading) { Text("重置") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { current?.let(onSaveDefault) },
                    enabled = current != null && (defaultFilter == null || !DefaultFilter.sameDestination(current.url, defaultFilter.url))) {
                    Text(if (current != null && defaultFilter != null && DefaultFilter.sameDestination(current.url, defaultFilter.url)) "已设为默认" else "保存为默认")
                }
                TextButton(onClick = onDismiss) { Text("收起") }
            }
        }
    }
    HorizontalDivider()
}

@Composable
private fun PresenceRow(title: String, selected: HistoryPresence, yes: String, no: String,
    enabled: Boolean, onChange: (HistoryPresence) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, modifier = Modifier.width(36.dp), style = MaterialTheme.typography.labelMedium)
        HistoryPresence.entries.forEach { mode ->
            FilterChip(selected = selected == mode, enabled = enabled, onClick = { onChange(mode) },
                label = { Text(when (mode) { HistoryPresence.ANY -> "全部"; HistoryPresence.YES -> yes; HistoryPresence.NO -> no },
                    style = MaterialTheme.typography.labelMedium) })
        }
    }
}
