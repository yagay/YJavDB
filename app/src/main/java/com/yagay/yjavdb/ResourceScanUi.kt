package com.yagay.yjavdb

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun VisibleResourceScan(controller: ResourcePreviewController, route: String,
    grid: LazyGridState, cards: List<MovieCard>, agent: String, active: Boolean) {
    val settings by controller.settings.collectAsState()
    val status by controller.status.collectAsState()
    val progress by controller.progress.collectAsState()
    val currentCards by rememberUpdatedState(cards.map { it.url }.toSet())
    val requests = remember(route) { Channel<Unit>(Channel.CONFLATED) }
    fun visible(): List<String> = grid.layoutInfo.visibleItemsInfo.mapNotNull { item ->
        (item.key as? String)?.takeIf { it in currentCards }
    }
    LaunchedEffect(controller, route, grid, agent, active, settings) {
        if (!active || settings.mode == ResourceScanMode.CACHE) return@LaunchedEffect
        controller.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (settings.mode == ResourceScanMode.VISIBLE) {
                snapshotFlow { if (grid.isScrollInProgress) emptyList() else visible() }
                    .distinctUntilChanged().conflate().collect { urls ->
                        if (urls.isNotEmpty()) {
                            delay(500)
                            controller.scan(urls,agent) { url ->
                                !grid.isScrollInProgress && url in visible()
                            }
                        }
                    }
            } else requests.receiveAsFlow().collect { controller.scan(visible(),agent) { url ->
                !grid.isScrollInProgress && url in visible()
            } }
        }
    }
    if (settings.mode != ResourceScanMode.CACHE) {
        // Keep the grid viewport stable while scan state changes: a height change
        // would change visibleItemsInfo and cancel the running request.
        Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            val message = if (status == ResourceScanStatus.RUNNING) "正在检测 ${progress.first}/${progress.second}" else
                status.label.ifBlank { if (settings.mode == ResourceScanMode.VISIBLE) "可见条目自动检测" else "手动检测" }
            Text(message,
                style = MaterialTheme.typography.labelMedium, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (settings.mode == ResourceScanMode.MANUAL) TextButton(
                onClick = { requests.trySend(Unit) }, enabled = active && status != ResourceScanStatus.RUNNING) {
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
    ResourceScanMode.entries.forEach { mode ->
        ListItem(headlineContent = { Text(mode.label) },
            leadingContent = { RadioButton(selected = settings.mode == mode,
                onClick = { controller.update(settings.copy(mode = mode)) }) })
    }
    Text("已确认标记的检测缓存有效期", modifier = Modifier.padding(start = 16.dp, top = 8.dp),
        style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ResourceScanSettings.hours.forEach { hours ->
            FilterChip(selected = settings.ttlHours == hours,
                onClick = { controller.update(settings.copy(ttlHours = hours)) },
                label = { Text(if (hours < 24) "${hours}h" else "${hours/24}d") })
        }
    }
    TextButton(onClick = { confirm = true }) { Text("清除检测时间缓存") }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("清除检测时间缓存？") },
        text = { Text("已有封面标记和收藏不会删除。之后重新检测可见条目。") },
        confirmButton = { TextButton(onClick = { controller.clearTimestamps(); confirm = false }) { Text("清除") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
}
