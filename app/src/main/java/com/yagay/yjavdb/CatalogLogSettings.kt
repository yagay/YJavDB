package com.yagay.yjavdb

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun CatalogLogSettings(logs: CatalogDiagnostics, export: () -> Unit) {
    val enabled by logs.enabled.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    ListItem(headlineContent = { Text("记录应用日志") },
        supportingContent = { Text("保留最近约 1 MB 日志，关闭后停止记录。") },
        trailingContent = { Switch(enabled, logs::setEnabled) })
    ListItem(headlineContent = { Text("导出完整日志") },
        supportingContent = { Text("应用操作、网页解析、存储、登录和联动状态") },
        modifier = Modifier.clickable(onClick = export))
    ListItem(headlineContent = { Text("清除日志") }, modifier = Modifier.clickable { confirm = true })
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("清除所有日志？") },
        text = { Text("不会删除收藏、历史记录或设置。") },
        confirmButton = { TextButton(onClick = { logs.clear(); confirm = false }) { Text("清除") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
}
