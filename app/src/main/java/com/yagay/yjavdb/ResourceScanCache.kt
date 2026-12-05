package com.yagay.yjavdb

/** Successful observations, kept separately from permanent positive evidence.
 * A result without an LTX match is only a short-lived observation, not proof
 * that the site never has one. */
internal data class ResourceObservation(val at: Long, val positive: Boolean) {
    fun fresh(now: Long, hours: Int): Boolean =
        ResourceScanPolicy.fresh(at,now,hours) &&
            (positive || now-at < ResourceScanPolicy.UNKNOWN_RETRY_MS)
}
