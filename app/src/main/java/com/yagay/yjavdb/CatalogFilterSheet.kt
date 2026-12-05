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
    scroll: LazyListState, onColumns: (Int) -> Unit, onFilter: (String) -> Unit,
    onWebsite: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        val groups = remember(page.snapshot) { CategoryRepository.groups(page.snapshot) }
        val presentation = rememberFilterPresentation(groups, page.url.substringBefore('?').trimEnd('/'), expansion)
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
            Text("分类与筛选", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            if (page.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f), state = scroll, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { ListDisplayOptions(columns, onColumns) }
                categoryFilterItems(presentation, onFilter, enabled = !page.loading)
            }
            TextButton(onClick = onWebsite, modifier = Modifier.fillMaxWidth()) { Text("在网页查看全部选项") }
        }
    }
}
