package com.yagay.yjavdb

import android.content.Context
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Preferences only; resources are read solely from the user-opened detail page. */
internal class ResourcePreviewController(context: Context,
    lifecycle: Lifecycle, scope: CoroutineScope, session: AccountSession,
    private val repository: CatalogDataRepository, private val diagnostics: CatalogDiagnostics) {
    private val prefs = context.getSharedPreferences("resource_scan_settings", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(ResourceScanSettings(ltxFirst = prefs.getBoolean("ltx_first",true)))
    val settings = mutable.asStateFlow()
    init { persist(mutable.value) }
    private fun persist(value: ResourceScanSettings) {
        prefs.edit().putString("mode",ResourceScanMode.CACHE.name)
            .putInt("hours",ResourceScanSettings.PERMANENT).putBoolean("detail_only",true)
            .putBoolean("ltx_first",value.ltxFirst).apply()
    }
    fun update(value: ResourceScanSettings) {
        val fixed = ResourceScanSettings(ltxFirst = value.ltxFirst)
        mutable.value = fixed
        persist(fixed)
        diagnostics.event("resource_settings","detailOnly" to 1,"permanent" to 1,"ltxFirst" to fixed.ltxFirst.asLog())
    }
    fun suspendForLogin() = Unit
    fun accountChanged() = Unit
    fun clearTimestamps() {
        repository.clearScanObservations()
        diagnostics.event("preview_cache_clear")
    }
}
