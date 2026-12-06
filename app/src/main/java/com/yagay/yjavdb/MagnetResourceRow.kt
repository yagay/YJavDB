package com.yagay.yjavdb

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Shared row for the native detail section and full resource sheet. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MagnetResourceRow(magnet: Magnet, flags: ResourceFlags, onClick: () -> Unit, onLongClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(MagnetTools.displayName(magnet), maxLines = 3, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (magnet.size.isNotBlank()) ({ Text(magnet.size, maxLines = 1) }) else null,
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ResourceBadges(flags)
                Icon(Icons.Default.ChevronRight, contentDescription = "打开磁力")
            }
        },
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick,
            onClickLabel = "打开磁力", onLongClickLabel = "磁力操作")
    )
}
