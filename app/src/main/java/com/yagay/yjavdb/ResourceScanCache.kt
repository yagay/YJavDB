package com.yagay.yjavdb

/** Valid successful observations, separate from durable evidence. A nonmatching
 * result is only a time-limited observation, never proof of permanent absence. */
internal data class ResourceObservation(val at: Long, val positive: Boolean) {
    fun fresh(now: Long, hours: Int, negativeHours: Int = 24): Boolean =
        ResourceScanPolicy.fresh(at,now,if (positive) hours else negativeHours.coerceIn(1,168))
}
