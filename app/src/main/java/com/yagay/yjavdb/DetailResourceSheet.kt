package com.yagay.yjavdb

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect

/** Native standard sheet, not a dialog: detail content and footer remain interactive. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailResourceSheet(
    modifier: Modifier,
    visible: Boolean,
    ltxOnlyOnOpen: Boolean,
    ltxFirst: Boolean,
    magnets: List<Magnet>,
    onDismiss: () -> Unit,
    onMagnet: (Magnet) -> Unit,
    onMagnetLongPress: (Magnet) -> Unit,
    body: @Composable (Modifier) -> Unit
) {
    val resources = LocalResourceState.current
    val sorted = remember(magnets, resources, ltxFirst, ltxOnlyOnOpen) {
        resources.prioritize(magnets, ltxFirst || ltxOnlyOnOpen)
    }
    val sheet = rememberStandardBottomSheetState(
        initialValue = SheetValue.Hidden,
        skipHiddenState = false
    )
    val scaffold = rememberBottomSheetScaffoldState(bottomSheetState = sheet)
    val latestDismiss by rememberUpdatedState(onDismiss)
    var showAll by remember(visible, ltxOnlyOnOpen) { mutableStateOf(!ltxOnlyOnOpen) }

    LaunchedEffect(visible, ltxOnlyOnOpen, sheet) {
        if (visible) {
            snapshotFlow { sheet.hasPartiallyExpandedState }.first { it }
            if (ltxOnlyOnOpen) sheet.partialExpand() else sheet.expand()
        } else if (sheet.currentValue != SheetValue.Hidden || sheet.targetValue != SheetValue.Hidden) {
            sheet.hide()
        }
    }
    LaunchedEffect(visible, sheet) {
        if (visible) {
            var wasShown = sheet.currentValue != SheetValue.Hidden
            snapshotFlow { sheet.currentValue }.collect { value ->
                when (value) {
                    SheetValue.Expanded -> {
                        wasShown = true
                        showAll = true
                    }
                    SheetValue.PartiallyExpanded -> wasShown = true
                    SheetValue.Hidden -> if (wasShown) latestDismiss()
                }
            }
        }
    }

    BoxWithConstraints(modifier) {
        val peek = maxHeight * 0.30f
        val expanded = maxHeight * 0.72f
        val reserved = if (!visible || sheet.currentValue == SheetValue.Hidden) 0.dp
            else if (sheet.currentValue == SheetValue.Expanded) expanded else peek
        val rows = if (showAll || !ltxOnlyOnOpen) sorted else sorted.filter { resources.flags(it).ltx }
        BottomSheetScaffold(
            modifier = Modifier.fillMaxSize(),
            scaffoldState = scaffold,
            sheetPeekHeight = peek,
            sheetSwipeEnabled = visible,
            sheetDragHandle = null,
            sheetContent = {
                Column(
                    Modifier.fillMaxWidth().height(expanded).padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        BottomSheetDefaults.DragHandle()
                    }
                    Text("磁力资源 · ${magnets.size}", style = MaterialTheme.typography.titleMedium)
                    if (magnets.isEmpty()) {
                        Text("当前影片暂无可读取的磁力链接。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(rows, key = { it.uri }) { magnet ->
                            MagnetResourceRow(magnet, resources.flags(magnet),
                                onClick = { onMagnet(magnet) }, onLongClick = { onMagnetLongPress(magnet) })
                        }
                    }
                }
            }
        ) {
            body(Modifier.fillMaxSize().padding(bottom = reserved))
        }
    }
}
