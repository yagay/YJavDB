package com.yagay.yjavdb

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun ResourceScanSettingsPanel(controller: ResourcePreviewController) {
    val settings by controller.settings.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    ListItem(headlineContent = { Text("仅进入详情页检测") },
        supportingContent = { Text("首页、分类、搜索只显示本地已确认标记，不读取磁力或发起额外检测请求。") },
        trailingContent = { Text("固定开启") })
    ListItem(headlineContent = { Text("LTX 磁力优先排序") },
        supportingContent = { Text("匹配的链接排在前面，其他链接保留原顺序。") },
        trailingContent = { Switch(settings.ltxFirst, { controller.update(settings.copy(ltxFirst = it)) }) })
    ListItem(headlineContent = { Text("LTX 标记有效期") }, trailingContent = { Text("永久") })
    ListItem(headlineContent = { Text("115 标记有效期") },
        supportingContent = { Text("历史确认记录保存在本地；不代表云端文件仍然存在。") },
        trailingContent = { Text("永久") })
    TextButton(onClick = { confirm = true }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("清除检测时间缓存") }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("清除检测时间缓存？") },
        text = { Text("不会删除 LTX、115 永久标记、收藏或历史记录。") },
        confirmButton = { TextButton(onClick = { controller.clearTimestamps(); confirm = false }) { Text("清除") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
}
