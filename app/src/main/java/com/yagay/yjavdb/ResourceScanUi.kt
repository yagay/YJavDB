package com.yagay.yjavdb

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun VisibleResourceScan(controller: ResourcePreviewController, route: String,
    grid: LazyGridState, cards: List<MovieCard>, agent: String, active: Boolean) {
    val settings by controller.settings.collectAsState()
    val status by controller.status.collectAsState()
    val progress by controller.progress.collectAsState()
    val currentCards by rememberUpdatedState(cards.map { it.url }.toSet())
    val owner = remember(controller,route,grid,agent) { Any() }
    DisposableEffect(controller,owner) { onDispose { controller.detachViewport(owner) } }
    fun visible(): List<String> = grid.layoutInfo.visibleItemsInfo.mapNotNull { item ->
        (item.key as? String)?.takeIf { it in currentCards }
    }
    LaunchedEffect(controller,owner,active,settings) {
        if (!active || !settings.listEnabled) {
            controller.detachViewport(owner)
            return@LaunchedEffect
        }
        try {
            snapshotFlow { if (grid.isScrollInProgress) emptyList() else visible() }
                .distinctUntilChanged().collectLatest { urls ->
                    if (settings.mode == ResourceScanMode.MANUAL) controller.restrictViewport(owner,urls)
                    else {
                        // Drop obsolete queued work immediately while scrolling. Only
                        // the short UI debounce is cancelled, not the independent worker.
                        if (urls.isEmpty()) controller.submitViewport(owner,agent,emptyList())
                        else {
                            controller.submitViewport(owner,agent,emptyList())
                            delay(500)
                            controller.submitViewport(owner,agent,urls)
                        }
                    }
                }
        } finally { controller.detachViewport(owner) }
    }
    if (settings.listEnabled) {
        // Keep the grid viewport stable while scan state changes: a height change
        // would change visibleItemsInfo and cancel the running request.
        Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            val message = if (status == ResourceScanStatus.RUNNING) "检测 ${progress.handled}/${progress.total} · 缓存 ${progress.cached}" else
                status.label.ifBlank { if (settings.mode == ResourceScanMode.VISIBLE) "可见条目自动检测" else "手动检测" }
            Text(message,
                style = MaterialTheme.typography.labelMedium, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (settings.mode == ResourceScanMode.MANUAL) TextButton(
                onClick = { controller.submitViewport(owner,agent,visible(),manual=true) }, enabled = active && !grid.isScrollInProgress && status != ResourceScanStatus.RUNNING) {
                Text("检测可见条目")
            }
        }
    }
}

@Composable
internal fun ResourceScanSettingsPanel(controller: ResourcePreviewController) {
    val settings by controller.settings.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    Text("优先轻量读取，可见条目按需检测。遇到网站限制立即暂停。",
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
    ListItem(headlineContent = { Text("仅进入详情页时检测") },
        supportingContent = { Text("开启后关闭列表检测，进入详情页时更新标记；已有标记仍然显示。") },
        trailingContent = { Switch(checked = settings.detailOnly,
            onCheckedChange = { controller.update(settings.copy(detailOnly = it)) }) })
    ResourceScanMode.entries.forEach { mode ->
        ListItem(headlineContent = { Text(mode.label) },
            leadingContent = { RadioButton(selected = settings.mode == mode,
                enabled = !settings.detailOnly,
                onClick = { controller.update(settings.copy(mode = mode)) }) })
    }
    Text("已确认标记的检测缓存有效期", modifier = Modifier.padding(start = 16.dp, top = 8.dp),
        style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ResourceScanSettings.positiveHours.forEach { hours ->
            FilterChip(selected = settings.ttlHours == hours,
                onClick = { controller.update(settings.copy(ttlHours = hours)) },
                label = { Text(ResourceScanSettings.ttlLabel(hours)) })
        }
    }
    Text("已读取但未发现标记的缓存有效期", modifier = Modifier.padding(start = 16.dp, top = 8.dp),
        style = MaterialTheme.typography.titleSmall)
    Text("有效读取结果短期复用；空页面和读取失败不会被当成确定结果。",
        modifier = Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ResourceScanSettings.hours.forEach { hours ->
            FilterChip(selected = settings.negativeTtlHours == hours,
                onClick = { controller.update(settings.copy(negativeTtlHours = hours)) },
                label = { Text(ResourceScanSettings.ttlLabel(hours)) })
        }
    }
    TextButton(onClick = { confirm = true }) { Text("清除检测时间缓存") }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("清除检测时间缓存？") },
        text = { Text("已有封面标记和收藏不会删除。永久有效的已确认标记仍然有效；其他记录按检测模式重新读取。") },
        confirmButton = { TextButton(onClick = { controller.clearTimestamps(); confirm = false }) { Text("清除") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
}
