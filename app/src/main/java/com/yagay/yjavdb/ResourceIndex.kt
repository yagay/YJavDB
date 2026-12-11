package com.yagay.yjavdb

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import java.net.URI
import java.net.URLDecoder
import java.text.Normalizer

internal object LtxMetadata {
    private val token = Regex("(?<![A-Z0-9])LTX(?:[0-9]+)?(?![A-Z0-9])", RegexOption.IGNORE_CASE)
    private fun matches(value: String) = token.containsMatchIn(Normalizer.normalize(value, Normalizer.Form.NFKC))
    fun qualified(item: Magnet): Boolean {
        if (MagnetTools.hash(item.uri) == null) return false
        return matches(item.name) || matches(item.label) || item.uri.substringAfter('?').substringBefore('#').split('&').any { part ->
            part.substringBefore('=').equals("dn", ignoreCase = true) &&
                matches(runCatching { URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") }.getOrDefault(""))
        }
    }
}
internal fun workKey(url: String): String? = runCatching {
    val uri = URI(url)
    if (!valid(url)) null
    else uri.path.trimEnd('/').takeIf { it.matches(Regex("/(?:v|video|videos)/[^/]+")) }
        ?.substringAfterLast('/')?.let { "/v/$it" }
}.getOrNull()
internal data class WorkEvidence(val hashes: Set<String> = emptySet(), val ltx: Set<String> = emptySet()) {
    fun merge(other: WorkEvidence) = WorkEvidence(hashes + other.hashes, ltx + other.ltx)
    companion object {
        fun from(items: List<Magnet>) = WorkEvidence(
            items.mapNotNull { MagnetTools.hash(it.uri) }.toSet(),
            items.filter(LtxMetadata::qualified).mapNotNull { MagnetTools.hash(it.uri) }.toSet())
    }
}
/** One-time migration preserves observations from existing installs. */
internal fun migrateWorkEvidence(context: Context, store: Store) {
    val prefs = context.getSharedPreferences("work_magnet_index_v1", Context.MODE_PRIVATE)
    if (prefs.getBoolean("sqlite_migrated_v2", false)) return
    val all = prefs.all
    for (key in all.keys.filter { it.startsWith("/v/") }) {
        fun read(name: String) = (all[name] as? Set<*>)?.mapNotNull { (it as? String)?.let(Btih::normalize) }?.toSet().orEmpty()
        val hashes = read(key)
        store.writeEvidence(key, WorkEvidence(hashes, read("ltx:$key").intersect(hashes)))
    }
    prefs.edit().putBoolean("sqlite_migrated_v2", true).commit()
}
internal data class ResourceFlags(val ltx: Boolean = false, val owned: Boolean = false)
internal enum class OwnedLocationState { RECENT, HISTORY, UNKNOWN }
internal data class ResourceState(val works: Map<String, WorkEvidence> = emptyMap(),
    val mirror: Y115Snapshot = Y115Snapshot(),
    val ownedEvidence: Map<String, Set<String>> = emptyMap(),
    val ownershipEnabled: Boolean = true) {
    private val knownLtx by lazy { works.values.flatMap { it.ltx }.toSet() }
    fun owns(hash: String): Boolean = ownershipEnabled &&
        (ownedEvidence[hash].orEmpty().any { it in mirror.allowedLocations } || mirror.owns(hash))
    fun locationState(hash:String?):OwnedLocationState {
        if(hash==null||!owns(hash))return OwnedLocationState.UNKNOWN
        if(mirror.hasFreshLocation(hash))return OwnedLocationState.RECENT
        if(mirror.live && System.currentTimeMillis()-mirror.syncedAt in 0..Y115Mirror.MAX_AGE)
            return OwnedLocationState.HISTORY
        return OwnedLocationState.UNKNOWN
    }
    fun workLocationState(url:String):OwnedLocationState {
        val hashes=works[workKey(url)]?.hashes.orEmpty().filter(::owns)
        return when{
            hashes.any{locationState(it)==OwnedLocationState.RECENT}->OwnedLocationState.RECENT
            hashes.any{locationState(it)==OwnedLocationState.HISTORY}->OwnedLocationState.HISTORY
            else->OwnedLocationState.UNKNOWN
        }
    }
    fun flags(url: String): ResourceFlags {
        val evidence = works[workKey(url)] ?: return ResourceFlags()
        return ResourceFlags(evidence.hashes.any { it in knownLtx }, evidence.hashes.any(::owns))
    }
    fun flags(item: Magnet): ResourceFlags {
        val hash = MagnetTools.hash(item.uri)
        return ResourceFlags(LtxMetadata.qualified(item) || (hash != null && hash in knownLtx),
            hash?.let(::owns) == true)
    }
    /** Count exact-link matches only, including rows currently collapsed. */
    fun ownedCount(items: List<Magnet>): Int = items.mapNotNull { MagnetTools.hash(it.uri) }.distinct().count(::owns)
    /** Show every known LTX, or only the first original row if no LTX.
     * Expansion only appends the remaining rows. */
    fun detailMagnets(items: List<Magnet>): DetailMagnetRows {
        val (ltx, rest) = items.partition { flags(it).ltx }
        return if (ltx.isNotEmpty()) DetailMagnetRows(ltx,rest)
            else DetailMagnetRows(items.take(1),items.drop(1))
    }
    fun prioritize(items: List<Magnet>, enabled: Boolean): List<Magnet> {
        if (!enabled) return items
        val (marked, rest) = items.partition { flags(it).ltx }
        return marked + rest
    }
}
internal data class DetailMagnetRows(val primary: List<Magnet>, val additional: List<Magnet>) {
    val count: Int get() = primary.size + additional.size
    fun visible(expanded: Boolean): List<Magnet> = if (expanded) primary + additional else primary
}
internal val LocalResourceState = staticCompositionLocalOf { ResourceState() }
