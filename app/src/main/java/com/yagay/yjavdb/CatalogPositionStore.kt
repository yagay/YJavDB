package com.yagay.yjavdb

import android.content.Context
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import java.security.MessageDigest

internal fun positionDigest(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

internal data class GridPosition(val index: Int, val offset: Int, val anchor: String = "", val at: Long = 0) {
    fun resolve(keys: List<String>): GridPosition {
        if (keys.isEmpty()) return this
        val match = if (anchor.isBlank()) -1 else keys.indexOfFirst { positionDigest(it) == anchor }
        val resolved = if (match >= 0) match else index.coerceIn(0, keys.lastIndex)
        // If the original item no longer exists, avoid restoring its partial offset on another item.
        return copy(index = resolved, offset = if (anchor.isBlank() || match >= 0) offset else 0)
    }
    fun encode() = "$index:$offset:$at:$anchor"
    companion object {
        fun decode(raw: String): GridPosition {
            val p = raw.split(':', limit = 4)
            return GridPosition(p.getOrNull(0)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                p.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                p.getOrNull(3)?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }.orEmpty(),
                p.getOrNull(2)?.toLongOrNull() ?: 0)
        }
    }
}

/** Keep item identity rather than only an index. The preferences contain hashes, not page URLs. */
internal class CatalogPositionStore(context: Context, private val diagnostics: CatalogDiagnostics? = null) {
    private val prefs = context.applicationContext.getSharedPreferences("catalog_positions_v1", Context.MODE_PRIVATE)
    private var capture: (() -> Unit)? = null
    fun attach(flush: () -> Unit): () -> Unit {
        capture = flush
        return { if (capture === flush) capture = null }
    }
    fun flush() { capture?.invoke() }
    fun resetForFilter(route: String) {
        val editor = prefs.edit()
        for (columns in 1..3) editor.remove(positionDigest("$route#list:$columns"))
        editor.remove(positionDigest("$route#directory")).apply()
        diagnostics?.event("position_filter_reset")
    }
    fun restore(route: String, keys: List<String>): LazyGridState {
        val position = GridPosition.decode(prefs.getString(positionDigest(route), "").orEmpty()).resolve(keys)
        diagnostics?.event("position_restore", "index" to position.index, "offset" to position.offset)
        return LazyGridState(position.index, position.offset)
    }
    fun save(route: String, position: GridPosition, immediate: Boolean = false) {
        val id = positionDigest(route)
        val editor = prefs.edit()
        if (!prefs.contains(id)) {
            val old = prefs.all.entries.sortedBy { GridPosition.decode(it.value as? String ?: "").at }
            if (old.size >= 100) old.take(old.size-99).forEach { editor.remove(it.key) }
        }
        editor.putString(id, position.copy(at = System.currentTimeMillis()).encode())
        if (immediate) editor.commit() else editor.apply()
    }
}
@Composable
internal fun RememberGridPosition(route: String, state: LazyGridState, positions: CatalogPositionStore, keys: List<String>) {
    val latestKeys by rememberUpdatedState(keys)
    fun current(): GridPosition? {
        if (state.layoutInfo.totalItemsCount == 0) return null
        val index = state.firstVisibleItemIndex
        val item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        val key = item?.key as? String
        if (key != null && latestKeys.getOrNull(index) == key)
            return GridPosition(index, state.firstVisibleItemScrollOffset, positionDigest(key))
        // The pagination footer is not a movie; preserve the last real item instead.
        if (latestKeys.isNotEmpty() && index >= latestKeys.size)
            return GridPosition(latestKeys.lastIndex,0,positionDigest(latestKeys.last()))
        return null
    }
    LaunchedEffect(route, state) {
        snapshotFlow { current() }.distinctUntilChanged().collectLatest { value ->
            if (value != null) { delay(300); positions.save(route, value) }
        }
    }
    DisposableEffect(route, state) {
        val detach = positions.attach { current()?.let { positions.save(route, it, immediate = true) } }
        onDispose {
            current()?.let { positions.save(route, it) }
            detach()
        }
    }
}
