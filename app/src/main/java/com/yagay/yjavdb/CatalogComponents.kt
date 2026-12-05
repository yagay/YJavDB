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
internal fun Y115SettingsPanel(state: LinkState, update: (LinkSettings) -> Unit, refresh: () -> Unit) {
    val settings = state.settings
    ListItem(headlineContent = { Text("Y115 联动") },
        supportingContent = { Text(if (state.syncing) "正在同步" else state.mirror.message) },
        trailingContent = { Switch(settings.enabled, { update(settings.copy(enabled = it)) }) })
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
    Text("同步时机", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
    ListItem(headlineContent = { Text("启动时同步") }, trailingContent = {
        Switch(settings.startup, { update(settings.copy(startup = it)) }, enabled = settings.enabled) })
    ListItem(headlineContent = { Text("返回前台同步") }, trailingContent = {
        Switch(settings.resume, { update(settings.copy(resume = it)) }, enabled = settings.enabled) })
    ListItem(headlineContent = { Text("索引变化时同步") }, trailingContent = {
        Switch(settings.autoRefresh, { update(settings.copy(autoRefresh = it)) }, enabled = settings.enabled) })
    TextButton(enabled = settings.enabled && !state.syncing, onClick = refresh) { Text("刷新 Y115 索引") }
}
