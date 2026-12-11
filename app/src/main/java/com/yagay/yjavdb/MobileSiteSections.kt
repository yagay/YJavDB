package com.yagay.yjavdb

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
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

internal class SectionExpansion(initial: Map<String, Boolean> = emptyMap()) {
    private var states by mutableStateOf(initial)

    fun isOpen(key: String, default: Boolean = false): Boolean = states[key] ?: default

    fun setOpen(key: String, open: Boolean) {
        states = states + (key to open)
    }

    fun <T> toggle(scope: String, node: CategoryNode<T>, siblings: List<CategoryNode<T>>, open: Boolean) {
        val key = "$scope|${node.id}"
        if (!open) {
            // Accordion within the same level; unrelated branches retain their state.
            states = states + siblings.associate { "$scope|${it.id}" to false } + (key to true)
        } else setOpen(key, false)
    }

    companion object {
        val Saver = listSaver<SectionExpansion, String>(
            save = { state -> state.states.flatMap { (key, open) -> listOf(key, open.toString()) } },
            restore = { values -> SectionExpansion(values.chunked(2).associate { (key, open) ->
                key to open.toBoolean()
            }) }
        )
    }
}

@Composable
internal fun rememberSectionExpansion(): SectionExpansion =
    rememberSaveable(saver = SectionExpansion.Saver) { SectionExpansion() }

@Composable
internal fun MobilePortal(
    currentUrl: String, navigation: SiteNavigation?, filters: SiteFilters?, rankingMode: Boolean,
    expansion: SectionExpansion, onOpen: (String) -> Unit, onFilters: () -> Unit,
    onPrimary: (String) -> Unit = onOpen, state: LazyListState, loading: Boolean,
    resultsReady: Boolean, onResults: () -> Unit, inlineControls: Boolean = false
) {
    val url = currentUrl.substringBefore('?').trimEnd('/')
    val isTagsPage = SitePolicy.path(currentUrl) == "/tags"
    val mainEntries = remember(navigation, isTagsPage) {
        if (isTagsPage) navigation?.categories.orEmpty().filter { SitePolicy.path(it.url) == "/tags" }
            .distinctBy { Triple(it.path, it.title, it.url) } else emptyList()
    }
    val roots = remember(mainEntries) { categoryTree(mainEntries) { it.path + it.title } }
    val scope = "portal|$url"
    val rows = visibleCategoryRows(roots, { it.entries.distinctBy { link -> link.url }.size > 1 },
        { expansion.isOpen("$scope|${it.id}") })
    val groups = rememberFilterPresentation(filters?.groups.orEmpty(), url, expansion)
    val extraLinks = remember(navigation, isTagsPage) {
        if (isTagsPage) emptyList() else navigation?.links.orEmpty().filter(::isSiteSectionLink).filterNot { link ->
            mobileSiteEntries.any { it.url.trimEnd('/') == link.url.substringBefore('?').trimEnd('/') }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = state, verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 20.dp)) {
        if (isTagsPage) {
            items(rows, key = { "portal|${it.node.id}" }) { row ->
                Box(Modifier.padding(horizontal = 14.dp)) {
                    NavigationCategoryRow(row, roots, expansion, scope, onPrimary, currentUrl)
                }
            }
            if (!inlineControls) item(key = "portal-heading") {
                Text("标签筛选", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            }
        } else if (!rankingMode) {
            item(key = "portal-heading") { Text("浏览分类", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) }
            items(mobileSiteEntries.chunked(2), key = { "section|" + it.first().url }) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { entry -> SiteEntryTile(entry, onOpen, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else item(key = "portal-heading") {
            Text("排行榜", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(14.dp))
        }
        if (!inlineControls) item(key = "portal-controls") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onFilters) { Icon(Icons.Default.Tune, null); Spacer(Modifier.width(5.dp)); Text("筛选与排序") }
                if (isTagsPage) AssistChip(onClick = { onPrimary(SITE + "tags") }, label = { Text("清除条件") })
                if (!isTagsPage && !rankingMode) TextButton(onClick = { onOpen(SITE + "tags") }) { Text("全部标签") }
            }
        }
        if (!inlineControls) categoryFilterItems(groups, onOpen, enabled = !loading, horizontalPadding = 14)
        if (extraLinks.isNotEmpty()) item(key = "portal-more") {
            Column(Modifier.padding(horizontal = 14.dp)) {
                Text("更多网页栏目", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    extraLinks.forEach { item -> AssistChip(onClick = { onOpen(item.url) }, label = { Text(item.title) }) }
                }
            }
        }
        item(key = "portal-results") {
            Button(onClick = onResults, enabled = !loading && resultsReady,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) { Text("查看筛选结果") }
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
    expansion: SectionExpansion,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.82f).padding(horizontal = 16.dp)) {
            Text("JavDB 栏目", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            val menu = navigation?.menu.orEmpty()
            val dynamic = navigation?.links.orEmpty().filter(::isSiteSectionLink)
                .filterNot { link -> menu.any { it.url == link.url } }
            val categories = navigation?.categories.orEmpty()
            val entries = (menu + categories + dynamic).distinctBy { Triple(it.path, it.title, it.url) }
            val fallback = mobileSiteEntries.filter { entry ->
                entries.none { it.path.isEmpty() && it.url.trimEnd('/') == entry.url.trimEnd('/') }
            }.map { SiteLink(it.title, it.url) }
            val roots = remember(entries, fallback) {
                categoryTree(entries + fallback) { it.path + it.title }
            }
            val scope = "navigation"
            val rows = visibleCategoryRows(roots, { it.entries.distinctBy { link -> link.url }.size > 1 },
                { expansion.isOpen("$scope|${it.id}") })
            LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(rows, key = { it.node.id }) { row ->
                    NavigationCategoryRow(row, roots, expansion, scope, onOpen)
                }
            }
        }
    }
}

@Composable
private fun NavigationCategoryRow(
    row: CategoryRow<SiteLink>, roots: List<CategoryNode<SiteLink>>,
    expansion: SectionExpansion, scope: String, onOpen: (String) -> Unit,
    currentUrl: String? = null
) {
    val node = row.node
    val links = node.entries.distinctBy { it.url }
    val selected = links.any { it.url == currentUrl }
    CategoryTreeHeader(row, node.title + if (selected) " · 当前" else "",
        onToggle = { expansion.toggle(scope, node, roots.siblingsOf(node), row.open) },
        onEnter = links.firstOrNull()?.let { link -> { onOpen(link.url) } })
    if (row.open && links.size > 1) {
        links.drop(1).forEach { link ->
            val destination = runCatching { java.net.URI(link.url).let { it.path + (it.rawQuery?.let { q -> "?$q" } ?: "") } }
                .getOrDefault(link.url)
            TextButton(onClick = { onOpen(link.url) },
                modifier = Modifier.padding(start = categoryIndent(row.depth + 1))) {
                Text(link.title + " · " + destination, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun <T> List<CategoryNode<T>>.siblingsOf(node: CategoryNode<T>): List<CategoryNode<T>> {
    if (node.path.size == 1) return this
    var level = this
    for (label in node.path.dropLast(1)) {
        level = level.firstOrNull { it.title == label }?.children ?: return emptyList()
    }
    return level
}

private fun categoryIndent(depth: Int) = (depth.coerceAtMost(7) * 14).dp

@Composable
private fun <T> CategoryTreeHeader(
    row: CategoryRow<T>, title: String, onToggle: () -> Unit,
    onEnter: (() -> Unit)? = null, enabled: Boolean = true
) {
    val action = if (row.expandable) onToggle else onEnter ?: onToggle
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = categoryIndent(row.depth)),
        shape = RoundedCornerShape(10.dp),
        color = if (row.depth == 0) MaterialTheme.colorScheme.surfaceVariant
            else MaterialTheme.colorScheme.surface
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(enabled = enabled, onClick = action)
                .padding(horizontal = 12.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (row.expandable) {
                    Icon(if (row.open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        if (row.open) "收起" else "展开", modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(title, style = if (row.depth == 0) MaterialTheme.typography.titleSmall
                    else MaterialTheme.typography.bodyMedium,
                    fontWeight = if (row.depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f))
            }
            if (onEnter != null) IconButton(onClick = onEnter, enabled = enabled) {
                Icon(Icons.Default.ChevronRight, "进入" + row.node.title)
            }
        }
    }
}

@Composable
private fun BusinessOption(option: FilterLink, onOpen: (String) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true) {
    when (option.kind) {
        ControlKind.SINGLE, ControlKind.SORT -> Row(
            modifier.clickable(enabled = enabled && !option.disabled) { onOpen(option.url) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = option.selected, onClick = null, enabled = enabled && !option.disabled)
            Spacer(Modifier.width(8.dp))
            Text(option.title)
        }
        ControlKind.MULTIPLE, ControlKind.LINK ->
            FilterChip(selected = option.selected, onClick = { onOpen(option.url) }, enabled = enabled && !option.disabled,
                modifier = modifier, label = { Text(option.title) })
    }
}

internal sealed interface FilterRenderItem {
    val key: String
    data class Header(val row: CategoryRow<FilterGroup>, val title: String) : FilterRenderItem {
        override val key = "header|${row.node.id}"
    }
    data class Options(override val key: String, val depth: Int, val links: List<FilterLink>) : FilterRenderItem
    data class Label(override val key: String, val title: String) : FilterRenderItem
}

internal fun filterRenderItems(roots: List<CategoryNode<FilterGroup>>, sorting: List<FilterGroup>,
    isOpen: (CategoryNode<FilterGroup>) -> Boolean): List<FilterRenderItem> = buildList {
    visibleCategoryRows(roots, { it.entries.isNotEmpty() }, isOpen).forEach { row ->
        val links = row.node.entries.flatMap { it.links }.distinctBy { it.title to it.url }
        val selected = links.count { it.selected }
        val title = row.node.title + (if (links.isNotEmpty()) " (${links.size})" else "") +
            (if (selected > 0) " · 已选 $selected" else "")
        add(FilterRenderItem.Header(row, title))
        if (row.open) links.chunked(2).forEachIndexed { index, pair ->
            add(FilterRenderItem.Options("options|${row.node.id}|$index", row.depth + 1, pair))
        }
    }
    if (sorting.isNotEmpty()) {
        add(FilterRenderItem.Label("sort", "排序"))
        sorting.forEachIndexed { index, group ->
            if (sorting.size > 1) add(FilterRenderItem.Label("sort|$index", group.title))
            group.links.forEachIndexed { n, link ->
                add(FilterRenderItem.Options("sort|$index|$n", 0, listOf(link)))
            }
        }
    }
}

internal data class FilterPresentation(
    val query: String, val onQuery: (String) -> Unit, val showSearch: Boolean,
    val emptyMessage: String?, val entries: List<FilterRenderItem>,
    val toggle: (CategoryRow<FilterGroup>) -> Unit
)

@Composable
internal fun rememberFilterPresentation(groups: List<FilterGroup>, route: String,
    expansion: SectionExpansion): FilterPresentation {
    var query by rememberSaveable(route) { mutableStateOf("") }
    val filters = remember(groups) { groups.filter { it.role == GroupRole.FILTER } }
    val sorting = remember(groups) { groups.filter { it.role == GroupRole.SORT } }
    val terms = remember(query) { query.trim().split(Regex("\\s+")).filter { it.isNotBlank() } }
    val searching = terms.isNotEmpty()
    val visible = remember(filters, terms) {
        filters.mapNotNull { group ->
            val path = group.categoryPath().joinToString(" ")
            val matches = group.links.filter { link -> terms.all { "$path ${link.title}".contains(it, ignoreCase = true) } }
            if (matches.isEmpty()) null else group.copy(links = matches)
        }
    }
    val roots = remember(visible) { categoryTree(visible) { it.categoryPath() } }
    val scope = "filter|$route"
    val diagnostics = LocalCatalogDiagnostics.current
    val entries = filterRenderItems(roots, sorting) { searching || expansion.isOpen("$scope|${it.id}") }
    return FilterPresentation(query, { query = it }, filters.isNotEmpty(),
        if (entries.isEmpty()) if (groups.isEmpty()) "暂时没有可用选项" else "没有匹配的分类" else null,
        entries, { row -> if (!searching) { diagnostics?.event("category_expand", "depth" to row.depth, "open" to (!row.open).asLog()); expansion.toggle(scope, row.node, roots.siblingsOf(row.node), row.open) } })
}

/** Each visible header and each option row gets its own lazy item, including large expanded groups. */
internal fun LazyListScope.categoryFilterItems(model: FilterPresentation, onOpen: (String) -> Unit,
    enabled: Boolean = true, showSearch: Boolean = true, horizontalPadding: Int = 0) {
    if (showSearch && model.showSearch) item(key = "filter-search") {
        OutlinedTextField(model.query, model.onQuery, label = { Text("搜索分类") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding.dp))
    }
    model.emptyMessage?.let { message -> item(key = "filter-empty") {
        Text(message, modifier = Modifier.padding(horizontal = horizontalPadding.dp))
    } }
    items(model.entries, key = { it.key }, contentType = {
        when (it) { is FilterRenderItem.Header -> "header"; is FilterRenderItem.Options -> "options"; is FilterRenderItem.Label -> "label" }
    }) { entry ->
        Box(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding.dp)) {
            when (entry) {
                is FilterRenderItem.Header -> CategoryTreeHeader(entry.row, entry.title,
                    onToggle = { model.toggle(entry.row) })
                is FilterRenderItem.Options -> Row(Modifier.fillMaxWidth().padding(start = categoryIndent(entry.depth)),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    entry.links.forEach { option -> BusinessOption(option, onOpen, Modifier.weight(1f), enabled) }
                    if (entry.depth > 0 && entry.links.size == 1) Spacer(Modifier.weight(1f))
                }
                is FilterRenderItem.Label -> Text(entry.title, style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
