package com.yagay.yjavdb

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class LinkSettings(val enabled: Boolean = true, val hideOwned: Boolean = false,
    val saved: Boolean = true, val played: Boolean = true, val temp: Boolean = true,
    val startup: Boolean = false, val resume: Boolean = false, val autoRefresh: Boolean = false) {
    fun locations() = setOfNotNull("saved".takeIf { saved }, "played".takeIf { played }, "temp".takeIf { temp })
}
internal data class LinkState(val settings: LinkSettings, val mirror: Y115Snapshot = Y115Snapshot(),
    val syncing: Boolean = false)

/** Reads the local Y115 provider only after entering a detail page. */
internal class Y115LinkController(context: Context, private val scope: CoroutineScope,
    private val diagnostics: CatalogDiagnostics, private val onConfirmed: (Y115Snapshot) -> Unit = {}) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("y115_link", Context.MODE_PRIVATE)
    private val source = Y115Mirror(app, diagnostics)
    private val mutable = MutableStateFlow(LinkState(LinkSettings(prefs.getBoolean("enabled",true),
        prefs.getBoolean("hide_owned",false), prefs.getBoolean("saved",true),
        prefs.getBoolean("played",true), prefs.getBoolean("temp",true))))
    val state = mutable.asStateFlow()
    private var foreground = false
    private var currentDetail: String? = null
    private var attemptedDetail: String? = null
    private var job: Job? = null
    private var epoch = 0
    init { prefs.edit().putBoolean("startup",false).putBoolean("resume",false).putBoolean("auto_refresh",false).apply() }
    fun resume() {
        foreground = true
        if (currentDetail != null && attemptedDetail != currentDetail) refresh()
    }
    fun pause() {
        foreground = false
        if (job?.isActive == true) attemptedDetail = null
        cancelRead()
        mutable.value = mutable.value.copy(mirror = mutable.value.mirror.copy(live = false), syncing = false)
    }
    private fun cancelRead() {
        epoch++
        job?.cancel()
        job = null
        mutable.value = mutable.value.copy(syncing = false)
    }
    fun enterDetail(url: String) {
        val key = workKey(url) ?: return
        if (currentDetail != key) {
            cancelRead()
            currentDetail = key
            attemptedDetail = null
        }
        if (attemptedDetail != key) refresh()
    }
    fun leaveDetail() {
        if (currentDetail == null) return
        currentDetail = null
        attemptedDetail = null
        cancelRead()
    }
    fun update(settings: LinkSettings) {
        val fixed = settings.copy(startup=false,resume=false,autoRefresh=false)
        prefs.edit().putBoolean("enabled",fixed.enabled).putBoolean("hide_owned",fixed.hideOwned)
            .putBoolean("saved",fixed.saved).putBoolean("played",fixed.played).putBoolean("temp",fixed.temp)
            .putBoolean("startup",false).putBoolean("resume",false).putBoolean("auto_refresh",false).apply()
        if (!fixed.enabled) { cancelRead(); attemptedDetail = null }
        val old = mutable.value
        mutable.value = old.copy(settings = fixed, mirror = if (fixed.enabled)
            old.mirror.copy(allowedLocations = fixed.locations()) else Y115Snapshot(message = "联动已关闭"),
            syncing = fixed.enabled && old.syncing)
        diagnostics.event("mirror_settings","enabled" to fixed.enabled.asLog(),"detailOnly" to 1)
    }
    fun refresh() {
        val key = currentDetail ?: return
        if (!foreground || !mutable.value.settings.enabled || job?.isActive == true) return
        attemptedDetail = key
        val token = epoch
        job = scope.launch {
            val previous = mutable.value.mirror
            mutable.value = mutable.value.copy(syncing = true)
            val started = android.os.SystemClock.elapsedRealtime()
            diagnostics.event("mirror_detail_sync_start")
            val snapshot = withContext(Dispatchers.IO) { source.sync(previous) }
            if (token == epoch && foreground && currentDetail == key && mutable.value.settings.enabled) {
                val current = mutable.value
                val confirmed = snapshot.copy(allowedLocations = current.settings.locations())
                mutable.value = current.copy(mirror = confirmed, syncing = false)
                if (confirmed.live) onConfirmed(confirmed)
                diagnostics.event("mirror_detail_sync","live" to confirmed.live.asLog(),"entries" to confirmed.entries.size,
                    "ms" to (android.os.SystemClock.elapsedRealtime()-started))
            }
        }
    }
}
