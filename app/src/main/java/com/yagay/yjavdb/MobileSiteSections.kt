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
    currentUrl: String,
    navigation: SiteNavigation?,
    filters: SiteFilters?,
    rankingMode: Boolean,
    expansion: SectionExpansion,
    onOpen: (String) -> Unit,
    onFilters: () -> Unit,
    onPrimary: (String) -> Unit = onOpen,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val url = currentUrl.substringBefore('?').trimEnd('/')
        val isTagsPage = runCatching { java.net.URI(currentUrl).path.trimEnd('/') == "/tags" }.getOrDefault(false)
        if (isTagsPage) {
            val mainEntries = navigation?.categories.orEmpty().filter {
                runCatching { java.net.URI(it.url).path.trimEnd('/') == "/tags" }.getOrDefault(false)
            }.distinctBy { it.url }
            if (mainEntries.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    mainEntries.forEach { entry ->
                        FilterChip(selected = entry.url == currentUrl,
                            onClick = { onPrimary(entry.url) }, label = { Text(entry.title) })
                    }
                }
            }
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
                AssistChip(onClick = { onPrimary("https://javdb.com/tags") },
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
        CategoryFilterGroups(pageGroups, url, expansion, onOpen)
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
            val roots = menu.filter { it.path.isEmpty() }
            val dynamic = navigation?.links.orEmpty().filter(::isSiteSectionLink).filterNot { link ->
                link in menu || mobileSiteEntries.any { it.url.trimEnd('/') == link.url.trimEnd('/') }
            }.distinctBy { it.url }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val fallback = mobileSiteEntries.filter { entry ->
                    roots.none { menuSection(it.url) == menuSection(entry.url) }
                }
                items(fallback) { entry ->
                    ListItem(headlineContent = { Text(entry.title) },
                        supportingContent = { Text(entry.hint) },
                        trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                        modifier = Modifier.clickable { onOpen(entry.url) })
                }
                items(roots, key = { it.title + "|" + it.url }) { root ->
                    val children = menu.filter {
                        it.path.firstOrNull() == root.title && menuSection(it.url) == menuSection(root.url)
                    }
                    val stateKey = root.title + "|" + menuSection(root.url)
                    val open = expansion.isOpen(stateKey)
                    ListItem(
                        headlineContent = {
                            Text(root.title, Modifier.fillMaxWidth().clickable { onOpen(root.url) }
                                .padding(vertical = 12.dp))
                        },
                        trailingContent = {
                            if (children.isNotEmpty()) {
                                IconButton(onClick = { expansion.setOpen(stateKey, !open) }) {
                                    Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        (if (open) "收起" else "展开") + root.title)
                                }
                            } else {
                                IconButton(onClick = { onOpen(root.url) }) {
                                    Icon(Icons.Default.ChevronRight, "进入" + root.title)
                                }
                            }
                        }
                    )
                    if (open) children.forEach { link ->
                        ListItem(
                            headlineContent = { Text((link.path.drop(1) + link.title).joinToString(" / ")) },
                            modifier = Modifier.fillMaxWidth().clickable { onOpen(link.url) }.padding(start = 20.dp)
                        )
                    }
                }
                if (dynamic.isNotEmpty()) {
                    item { Text("其他网站栏目", style = MaterialTheme.typography.titleMedium) }
                    items(dynamic, key = { it.url }) { link ->
                        ListItem(headlineContent = { Text(link.title) },
                            trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                            modifier = Modifier.clickable { onOpen(link.url) })
                    }
                }
            }
        }
    }
}

private fun menuSection(url: String): String =
    java.net.URI(url).path.orEmpty().trim('/').substringBefore('/')

@Composable
private fun BusinessOption(option: FilterLink, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    when (option.kind) {
        ControlKind.SINGLE, ControlKind.SORT -> Row(
            modifier.clickable { onOpen(option.url) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = option.selected, onClick = null)
            Spacer(Modifier.width(8.dp))
            Text(option.title)
        }
        ControlKind.MULTIPLE, ControlKind.LINK ->
            FilterChip(selected = option.selected, onClick = { onOpen(option.url) },
                modifier = modifier, label = { Text(option.title) })
    }
}

@Composable
internal fun CategoryFilterGroups(
    groups: List<FilterGroup>, route: String, expansion: SectionExpansion, onOpen: (String) -> Unit
) {
    var query by rememberSaveable(route) { mutableStateOf("") }
    val filters = groups.filter { it.role == GroupRole.FILTER }
    val sorting = groups.filter { it.role == GroupRole.SORT }
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val visible = filters.mapNotNull { group ->
        val matches = group.links.filter { link ->
            terms.all { (group.title + " " + link.title).contains(it, ignoreCase = true) }
        }
        if (matches.isEmpty()) null else group to matches
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (filters.isNotEmpty()) OutlinedTextField(query, { query = it },
            label = { Text("搜索分类") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (visible.isEmpty() && sorting.isEmpty()) Text(if (groups.isEmpty()) "暂时没有可用选项" else "没有匹配的分类")
        visible.forEach { (group, matches) ->
            key(group.id) {
                val stateKey = route + "|" + group.id
                val searching = terms.isNotEmpty()
                val selected = group.links.count { it.selected }
                val open = searching || expansion.isOpen(stateKey, default = selected > 0)
                TextButton(onClick = { expansion.setOpen(stateKey, !open) },
                    enabled = !searching, modifier = Modifier.fillMaxWidth()) {
                    Text(group.title + " (" + group.links.size + ")" +
                        if (selected > 0) " · 已选 $selected" else "", modifier = Modifier.weight(1f))
                    Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        if (open) "收起" else "展开")
                }
                if (open) {
                    matches.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { option ->
                                BusinessOption(option, { url ->
                                    expansion.setOpen(stateKey, true)
                                    onOpen(url)
                                }, Modifier.weight(1f))
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                HorizontalDivider()
            }
        }
        if (sorting.isNotEmpty()) {
            Text("排序", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            sorting.forEach { group ->
                if (sorting.size > 1) Text(group.title, style = MaterialTheme.typography.labelMedium)
                group.links.forEach { option -> BusinessOption(option, onOpen, Modifier.fillMaxWidth()) }
            }
        }
    }
}
