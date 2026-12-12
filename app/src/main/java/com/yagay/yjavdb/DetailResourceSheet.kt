package com.yagay.yjavdb

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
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
    val ltxRows = remember(sorted, resources) { sorted.filter { resources.flags(it).ltx } }
    val sheet = rememberStandardBottomSheetState(
        initialValue = SheetValue.Hidden,
        skipHiddenState = false
    )
    val scaffold = rememberBottomSheetScaffoldState(bottomSheetState = sheet)
    val latestDismiss by rememberUpdatedState(onDismiss)
    val scope = rememberCoroutineScope()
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
        val density = LocalDensity.current
        // Measure the real rows at the available width, including wrapped titles,
        // metadata and the trailing 115 button. Unmeasured rows use a conservative
        // estimate until LazyColumn lays them out. Never re-open a dismissed sheet.
        val rowHeights = remember(maxWidth, density.density, density.fontScale, magnets) {
            mutableStateMapOf<String, Float>()
        }
        var headerHeight by remember(maxWidth, density.density, density.fontScale) {
            mutableFloatStateOf(ResourceSheetHeightPolicy.ESTIMATED_HEADER_DP)
        }
        val height = ResourceSheetHeightPolicy.calculate(
            available = maxHeight.value,
            automaticLtx = ltxOnlyOnOpen && ltxRows.isNotEmpty(),
            header = headerHeight,
            rows = ltxRows.map { rowHeights[it.uri] ?: ResourceSheetHeightPolicy.ESTIMATED_ROW_DP }
        )
        val peek = height.peek.dp
        val expanded = height.expanded.dp
        val reserved = if (!visible || sheet.currentValue == SheetValue.Hidden) 0.dp
            else if (sheet.currentValue == SheetValue.Expanded) expanded else peek
        val rows = if (showAll || !ltxOnlyOnOpen) sorted else ltxRows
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
                    Column(Modifier.fillMaxWidth().onSizeChanged { size ->
                        val measured = with(density) { size.height.toDp().value }
                        if (measured > 0f && headerHeight != measured) headerHeight = measured
                    }) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            BottomSheetDefaults.DragHandle()
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (ltxOnlyOnOpen && !showAll) "LTX · ${ltxRows.size} / ${magnets.size}"
                                else "磁力资源 · ${magnets.size}",
                                modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (ltxOnlyOnOpen && !showAll && ltxRows.size < magnets.size) {
                                TextButton(onClick = { scope.launch { sheet.expand() } }) { Text("全部") }
                            }
                        }
                        if (magnets.isEmpty()) {
                            Text("当前影片暂无可读取的磁力链接。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)) {
                        items(rows, key = { it.uri }) { magnet ->
                            Box(Modifier.fillMaxWidth().onSizeChanged { size ->
                                val measured = with(density) { size.height.toDp().value }
                                if (measured > 0f && rowHeights[magnet.uri] != measured) rowHeights[magnet.uri] = measured
                            }) {
                                MagnetResourceRow(magnet, resources.flags(magnet),
                                    onClick = { onMagnet(magnet) }, onLongClick = { onMagnetLongPress(magnet) })
                            }
                        }
                    }
                }
            }
        ) {
            body(Modifier.fillMaxSize().padding(bottom = reserved))
        }
    }
}
