@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yagay.yjavdb

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun CatalogTopBar(tab: PageTab, login: Boolean, webMode: Boolean, webDetail: Boolean,
    detail: Boolean, rendererGone: Boolean, loading: Boolean, onRestore: () -> Unit,
    onFinishLogin: () -> Unit, onNative: () -> Unit, onBack: () -> Unit, onMenu: () -> Unit,
    onToggleWebDetail: () -> Unit, onFilter: () -> Unit, onSearch: () -> Unit, onLogin: () -> Unit,
    onWeb: () -> Unit, onDiagnostics: () -> Unit, onRefresh: () -> Unit, onMagnets: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(title = { Text(if (login) "账号登录" else if (webMode || webDetail) "网页浏览"
        else if (detail) "详情" else tab.title, fontWeight = FontWeight.Bold) },
        navigationIcon = {
            when {
                rendererGone -> IconButton(onClick = onRestore) { Icon(Icons.Default.Refresh, "恢复网页") }
                login -> IconButton(onClick = onFinishLogin) { Icon(Icons.Default.ArrowBack, "返回 App") }
                webMode || webDetail -> IconButton(onClick = onNative) { Icon(Icons.Default.ArrowBack, "返回原生界面") }
                detail -> IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") }
                else -> IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "网站栏目") }
            }
        },
        actions = {
            if (rendererGone) {
                IconButton(onClick = onDiagnostics) { Icon(Icons.Default.Info, "导出应用诊断") }
            } else if (!login) {
                if (detail && !webMode && !webDetail) IconButton(onClick = onToggleWebDetail) {
                    Icon(Icons.Default.Language, "切换网页显示")
                }
                if (!webMode && !detail && tab in setOf(PageTab.HOME, PageTab.LIST, PageTab.RANK))
                    IconButton(onClick = onFilter) { Icon(Icons.Default.Tune, "分类筛选") }
                if (!webMode && !detail) IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "搜索") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "更多操作") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("账号登录") }, onClick = { menu = false; onLogin() },
                            leadingIcon = { Icon(Icons.Default.AccountCircle, null) })
                        DropdownMenuItem(text = { Text("浏览完整网页") }, onClick = { menu = false; onWeb() },
                            leadingIcon = { Icon(Icons.Default.OpenInBrowser, null) })
                        DropdownMenuItem(text = { Text("导出应用诊断") },
                            onClick = { menu = false; onDiagnostics() }, leadingIcon = { Icon(Icons.Default.Info, null) })
                        DropdownMenuItem(text = { Text("刷新数据") }, onClick = { menu = false; onRefresh() },
                            leadingIcon = { Icon(Icons.Default.Refresh, null) })
                        if (detail) DropdownMenuItem(text = { Text("资源") }, onClick = { menu = false; onMagnets() },
                            leadingIcon = { Icon(Icons.Default.Link, null) })
                    }
                }
            }
        })
}

@Composable
internal fun CatalogBottomBar(tab: PageTab, onSelect: (PageTab) -> Unit) {
    NavigationBar {
        listOf(PageTab.HOME, PageTab.LIST, PageTab.HISTORY, PageTab.SAVED, PageTab.MINE).forEach { item ->
            NavigationBarItem(selected = tab == item || (tab == PageTab.RANK && item == PageTab.LIST), onClick = { onSelect(item) },
                icon = { Icon(when (item) {
                    PageTab.HOME -> Icons.Default.Home
                    PageTab.LIST -> Icons.Default.GridView
                    PageTab.HISTORY -> Icons.Default.History
                    PageTab.RANK -> Icons.Default.EmojiEvents
                    PageTab.SEARCH -> Icons.Default.Search
                    PageTab.SAVED -> Icons.Default.Bookmark
                    PageTab.MINE -> Icons.Default.Person
                }, item.title) }, label = { Text(item.title) })
        }
    }
}
