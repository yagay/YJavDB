package com.yagay.yjavdb

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Native phone navigation mirroring the mobile website's information hierarchy.
 * Only these three documented site entry paths are fixed; all secondary options are DOM-derived.
 */
internal data class SiteEntry(val title: String, val url: String, val hint: String)
internal val mobileSiteEntries = listOf(
    SiteEntry("影片", "https://javdb.com/", "最新与当前片单"),
    SiteEntry("分类标签", "https://javdb.com/tags", "类型与多条件筛选"),
    SiteEntry("演员", "https://javdb.com/actors", "演员分类与作品"),
    SiteEntry("排行榜", "https://javdb.com/rankings", "日榜、周榜与月榜")
)

@Composable
private fun SiteEntryTile(entry: SiteEntry, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedCard(modifier = modifier.clickable { onOpen(entry.url) },
        shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(entry.hint, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
internal fun MobilePortal(
    currentUrl: String,
    navigation: SiteNavigation?,
    filters: SiteFilters?,
    rankingMode: Boolean,
    onOpen: (String) -> Unit,
    onFilters: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val url = currentUrl.substringBefore('?').trimEnd('/')
        val isTagsPage = runCatching { java.net.URI(currentUrl).path.trimEnd('/') == "/tags" }.getOrDefault(false)
        if (isTagsPage) {
            Text("标签筛选", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 14.dp, top = 8.dp))
            Text("按网站原有分类选择标签，已选择的标签可再次点击取消。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp))
        } else if (!rankingMode) {
            Text("浏览分类", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 14.dp, top = 8.dp))
            mobileSiteEntries.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { entry -> SiteEntryTile(entry, onOpen, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            Text("排行榜", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                fontWeight = FontWeight.Bold)
            Text("榜单分类和时间范围以网站当前页实际选项为准。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onFilters) {
                Icon(Icons.Default.Tune, null)
                Spacer(Modifier.width(5.dp))
                Text("筛选与排序")
            }
            if (isTagsPage) {
                // The site's default tag category is Censored. Never derive this
                // destination from unrelated navbar/actor links.
                AssistChip(onClick = { onOpen("https://javdb.com/tags") },
                    label = { Text("清除条件") })
            }
            if (!isTagsPage && !rankingMode) {
                TextButton(onClick = { onOpen("https://javdb.com/tags") }) { Text("全部标签") }
            }
        }
        if (isTagsPage && filters?.groups.isNullOrEmpty()) {
            Text("正在读取网站标签分类，若页面要求登录请先完成网页登录。",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
        }
        val pageGroups = filters?.groups.orEmpty()
        CategoryFilterGroups(pageGroups, onOpen)
        if (!isTagsPage) navigation?.links?.filter(::isSiteSectionLink)?.filterNot { link ->
            mobileSiteEntries.any { it.url.trimEnd('/') == link.url.substringBefore('?').trimEnd('/') }
        }?.takeIf { it.isNotEmpty() }?.let { links ->
            Text("更多网页栏目", style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                links.forEach { item ->
                    AssistChip(onClick = { onOpen(item.url) }, label = { Text(item.title) })
                }
            }
        }
    }
}

/** Full mobile-style site menu. Links are navigated in the existing data WebView,
 * never shown as HTML-based screens unless the user explicitly chooses website mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeSiteMenu(
    navigation: SiteNavigation?,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.82f).padding(horizontal = 16.dp)) {
            Text("JavDB 栏目", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
            Text("原生导航，网页只负责提供数据与登录状态。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(mobileSiteEntries) { entry ->
                    ListItem(headlineContent = { Text(entry.title) },
                        supportingContent = { Text(entry.hint) },
                        trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                        modifier = Modifier.clickable { onOpen(entry.url) })
                }
                val categoryEntries = navigation?.categories.orEmpty()
                val dynamic = navigation?.links.orEmpty().filter(::isSiteSectionLink).filterNot { link ->
                    link.path.isEmpty() && mobileSiteEntries.any { it.url.trimEnd('/') == link.url.trimEnd('/') }
                }
                val sections = (categoryEntries.map { "内容分类" to it } + dynamic.map { "网站其他栏目" to it })
                    .groupBy { listOf(it.first) + it.second.path }
                    .map { (path, entries) ->
                        FilterGroup(path.last(), entries.map { (_, link) ->
                            FilterLink(link.title, link.url, false)
                        }, path)
                    }
                if (sections.isNotEmpty()) item { CategoryFilterGroups(sections, onOpen) }
            }
        }
    }
}

private class FilterTreeNode(val title: String) {
    val children = linkedMapOf<String, FilterTreeNode>()
    val links = linkedMapOf<Pair<String, String>, FilterLink>()
}

private fun filterTree(groups: List<FilterGroup>, query: String): FilterTreeNode {
    val root = FilterTreeNode("")
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    groups.forEach { group ->
        val path = group.path.ifEmpty { listOf(group.title) }
        val visible = group.links.filter { option ->
            terms.all { (path.joinToString(" ") + " " + option.title).contains(it, ignoreCase = true) }
        }
        if (visible.isNotEmpty()) {
            var node = root
            path.forEach { title -> node = node.children.getOrPut(title) { FilterTreeNode(title) } }
            visible.forEach { option -> node.links[option.id to option.url] = option }
        }
    }
    return root
}

private fun FilterTreeNode.optionCount(): Int =
    links.size + children.values.sumOf { it.optionCount() }

private fun FilterTreeNode.hasSelected(): Boolean =
    links.values.any { it.selected } || children.values.any { it.hasSelected() }

@Composable
private fun FilterTreeBranch(
    node: FilterTreeNode,
    path: List<String>,
    searching: Boolean,
    expanded: MutableMap<List<String>, Boolean>,
    onOpen: (String) -> Unit
) {
    val open = if (searching) expanded[path] != false else expanded[path] ?: node.hasSelected()
    TextButton(onClick = { expanded[path] = !open }, modifier = Modifier.fillMaxWidth()) {
        Text((if (open) "▾ " else "▸ ") + node.title + " (" + node.optionCount() + ")",
            modifier = Modifier.weight(1f))
    }
    if (open) {
        Column(Modifier.fillMaxWidth().padding(start = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            node.children.values.forEach { child ->
                key(child.title) {
                    FilterTreeBranch(child, path + child.title, searching, expanded, onOpen)
                }
            }
            node.links.values.toList().chunked(2).forEach { options ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.forEach { option ->
                        when (option.kind) {
                            ControlKind.SINGLE, ControlKind.SORT -> Row(
                                Modifier.weight(1f).clickable { onOpen(option.url) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = option.selected, onClick = null)
                                Spacer(Modifier.width(6.dp))
                                Text(option.title)
                            }
                            ControlKind.MULTIPLE -> Row(
                                Modifier.weight(1f).clickable { onOpen(option.url) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = option.selected, onCheckedChange = null)
                                Spacer(Modifier.width(6.dp))
                                Text(option.title)
                            }
                            ControlKind.LINK -> FilterChip(selected = option.selected, onClick = { onOpen(option.url) },
                                modifier = Modifier.weight(1f), label = { Text(option.title) })
                        }
                    }
                    if (options.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun CategoryFilterGroups(groups: List<FilterGroup>, onOpen: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val expanded = remember { mutableStateMapOf<List<String>, Boolean>() }
    val searchExpanded = remember(query) { mutableStateMapOf<List<String>, Boolean>() }
    val tree = remember(groups, query) { filterTree(groups, query) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(value = query, onValueChange = { query = it },
            label = { Text("搜索分类") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (tree.children.isEmpty()) Text(if (groups.isEmpty()) "暂时没有可用选项" else "没有匹配的分类")
        tree.children.values.forEach { node ->
            key(node.title) {
                FilterTreeBranch(node, listOf(node.title), query.isNotBlank(),
                    if (query.isNotBlank()) searchExpanded else expanded, onOpen)
            }
        }
    }
}
