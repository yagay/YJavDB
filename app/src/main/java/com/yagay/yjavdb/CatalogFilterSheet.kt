@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yagay.yjavdb

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun CatalogFilterSheet(page: CatalogPageState, columns: Int, expansion: SectionExpansion,
    scroll: LazyListState, hideVisited: Boolean, onHideVisited: (Boolean) -> Unit,
    autoSkipEnabled: Boolean, autoSkipLimit: Int, onAutoSkipEnabled: (Boolean) -> Unit, onAutoSkipLimit: (Int) -> Unit,
    onColumns: (Int) -> Unit, onFilter: (String) -> Unit,
    onWebsite: () -> Unit, defaultFilter: DefaultFilter?, onSaveDefault: (DefaultFilter?) -> Unit,
    onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        val groups = remember(page.snapshot) { CategoryRepository.groups(page.snapshot) }
        val presentation = rememberFilterPresentation(groups, page.url.substringBefore('?').trimEnd('/'), expansion)
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
            Text("分类与筛选", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            if (page.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f), state = scroll, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { DefaultFilterPanel(defaultFilter, DefaultFilter.fromPage(page), onSaveDefault) }
                item { ListDisplayOptions(columns, onColumns) }
                item {
                    ListItem(headlineContent = { Text("隐藏已浏览") },
                        supportingContent = { Text("隐藏永久记录中已成功打开过详情的影片，关闭后重新显示。") },
                        trailingContent = { Switch(hideVisited,onHideVisited) })
                    ListItem(headlineContent = { Text("自动跳过空白页") },
                        supportingContent = { Text("隐藏已浏览或115已有后，自动查找下一页符合条件的影片。") },
                        trailingContent = { Switch(autoSkipEnabled,onAutoSkipEnabled) })
                    if (autoSkipEnabled) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text("单次自动翻页上限：$autoSkipLimit 页",style=MaterialTheme.typography.bodySmall)
                        Slider(value=autoSkipLimit.toFloat(),onValueChange={onAutoSkipLimit(it.toInt())},valueRange=1f..20f,steps=18)
                    }
                }
                categoryFilterItems(presentation, onFilter, enabled = !page.loading)
            }
            TextButton(onClick = onWebsite, modifier = Modifier.fillMaxWidth()) { Text("在网页查看全部选项") }
        }
    }
}

@Composable
private fun DefaultFilterPanel(saved: DefaultFilter?, current: DefaultFilter?, onSave: (DefaultFilter?) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("启动默认筛选", style = MaterialTheme.typography.titleSmall)
        Text(saved?.let { "已保存：${it.label}" } ?: "未设置，下次启动进入首页",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (current != null && saved != null && DefaultFilter.sameDestination(current.url,saved.url))
            Text("当前筛选已设为默认", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { current?.let { onSave(it) } },
                enabled = current != null && (saved == null || !DefaultFilter.sameDestination(current.url,saved.url)), modifier = Modifier.weight(1f)) {
                Text("将当前筛选设为默认")
            }
            if (saved != null) TextButton(onClick = { onSave(null) }) { Text("取消默认") }
        }
        if (current == null) Text("请先选择筛选条件并等待结果加载完成。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
    }
}
