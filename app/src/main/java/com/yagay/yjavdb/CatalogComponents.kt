package com.yagay.yjavdb

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun CatalogEmptyState(loading: Boolean, error: String?, message: String, modifier: Modifier = Modifier,
    retry: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        if (loading) CircularProgressIndicator(Modifier.size(30.dp))
        Text(if (loading) "正在加载" else error ?: message, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp))
        if (!loading) OutlinedButton(onClick = retry) { Text("重试 / 刷新") }
    }
}

@Composable
internal fun SavedPageRow(page: Page, userAgent: String, onOpen: () -> Unit) {
    ListItem(headlineContent = { Text(page.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (page.code.isNotBlank()) ({ Text(page.code) }) else null,
        leadingContent = if (page.cover.isNotBlank()) ({
            CoverImage(page.cover, page.url, userAgent, page.title, Modifier.width(54.dp).height(76.dp), workUrl = page.url)
        }) else null,
        trailingContent = if (page.cover.isBlank()) ({ ResourceBadges(LocalResourceState.current.flags(page.url)) }) else null,
        modifier = Modifier.clickable(onClick = onOpen))
}
@Composable
internal fun Y115SettingsPanel(state: LinkState, counts: Y115MatchCounts, update: (LinkSettings) -> Unit, refresh: () -> Unit) {
    val settings = state.settings
    ListItem(headlineContent = { Text("Y115 联动") },
        supportingContent = { Text(if (state.syncing) "正在同步" else state.mirror.message) },
        trailingContent = { Switch(settings.enabled, { update(settings.copy(enabled = it)) }) })
    val index = state.indexCounts
    ListItem(headlineContent = { Text("Y115 已同步索引") },
        supportingContent = {
            Text(if (index == null) "尚未成功同步；进入详情页后读取本地索引"
                else "上次成功同步 · 已保存 ${index.saved} / 已播放 ${index.played} / 临时 ${index.temp}\n分类可能重叠，总数按磁力去重")
        }, trailingContent = { Text(index?.let { "${it.total} 个" } ?: "—") })
    ListItem(headlineContent = { Text("YJavDB 已检测") },
        supportingContent = { Text("累计已读取详情页磁力 · ${counts.scannedHashes} 个去重磁力") },
        trailingContent = { Text("${counts.scannedWorks} 部") })
    ListItem(headlineContent = { Text("115 已确认匹配") },
        supportingContent = { Text("永久历史标记 · ${counts.ownedHashes} 个去重磁力") },
        trailingContent = { Text("${counts.ownedWorks} 部") })
    ListItem(headlineContent = { Text("LTX 已确认磁力") },
        supportingContent = { Text("本地永久记录") }, trailingContent = { Text("${counts.ltxHashes} 个") })
    HorizontalDivider()
    ListItem(headlineContent = { Text("隐藏 115 已有资源") },
        trailingContent = { Switch(settings.hideOwned, { update(settings.copy(hideOwned = it)) }, enabled = settings.enabled) })
    Text("计入已有状态", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = CatalogStyle.pagePadding, top = CatalogStyle.gridPadding))
    ListItem(headlineContent = { Text("已保存") }, trailingContent = {
        Switch(settings.saved, { update(settings.copy(saved = it)) }, enabled = settings.enabled) })
    ListItem(headlineContent = { Text("已播放") }, trailingContent = {
        Switch(settings.played, { update(settings.copy(played = it)) }, enabled = settings.enabled) })
    ListItem(headlineContent = { Text("临时资源") }, trailingContent = {
        Switch(settings.temp, { update(settings.copy(temp = it)) }, enabled = settings.enabled) })
    HorizontalDivider()
    ListItem(headlineContent = { Text("仅详情页同步本地索引") },
        supportingContent = { Text("永久保留已确认的历史记录；关闭联动只隐藏标记，不清除记录。") },
        trailingContent = { Text("固定开启") })
}
