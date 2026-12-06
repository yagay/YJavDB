package com.yagay.yjavdb

import androidx.compose.foundation.clickable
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
@Composable
internal fun MagnetResourceRow(magnet: Magnet, flags: ResourceFlags, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(MagnetTools.displayName(magnet), maxLines = 3, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (magnet.size.isNotBlank()) ({ Text(magnet.size, maxLines = 1) }) else null,
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ResourceBadges(flags)
                Icon(Icons.Default.ChevronRight, contentDescription = "打开操作")
            }
        },
        modifier = Modifier.clickable(onClick = onClick)
    )
}
