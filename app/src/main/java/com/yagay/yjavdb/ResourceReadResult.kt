package com.yagay.yjavdb

internal sealed interface ResourceReadResult {
    data object Loaded : ResourceReadResult
    data class Success(val rows: List<Magnet>) : ResourceReadResult
    data object NeedsRendering : ResourceReadResult
    data object Empty : ResourceReadResult
    data class Restricted(val retryAfterMs: Long = 0) : ResourceReadResult
    data object Login : ResourceReadResult
    data object Retry : ResourceReadResult
}
