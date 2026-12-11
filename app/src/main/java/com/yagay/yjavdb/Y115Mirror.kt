package com.yagay.yjavdb

import android.content.Context
import android.net.Uri

internal data class Y115Snapshot(val version: String = "", val entries: Map<String, Map<String, Long>> = emptyMap(),
    val syncedAt: Long = 0L, val live: Boolean = false, val message: String = "尚未同步", val allowedLocations: Set<String> = setOf("saved","played","temp","downloaded"),
    val historyEntries: Map<String, Map<String, Long>> = emptyMap()) {
    internal enum class Match { OWNED, NOT_LIVE, SNAPSHOT_EXPIRED, MISSING, OUT_OF_SCOPE, OBSERVATION_EXPIRED }
    fun match(hash: String, now: Long = System.currentTimeMillis()): Match {
        if (!live) return Match.NOT_LIVE
        if (now - syncedAt !in 0..Y115Mirror.MAX_AGE) return Match.SNAPSHOT_EXPIRED
        val historical = historyEntries[hash].orEmpty()
        if (historical.any { (location, at) -> location in allowedLocations && at in 1..now }) return Match.OWNED
        val values = entries[hash] ?: return if(historical.isEmpty()) Match.MISSING else Match.OUT_OF_SCOPE
        val scoped = values.filterKeys { it in allowedLocations }
        if (scoped.isEmpty()) return Match.OUT_OF_SCOPE
        return if (scoped.values.any { now-it in 0..Y115Mirror.MAX_AGE }) Match.OWNED else Match.OBSERVATION_EXPIRED
    }
    fun owns(hash: String, now: Long = System.currentTimeMillis()): Boolean = match(hash,now) == Match.OWNED
    fun hasFreshLocation(hash:String,now:Long=System.currentTimeMillis()):Boolean =
        live && now-syncedAt in 0..Y115Mirror.MAX_AGE &&
            entries[hash].orEmpty().any{(location,at)->location in allowedLocations && at>0 && now-at in 0..Y115Mirror.MAX_AGE}
    /** Only verified observations become durable; missing/offline snapshots never remove evidence. */
    fun confirmedLocations(hash: String, now: Long = System.currentTimeMillis()): Set<String> {
        if (!live || now - syncedAt !in 0..Y115Mirror.MAX_AGE) return emptySet()
        val verified = entries[hash].orEmpty().filter { (location, at) ->
            location in setOf("saved","played","temp") && now-at in 0..Y115Mirror.MAX_AGE
        }.keys
        val history = historyEntries[hash].orEmpty().filter { (location, at) ->
            location in setOf("saved","played","temp","downloaded") && at in 1..now
        }.keys
        return verified + history
    }
}
internal class Y115Mirror(context: Context, private val diagnostics: CatalogDiagnostics? = null) {
    private val app = context.applicationContext
    fun sync(previous: Y115Snapshot): Y115Snapshot = try {
        val uri = URI.buildUpon().apply {
            appendQueryParameter("history", "1")
            if (previous.version.isNotBlank()) appendQueryParameter("version", previous.version)
        }.build()
        app.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            check(cursor.moveToFirst() && cursor.getString(0).isEmpty())
            val version = cursor.getString(3)
            val now = System.currentTimeMillis()
            val status = cursor.getString(1)
            diagnostics?.event("mirror_provider_status", "status" to when(status) { "ready" -> 1; "unchanged" -> 2; "disabled" -> 3; "unavailable" -> 4; else -> 0 })
            when (status) {
                "disabled" -> Y115Snapshot(message = "请在 Y115 设置中启用磁力索引联动")
                "unavailable" -> Y115Snapshot(message = "Y115 未登录或正在初始化")
                "unchanged" -> {
                    check(previous.version == version)
                    previous.copy(syncedAt = now, live = true, message = "已同步")
                }
                "ready" -> {
                    check(version.matches(Regex("[0-9a-f]{64}")))
                    val rows = HashMap<String, MutableMap<String, Long>>()
                    val history = HashMap<String, MutableMap<String, Long>>()
                    while (cursor.moveToNext()) {
                        val hash = Btih.normalize(cursor.getString(0)) ?: error("Invalid hash")
                        check(cursor.getString(3) == version)
                        val raw = cursor.getString(1)
                        val historical = raw.startsWith("history_")
                        val location = if (historical) raw.removePrefix("history_") else raw
                        check(location in setOf("saved","played","temp") || (historical && location == "downloaded"))
                        val at = cursor.getLong(2)
                        if(at <= 0L || at > now) continue
                        val locations = (if(historical) history else rows).getOrPut(hash) { linkedMapOf() }
                        locations[location] = maxOf(locations[location] ?: 0L, at)
                        check(rows.size <= 200000 && history.size <= 200000)
                    }
                    Y115Snapshot(version, rows.mapValues { it.value.toMap() }, now, true, "已同步", previous.allowedLocations,
                        history.mapValues { it.value.toMap() })
                }
                else -> Y115Snapshot(message = "索引状态无效")
            }
        } ?: Y115Snapshot(message = "无法读取 Y115 索引")
    } catch (e: Exception) {
        diagnostics?.event("mirror_provider_error", "permission" to (e is SecurityException).asLog())
        Y115Snapshot(message = "Y115 未安装、未授权或暂时不可用")
    }
    companion object {
        const val PACKAGE = "com.yagay.y115"
        val URI: Uri = Uri.parse("content://com.yagay.y115.magnetindex/snapshot")
        const val MAX_AGE = 24L * 60 * 60 * 1000
    }
}
