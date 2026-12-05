package com.yagay.yjavdb

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Composable
internal fun CatalogBrowserBar(address: String, onAddress: (String) -> Unit, canBack: Boolean, canForward: Boolean,
    onBack: () -> Unit, onForward: () -> Unit, onNavigate: (String) -> Unit, onRefresh: () -> Unit) {
    val submit = { if (address.isNotBlank()) onNavigate(address.trim()) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(enabled = canBack, onClick = onBack) { Icon(Icons.Default.ChevronLeft, "网页后退") }
        IconButton(enabled = canForward, onClick = onForward) { Icon(Icons.Default.ChevronRight, "网页前进") }
        OutlinedTextField(address, onAddress, singleLine = true, modifier = Modifier.weight(1f),
            label = { Text("网址") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }))
        IconButton(onClick = submit, enabled = address.isNotBlank()) { Icon(Icons.Default.ArrowForward, "前往") }
        IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "刷新") }
    }
}
@Composable
internal fun CatalogSearchScreen(query: String, onQuery: (String) -> Unit, onSubmit: (String) -> Unit) {
    val submit = { if (query.isNotBlank()) onSubmit(query.trim()) }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(query, onQuery, singleLine = true, label = { Text("搜索关键词") },
            modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }))
        Button(onClick = submit, enabled = query.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("搜索") }
        Text("使用网站自身的搜索结果，不执行后台批量抓取。", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
