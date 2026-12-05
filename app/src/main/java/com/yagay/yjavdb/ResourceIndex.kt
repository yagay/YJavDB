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
        return matches(item.label) || item.uri.substringAfter('?').substringBefore('#').split('&').any { part ->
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
internal data class ResourceState(val works: Map<String, WorkEvidence> = emptyMap(), val mirror: Y115Snapshot = Y115Snapshot()) {
    fun flags(url: String): ResourceFlags {
        val evidence = works[workKey(url)] ?: return ResourceFlags()
        return ResourceFlags(evidence.ltx.isNotEmpty(), evidence.hashes.any { mirror.owns(it) })
    }
}
internal val LocalResourceState = staticCompositionLocalOf { ResourceState() }
