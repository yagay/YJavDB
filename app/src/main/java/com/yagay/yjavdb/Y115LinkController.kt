package com.yagay.yjavdb

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class LinkSettings(val enabled: Boolean = true, val hideOwned: Boolean = false,
    val saved: Boolean = true, val played: Boolean = true, val temp: Boolean = true,
    val startup: Boolean = true, val resume: Boolean = true, val autoRefresh: Boolean = true,
    val downloaded: Boolean = true) {
    fun locations() = setOfNotNull("saved".takeIf { saved }, "played".takeIf { played },
        "temp".takeIf { temp }, "downloaded".takeIf { downloaded })
}
internal data class LinkState(val settings: LinkSettings, val mirror: Y115Snapshot = Y115Snapshot(),
    val syncing: Boolean = false, val indexCounts: Y115IndexCounts? = null)

/** Synchronizes only the local provider. No catalogue requests, even on startup or provider changes. */
internal class Y115LinkController(context: Context, private val scope: CoroutineScope,
    private val diagnostics: CatalogDiagnostics, private val onConfirmed: (Y115Snapshot) -> Unit = {}) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("y115_link", Context.MODE_PRIVATE)
    private val source = Y115Mirror(app, diagnostics)
    private fun readCounts(): Y115IndexCounts? {
        val at = prefs.getLong("index_count_at",0L)
        if (at <= 0L) return null
        val total = prefs.getInt("index_count_total",-1)
        val saved = prefs.getInt("index_count_saved",-1)
        val played = prefs.getInt("index_count_played",-1)
        val temp = prefs.getInt("index_count_temp",-1)
        val live = prefs.getInt("index_count_live",total)
        val history = prefs.getInt("index_count_history",0)
        val downloaded = prefs.getInt("index_count_downloaded",0)
        if (total < 0 || saved !in 0..total || played !in 0..total || temp !in 0..total ||
            live !in 0..total || history !in 0..total || downloaded !in 0..history) return null
        return Y115IndexCounts(total,saved,played,temp,at,live,history,downloaded)
    }
    private fun saveCounts(counts: Y115IndexCounts) {
        prefs.edit().putLong("index_count_at",counts.at).putInt("index_count_total",counts.total)
            .putInt("index_count_saved",counts.saved).putInt("index_count_played",counts.played)
            .putInt("index_count_temp",counts.temp).putInt("index_count_live",counts.liveTotal)
            .putInt("index_count_history",counts.historyTotal).putInt("index_count_downloaded",counts.downloaded).apply()
    }
    private val mutable = MutableStateFlow(LinkState(LinkSettings(prefs.getBoolean("enabled",true),
        prefs.getBoolean("hide_owned",false), prefs.getBoolean("saved",true),
        prefs.getBoolean("played",true), prefs.getBoolean("temp",true),
        downloaded = prefs.getBoolean("downloaded",true)), indexCounts = readCounts()))
    val state = mutable.asStateFlow()
    private var foreground = false
    private var currentDetail: String? = null
    private var job: Job? = null
    private var debounce: Job? = null
    private var pending = false
    private var registered = false
    private var epoch = 0
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if(!foreground || !mutable.value.settings.enabled) return
            debounce?.cancel()
            debounce = scope.launch { delay(350); refresh() }
        }
    }
    private fun observe() {
        if(registered || !foreground || !mutable.value.settings.enabled) return
        registered = runCatching {
            app.contentResolver.registerContentObserver(Y115Mirror.URI,true,observer)
            true
        }.getOrElse { diagnostics.event("mirror_observer_failed"); false }
    }
    private fun unobserve() {
        if(registered) runCatching { app.contentResolver.unregisterContentObserver(observer) }
        registered = false
    }
    fun resume() {
        foreground = true
        observe()
        refresh()
    }
    fun pause() {
        foreground = false
        unobserve()
        cancelRead()
        mutable.value = mutable.value.copy(mirror = mutable.value.mirror.copy(live = false), syncing = false)
    }
    private fun cancelRead() {
        epoch++
        debounce?.cancel()
        debounce = null
        job?.cancel()
        job = null
        pending = false
        mutable.value = mutable.value.copy(syncing = false)
    }
    fun enterDetail(url: String) {
        val key = workKey(url) ?: return
        if(currentDetail == key) return
        currentDetail = key
        // Recent local snapshot already participates in observe(); refresh on missing or old data.
        val mirror = mutable.value.mirror
        if(!mirror.live || System.currentTimeMillis()-mirror.syncedAt > 30_000L) refresh()
    }
    fun leaveDetail() { currentDetail = null }
    fun update(settings: LinkSettings) {
        val fixed = settings.copy(startup=true,resume=true,autoRefresh=true)
        prefs.edit().putBoolean("enabled",fixed.enabled).putBoolean("hide_owned",fixed.hideOwned)
            .putBoolean("saved",fixed.saved).putBoolean("played",fixed.played).putBoolean("temp",fixed.temp)
            .putBoolean("downloaded",fixed.downloaded).apply()
        val old = mutable.value
        if (!fixed.enabled) { unobserve(); cancelRead() }
        mutable.value = mutable.value.copy(settings = fixed, mirror = if (fixed.enabled)
            old.mirror.copy(allowedLocations = fixed.locations()) else Y115Snapshot(message = "联动已关闭"),
            syncing = fixed.enabled && old.syncing)
        if(fixed.enabled) { observe(); if(!old.settings.enabled) refresh() }
        diagnostics.event("mirror_settings","enabled" to fixed.enabled.asLog(),"localAutoSync" to 1)
    }
    fun refresh() {
        if (!foreground || !mutable.value.settings.enabled) return
        if(job?.isActive == true) { pending = true; return }
        pending = false
        val token = epoch
        job = scope.launch {
            val previous = mutable.value.mirror
            mutable.value = mutable.value.copy(syncing = true)
            val started = android.os.SystemClock.elapsedRealtime()
            diagnostics.event("mirror_local_sync_start")
            try {
                val (snapshot, counts) = withContext(Dispatchers.IO) {
                    val result = source.sync(previous)
                    result to if (result.live) Y115IndexCounts.from(result) else null
                }
                if (token == epoch && foreground && mutable.value.settings.enabled) {
                    val current = mutable.value
                    val confirmed = snapshot.copy(allowedLocations = current.settings.locations())
                    if (counts != null) saveCounts(counts)
                    mutable.value = current.copy(mirror = confirmed, syncing = false,
                        indexCounts = counts ?: current.indexCounts)
                    if (confirmed.live) onConfirmed(confirmed)
                    diagnostics.event("mirror_local_sync","live" to confirmed.live.asLog(),
                        "entries" to confirmed.entries.size,"history" to confirmed.historyEntries.size,
                        "ms" to (android.os.SystemClock.elapsedRealtime()-started))
                }
            } finally {
                if(token == epoch) {
                    job = null
                    mutable.value = mutable.value.copy(syncing = false)
                    if(pending) { pending = false; refresh() }
                }
            }
        }
    }
}
