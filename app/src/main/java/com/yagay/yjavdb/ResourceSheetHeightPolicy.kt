package com.yagay.yjavdb

/** Heights in dp; keep a distinct expanded anchor and a usable detail area. */
internal object ResourceSheetHeightPolicy {
    const val ESTIMATED_HEADER_DP = 80f
    const val ESTIMATED_ROW_DP = 108f
    private const val ROW_GAP_DP = 2f
    // Column gap (4dp), lazy list bottom padding (8dp), rounding tolerance (4dp).
    private const val CHROME_DP = 16f
    data class Heights(val peek: Float, val expanded: Float)

    fun calculate(available: Float, automaticLtx: Boolean, header: Float, rows: List<Float>): Heights {
        val space = available.coerceAtLeast(0f)
        if (!automaticLtx || rows.isEmpty()) return Heights(space * .30f, space * .72f)
        val required = header.coerceAtLeast(0f) + rows.sum() +
            (rows.size - 1).coerceAtLeast(0) * ROW_GAP_DP + CHROME_DP
        val peek = required.coerceAtMost(space * .82f)
        val expanded = maxOf(space * .72f, (peek + 56f).coerceAtMost(space * .94f))
        return Heights(peek, expanded)
    }
}
