package com.yagay.yjavdb

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Shared row for detail and resource sheet. The locator and magnet action are
 * sibling touch targets; neither is nested inside the other's click handler. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MagnetResourceRow(magnet: Magnet, flags: ResourceFlags, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diagnostics = LocalCatalogDiagnostics.current
    val hash = MagnetTools.hash(magnet.uri)
    val locationState = LocalResourceState.current.locationState(hash)
    val canLocate = flags.owned && hash != null
    var locating by remember(hash) { mutableStateOf(false) }
    val locationLabel = when(locationState) {
        OwnedLocationState.RECENT -> "近期核实"
        OwnedLocationState.HISTORY -> "历史记录 · 待定位"
        OwnedLocationState.UNKNOWN -> "位置待核实"
    }
    val titleColor = if (flags.ltx) colors.onPrimaryContainer else colors.onSurface
    val metadataColor = if (flags.ltx) colors.onPrimaryContainer else colors.onSurfaceVariant
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (flags.ltx) colors.primaryContainer else colors.surface,
        contentColor = titleColor
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f)
                    .heightIn(min = 64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick,
                        onClickLabel = "打开磁力", onLongClickLabel = "磁力操作")
                    .padding(start = 16.dp, top = 10.dp, end = if (canLocate) 8.dp else 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(MagnetTools.displayName(magnet), maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge, color = titleColor,
                        fontWeight = if (flags.ltx) FontWeight.SemiBold else FontWeight.Normal)
                    if (magnet.size.isNotBlank() || magnet.date.isNotBlank() || flags.ltx || flags.owned) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            // Only LTX stays in the metadata for locatable rows.
                            ResourceBadges(flags.copy(owned = flags.owned && !canLocate),
                                locationState = locationState)
                            if (flags.owned) Text(locationLabel, style = MaterialTheme.typography.bodySmall,
                                color = metadataColor)
                            if (magnet.size.isNotBlank()) Text(magnet.size, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                color = metadataColor)
                            if (magnet.date.isNotBlank()) Text(magnet.date,
                                style = MaterialTheme.typography.bodySmall, color = metadataColor, maxLines = 1)
                        }
                    }
                }
                if (!canLocate) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = metadataColor)
                }
            }
            if (canLocate && hash != null) {
                Surface(
                    onClick = {
                        if (!locating) {
                            locating = true
                            scope.launch {
                                try { Y115FolderLink.open(context, hash, diagnostics) }
                                finally { locating = false }
                            }
                        }
                    },
                    enabled = !locating,
                    modifier = Modifier.padding(end = 12.dp, top = 4.dp, bottom = 4.dp)
                        .sizeIn(minWidth = 56.dp, minHeight = 56.dp)
                        .semantics { contentDescription = "115，打开对应文件夹，" + locationLabel },
                    color = ownedLocationColor(locationState),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (locating) CircularProgressIndicator(Modifier.size(22.dp),
                            color = Color.White, strokeWidth = 2.dp)
                        else Icon(if (locationState == OwnedLocationState.RECENT) Icons.Default.FolderOpen
                            else Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(3.dp))
                        Text("115", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
