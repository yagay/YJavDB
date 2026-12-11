package com.yagay.yjavdb

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Shared row for the native detail section and full resource sheet. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MagnetResourceRow(magnet: Magnet, flags: ResourceFlags, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diagnostics = LocalCatalogDiagnostics.current
    val hash = MagnetTools.hash(magnet.uri)
    val locationState = LocalResourceState.current.locationState(hash)
    var locating by remember(hash) { mutableStateOf(false) }
    ListItem(
        colors = if (flags.ltx) ListItemDefaults.colors(
            containerColor = colors.primaryContainer,
            headlineColor = colors.onPrimaryContainer,
            supportingColor = colors.onPrimaryContainer,
            trailingIconColor = colors.onPrimaryContainer
        ) else ListItemDefaults.colors(),
        headlineContent = {
            Text(MagnetTools.displayName(magnet), maxLines = 3, overflow = TextOverflow.Ellipsis,
                fontWeight = if (flags.ltx) FontWeight.SemiBold else FontWeight.Normal)
        },
        // Keep the exact-link badges beside its metadata, even when the title wraps
        // or the source does not provide a size. Never use the parent work's flags.
        supportingContent = if (magnet.size.isNotBlank() || magnet.date.isNotBlank() || flags.ltx || flags.owned) ({
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ResourceBadges(flags, onOpenOwned = if (flags.owned && hash != null) ({
                    if (!locating) {
                        locating = true
                        scope.launch {
                            try { Y115FolderLink.open(context, hash, diagnostics) }
                            finally { locating = false }
                        }
                    }
                }) else null, locationState = locationState)
                if (flags.owned) Text(when(locationState) {
                    OwnedLocationState.RECENT -> "近期核实"
                    OwnedLocationState.HISTORY -> "历史记录 · 待定位"
                    OwnedLocationState.UNKNOWN -> "位置待核实"
                },style = MaterialTheme.typography.bodySmall)
                if (magnet.size.isNotBlank()) Text(magnet.size, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall)
                if (magnet.date.isNotBlank()) Text(magnet.date, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }) else null,
        trailingContent = {
            Icon(Icons.Default.ChevronRight, contentDescription = "打开磁力")
        },
        modifier = Modifier.clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick,
            onClickLabel = "打开磁力", onLongClickLabel = "磁力操作")
    )
}
