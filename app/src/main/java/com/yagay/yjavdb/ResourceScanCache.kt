package com.yagay.yjavdb

import android.content.Context

/** A bounded, persistent observation timestamp cache. No cookie, URI or title is stored here. */
internal class ResourceScanCache(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("resource_scan_cache_v2", Context.MODE_PRIVATE)
    private fun key(url: String): String? = workKey(url)?.let(::positionDigest)
    fun fresh(url: String, hours: Int, now: Long = System.currentTimeMillis()): Boolean {
        val id = key(url) ?: return true
        return ResourceScanPolicy.fresh(prefs.getLong(id,0),now,hours)
    }
    fun record(url: String) {
        val id = key(url) ?: return
        synchronized(lock) {
            val editor = prefs.edit()
            if (!prefs.contains(id)) {
                val all = prefs.all.entries
                if (all.size >= 2000) all.sortedBy { it.value as? Long ?: 0L }
                    .take(all.size - 1999).forEach { editor.remove(it.key) }
            }
            editor.putLong(id,System.currentTimeMillis()).apply()
        }
    }
    fun clear() { synchronized(lock) { prefs.edit().clear().apply() } }
    companion object { private val lock = Any() }
}
