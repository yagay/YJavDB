package com.yagay.yjavdb

import android.content.Context
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import java.security.MessageDigest

/** Persist bounded route positions without storing query text or URLs in preferences. */
internal class CatalogPositionStore(context: Context) {
    private val prefs = context.getSharedPreferences("catalog_positions_v1", Context.MODE_PRIVATE)
    private fun key(route: String) = MessageDigest.getInstance("SHA-256").digest(route.toByteArray())
        .joinToString("") { "%02x".format(it) }
    fun restore(route: String): LazyGridState {
        val values = prefs.getString(key(route), "").orEmpty().split(':')
        return LazyGridState(values.getOrNull(0)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            values.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0)
    }
    fun save(route: String, index: Int, offset: Int) {
        val id = key(route)
        val editor = prefs.edit()
        if (!prefs.contains(id)) {
            val old = prefs.all.entries.sortedBy { (it.value as? String)?.substringAfterLast(':')?.toLongOrNull() ?: 0L }
            if (old.size >= 100) old.take(old.size-99).forEach { editor.remove(it.key) }
        }
        editor.putString(id, "$index:$offset:${System.currentTimeMillis()}").apply()
    }
}
@Composable
internal fun RememberGridPosition(route: String, state: LazyGridState, positions: CatalogPositionStore) {
    LaunchedEffect(route, state) {
        snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
            .distinctUntilChanged().collectLatest { (index, offset) ->
                delay(300)
                positions.save(route, index, offset)
            }
    }
    DisposableEffect(route, state) {
        onDispose { positions.save(route, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }
    }
}
