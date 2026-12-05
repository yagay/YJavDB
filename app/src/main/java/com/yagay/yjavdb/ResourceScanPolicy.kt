package com.yagay.yjavdb

internal enum class ResourceScanMode(val label: String) {
    VISIBLE("自动检测可见条目"), MANUAL("手动检测可见条目"), CACHE("仅使用已有缓存")
}
internal data class ResourceScanSettings(val mode: ResourceScanMode = ResourceScanMode.VISIBLE,
    val ttlHours: Int = 24, val negativeTtlHours: Int = 24,
    val detailOnly: Boolean = false) {
    val listEnabled: Boolean get() = !detailOnly && mode != ResourceScanMode.CACHE
    companion object {
        const val PERMANENT = -1
        val hours = listOf(6, 12, 24, 72, 168)
        val positiveHours = hours + PERMANENT
        fun ttlLabel(value: Int): String = when {
            value == PERMANENT -> "永久"
            value < 24 -> "${value}h"
            else -> "${value/24}d"
        }
    }
}
internal object ResourceScanPolicy {
    const val MAX_BATCH = 12
    const val REQUEST_INTERVAL_MS = 3000L
    const val UNKNOWN_RETRY_MS = 10 * 60 * 1000L
    const val RATE_PAUSE_MS = 30 * 60 * 1000L
    fun fresh(at: Long, now: Long, ttlHours: Int): Boolean =
        at > 0 && now >= at && (ttlHours == ResourceScanSettings.PERMANENT ||
            now - at < ttlHours.coerceIn(1,168) * 3_600_000L)
    // Durable confirmed evidence survives observation pruning and timestamp resets.
    // Negative or incomplete evidence never qualifies for permanent freshness.
    fun observationFresh(confirmed: Boolean, observation: ResourceObservation?, now: Long,
        positiveHours: Int, negativeHours: Int): Boolean =
        (confirmed && positiveHours == ResourceScanSettings.PERMANENT) ||
            observation?.fresh(now,positiveHours,negativeHours) == true
    fun candidates(urls: List<String>): List<String> = urls.mapNotNull { url ->
        workKey(url)?.let { it to url }
    }.distinctBy { it.first }.map { it.second }.take(MAX_BATCH)
}
