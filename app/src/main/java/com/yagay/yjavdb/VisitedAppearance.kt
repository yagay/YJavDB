package com.yagay.yjavdb

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

internal data class VisitedAppearance(val works: Set<String> = emptySet(),
    val enabled: Boolean = true, val coverOpacity: Int = 65) {
    fun visited(url: String): Boolean = enabled && workKey(url)?.let { it in works } == true
    fun imageAlpha(url: String): Float = if (visited(url)) coverOpacity.coerceIn(30,100)/100f else 1f
}
internal val LocalVisitedAppearance = staticCompositionLocalOf { VisitedAppearance() }

@Composable
internal fun visitedTextColor(url: String, fallback: Color = MaterialTheme.colorScheme.onSurface): Color =
    if (!LocalVisitedAppearance.current.visited(url)) fallback
    else if (isSystemInDarkTheme()) Color(0xFFB39DDB) else Color(0xFF551A8B)
