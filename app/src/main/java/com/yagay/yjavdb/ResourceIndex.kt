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
    val host = uri.host.orEmpty()
    if (uri.scheme != "https" || uri.userInfo != null || (host != "javdb.com" && !host.endsWith(".javdb.com"))) null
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
/** Only observed evidence, no title matching or background page requests. */
internal class WorkMagnetIndex(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("work_magnet_index_v1", Context.MODE_PRIVATE)
    fun load(): Map<String, WorkEvidence> {
        val all = prefs.all
        return all.keys.filter { it.startsWith("/v/") }.associateWith { key ->
            fun read(name: String) = (all[name] as? Set<*>)?.mapNotNull { (it as? String)?.let(Btih::normalize) }?.toSet().orEmpty()
            val hashes = read(key)
            WorkEvidence(hashes, read("ltx:$key").intersect(hashes))
        }
    }
    fun record(previous: Map<String, WorkEvidence>, url: String, items: List<Magnet>): Map<String, WorkEvidence> {
        val key = workKey(url) ?: return previous
        val evidence = WorkEvidence.from(items)
        if (evidence.hashes.isEmpty()) return previous
        val merged = (previous[key] ?: WorkEvidence()).merge(evidence)
        if (merged == previous[key]) return previous
        prefs.edit().putStringSet(key, merged.hashes).putStringSet("ltx:$key", merged.ltx).apply()
        return previous + (key to merged)
    }
}
internal data class ResourceFlags(val ltx: Boolean = false, val owned: Boolean = false)
internal data class ResourceState(val works: Map<String, WorkEvidence> = emptyMap(), val mirror: Y115Snapshot = Y115Snapshot()) {
    fun flags(url: String): ResourceFlags {
        val evidence = works[workKey(url)] ?: return ResourceFlags()
        return ResourceFlags(evidence.ltx.isNotEmpty(), evidence.hashes.any { mirror.owns(it) })
    }
}
internal val LocalResourceState = staticCompositionLocalOf { ResourceState() }
