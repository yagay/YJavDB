package com.yagay.yjavdb

/** A user-initiated, bounded traversal of the site's own next links. */
internal data class AutoSkipSession(
    val count: Int = 0,
    val seen: Set<String> = emptySet(),
    val expected: String? = null,
    val stopped: Boolean = false,
    val message: String? = null
) {
    fun stop(reason: String) = copy(stopped = true, expected = null, message = reason)
    fun advance(current: String, candidates: List<String>, limit: Int): AutoSkipSession {
        if (stopped) return this
        if (expected != null && expected != current) return stop("页面地址发生跳转，已停止自动翻页")
        val visited = seen + current
        val next = candidates.firstOrNull { it.isNotBlank() && it !in visited &&
            valid(it) && DefaultFilter.sameDestination(current,it) }
            ?: return stop("没有更多符合条件的页面")
        if (count >= limit.coerceIn(1,20)) return stop("已达到单次自动翻页上限（$count 页）")
        return copy(count = count+1, seen = visited, expected = next, message = null)
    }
}
