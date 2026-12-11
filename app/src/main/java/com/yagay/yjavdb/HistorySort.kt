package com.yagay.yjavdb

import java.security.MessageDigest
import java.util.Locale

internal enum class HistorySort(val label: String, val isRandom: Boolean = false) {
    RECENT("最近浏览"), OLDEST("最早浏览"), CODE_ASC("番号升序"), CODE_DESC("番号降序"),
    LTX_FIRST("LTX优先"), OWNED_FIRST("115已有优先"), UNOWNED_FIRST("115未标记优先"),
    RANDOM("随机排序", true), LTX_RANDOM("LTX优先随机", true);
    companion object {
        fun restore(value: String?): HistorySort = entries.firstOrNull { it.name == value } ?: RECENT
    }
}

/** Stable per-URL random key, independent of input order, timestamps and filter changes. */
private fun randomHistoryKey(seed: Long, url: String): Long {
    val hash = MessageDigest.getInstance("SHA-256").digest("$seed:$url".toByteArray(Charsets.UTF_8))
    return java.nio.ByteBuffer.wrap(hash).long
}

/** Ordering only: returns a permutation of the supplied filtered records. */
internal fun sortHistory(pages: List<Page>, flags: Map<String, ResourceFlags>,
    sort: HistorySort, seed: Long): List<Page> {
    val recent = compareByDescending<Page> { it.visitedAt }.thenByDescending { it.url }
    val randomKeys = if (sort.isRandom) pages.associate { it.url to randomHistoryKey(seed,it.url) } else emptyMap()
    val randomOrder = compareBy<Page> { randomKeys[it.url] ?: 0L }.thenBy { it.url }
    fun code(page: Page) = page.code.trim().uppercase(Locale.ROOT)
    val comparator = when (sort) {
        HistorySort.RECENT -> recent
        HistorySort.OLDEST -> compareBy<Page> { it.visitedAt }.thenBy { it.url }
        HistorySort.CODE_ASC -> compareBy<Page> { it.code.isBlank() }.thenBy { code(it) }.then(recent)
        HistorySort.CODE_DESC -> compareBy<Page> { it.code.isBlank() }.thenByDescending { code(it) }.then(recent)
        HistorySort.LTX_FIRST -> compareByDescending<Page> { flags[it.url]?.ltx == true }.then(recent)
        HistorySort.OWNED_FIRST -> compareByDescending<Page> { flags[it.url]?.owned == true }.then(recent)
        HistorySort.UNOWNED_FIRST -> compareBy<Page> { flags[it.url]?.owned == true }.then(recent)
        HistorySort.RANDOM -> randomOrder
        HistorySort.LTX_RANDOM -> compareByDescending<Page> { flags[it.url]?.ltx == true }.then(randomOrder)
    }
    return pages.sortedWith(comparator)
}
