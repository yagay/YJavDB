package com.yagay.yjavdb

import java.util.Locale
import java.net.URLDecoder

/** Data-only helpers; no requests to JavDB or other external services. */
object MagnetTools {
    private val sizePattern = Regex("(\\d+(?:\\.\\d+)?)\\s*(TiB|GiB|MiB|KiB|TB|GB|MB|KB)", RegexOption.IGNORE_CASE)
    private val hashPattern = Regex("(?i)(?:^|[?&])xt=urn:btih:([a-z0-9]{32}|[a-f0-9]{40})(?:&|$)")
    private val subtitlePattern = Regex("(?i)中字|中文字幕|字幕|subtit|chinese|\\bchs\\b|\\bcht\\b|\\bsub\\b")

    fun hash(uri: String): String? {
        if (!uri.startsWith("magnet:?", ignoreCase = true)) return null
        return hashPattern.find(uri)?.groupValues?.get(1)?.let(Btih::normalize)
    }

    fun sizeBytes(raw: String): Long? {
        val found = sizePattern.find(raw) ?: return null
        val amount = found.groupValues[1].toDoubleOrNull() ?: return null
        val unit = found.groupValues[2].uppercase(Locale.ROOT)
        val base = if (unit.endsWith("IB")) 1024.0 else 1000.0
        val power = when (unit) {
            "TIB", "TB" -> 4
            "GIB", "GB" -> 3
            "MIB", "MB" -> 2
            else -> 1
        }
        val value = amount * Math.pow(base, power.toDouble())
        return if (value.isFinite() && value >= 0 && value <= Long.MAX_VALUE.toDouble()) value.toLong() else null
    }

    private val genericNames = setOf("磁力链接","磁力連結","磁力","复制","複製","复制链接","複製連結","下载","下載","打开","開啟",
        "magnet","magnet link","copy","copy link","copy magnet","download","open","link","ltx")
    private fun validName(raw: String): String? {
        val value = raw.replace(Regex("[\\p{Cntrl}]")," ").trim().take(300)
        if (value.isBlank() || value.lowercase(Locale.ROOT) in genericNames ||
            value.startsWith("magnet:",true) || value.startsWith("urn:",true) ||
            Regex("(?i)LTX[0-9]*").matches(value) || sizePattern.matches(value)) return null
        return value
    }
    /** Display metadata only; never changes the original URI or resource evidence. */
    private fun embeddedName(uri: String): String? =
        uri.substringAfter('?',"").substringBefore('#').split('&').firstNotNullOfOrNull { field ->
            if (!field.substringBefore('=').equals("dn",true)) null else
                runCatching { URLDecoder.decode(field.substringAfter('=',""),"UTF-8") }
                    .getOrNull()?.let(::validName)
        }
    fun displayNameOrNull(item: Magnet): String? =
        embeddedName(item.uri) ?: validName(item.name) ?: validName(item.label)
    /** Source row date only; never substitute a movie release or local save date. */
    fun sourceDate(raw: String): String {
        val match = Regex("""^(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})(?:日)?(?:$|[T\s])""").find(raw.trim()) ?: return ""
        return runCatching { java.time.LocalDate.of(match.groupValues[1].toInt(),match.groupValues[2].toInt(),match.groupValues[3].toInt()).toString() }.getOrDefault("")
    }
    fun displayName(item: Magnet): String = displayNameOrNull(item) ?: "磁力链接"
    fun subtitles(m: Magnet) = subtitlePattern.containsMatchIn(m.label) || subtitlePattern.containsMatchIn(displayName(m))

    /** Prefer the variant carrying more metadata for a repeated infohash. */
    fun deduplicate(input: List<Magnet>): List<Magnet> = input
        .filter { hash(it.uri) != null }
        .groupBy { hash(it.uri)!! }
        .values.map { entries ->
            val preferred = entries.maxWithOrNull(compareBy<Magnet> { LtxMetadata.qualified(it) }
                .thenBy { it.label.length + if (it.size.isNotBlank()) 100 else 0 })!!
            // Keep evidence selection independent of the visible name.
            val bestName = entries.mapNotNull(::displayNameOrNull).maxByOrNull { it.length }.orEmpty()
            preferred.copy(name = bestName,
                size = preferred.size.ifBlank { entries.firstOrNull { it.size.isNotBlank() }?.size.orEmpty() },
                date = sourceDate(preferred.date).ifBlank { entries.firstNotNullOfOrNull { sourceDate(it.date).takeIf(String::isNotBlank) }.orEmpty() })
        }

    fun filter(items: List<Magnet>, text: String, subtitlesOnly: Boolean, minMb: Int, maxMb: Int, unknownSize: Boolean): List<Magnet> = items.filter { item ->
        val bytes = sizeBytes(item.size)
        (text.isBlank() || displayName(item).contains(text, ignoreCase = true) || item.label.contains(text, ignoreCase = true) || item.size.contains(text, ignoreCase = true)) &&
            (!subtitlesOnly || subtitles(item)) &&
            (bytes == null && unknownSize || bytes != null && bytes >= minMb.toLong() * 1_000_000L && (maxMb == 0 || bytes <= maxMb.toLong() * 1_000_000L))
    }.sortedWith(compareByDescending<Magnet> { sizeBytes(it.size) ?: -1L }.thenBy { displayName(it) })
}
