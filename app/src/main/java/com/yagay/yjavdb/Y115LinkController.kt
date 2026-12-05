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
    val startup: Boolean = true, val resume: Boolean = true, val autoRefresh: Boolean = true) {
    fun locations() = setOfNotNull("saved".takeIf { saved }, "played".takeIf { played }, "temp".takeIf { temp })
}
internal data class LinkState(val settings: LinkSettings, val mirror: Y115Snapshot = Y115Snapshot(),
    val syncing: Boolean = false)

/** One shared, coalesced provider read. Invalidate badges when the account cannot be verified. */
internal class Y115LinkController(context: Context, private val scope: CoroutineScope,
    private val diagnostics: CatalogDiagnostics) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("y115_link", Context.MODE_PRIVATE)
    private val source = Y115Mirror(app, diagnostics)
    private val mutable = MutableStateFlow(LinkState(LinkSettings(prefs.getBoolean("enabled",true),
        prefs.getBoolean("hide_owned",false), prefs.getBoolean("saved",true),
        prefs.getBoolean("played",true), prefs.getBoolean("temp",true),
        prefs.getBoolean("startup",true), prefs.getBoolean("resume",true), prefs.getBoolean("auto_refresh",true))))
    val state = mutable.asStateFlow()
    private var foreground = false
    private var firstResume = true
    private var job: Job? = null
    private var pending = false
    private var epoch = 0
    private var registered = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { if (mutable.value.settings.autoRefresh) refresh() }
    }
    fun resume() {
        diagnostics.event("mirror_resume")
        foreground = true
        if (!registered && mutable.value.settings.enabled) {
            registered = runCatching { app.contentResolver.registerContentObserver(Y115Mirror.URI,true,observer) }.isSuccess
        }
        val settings = mutable.value.settings
        if ((firstResume && settings.startup) || (!firstResume && settings.resume)) refresh()
        firstResume = false
    }
    fun pause() {
        diagnostics.event("mirror_pause")
        foreground = false; epoch++; pending = false
        if (registered) { runCatching { app.contentResolver.unregisterContentObserver(observer) }; registered = false }
        mutable.value = mutable.value.copy(mirror = mutable.value.mirror.copy(live = false, message = "等待重新同步"), syncing = false)
    }
    fun update(settings: LinkSettings) {
        diagnostics.event("mirror_settings", "enabled" to settings.enabled.asLog(), "hide" to settings.hideOwned.asLog(), "locations" to settings.locations().size, "startup" to settings.startup.asLog(), "resume" to settings.resume.asLog(), "auto" to settings.autoRefresh.asLog())
        prefs.edit().putBoolean("enabled",settings.enabled).putBoolean("hide_owned",settings.hideOwned)
            .putBoolean("saved",settings.saved).putBoolean("played",settings.played).putBoolean("temp",settings.temp)
            .putBoolean("startup",settings.startup).putBoolean("resume",settings.resume)
            .putBoolean("auto_refresh",settings.autoRefresh).apply()
        val old = mutable.value
        if (!settings.enabled) {
            epoch++
            if (registered) { runCatching { app.contentResolver.unregisterContentObserver(observer) }; registered = false }
        }
        mutable.value = old.copy(settings = settings, mirror = if (settings.enabled)
            old.mirror.copy(allowedLocations = settings.locations()) else Y115Snapshot(message = "联动已关闭"),
            syncing = settings.enabled && old.syncing)
        if (settings.enabled && foreground && !old.settings.enabled) { resume(); refresh() }
    }
    fun refresh() {
        if (!foreground || !mutable.value.settings.enabled) return
        if (job?.isActive == true) { pending = true; diagnostics.event("mirror_coalesced"); return }
        job = scope.launch {
            do {
                pending = false
                if (!foreground || !mutable.value.settings.enabled) break
                delay(150)
                if (!foreground || !mutable.value.settings.enabled) break
                val token = epoch
                val previous = mutable.value.mirror
                mutable.value = mutable.value.copy(syncing = true)
                val started = android.os.SystemClock.elapsedRealtime()
                diagnostics.event("mirror_sync_start")
                val snapshot = withContext(Dispatchers.IO) { source.sync(previous) }
                if (token == epoch && foreground && mutable.value.settings.enabled) {
                    val current = mutable.value
                    mutable.value = current.copy(mirror = snapshot.copy(allowedLocations = current.settings.locations()), syncing = false)
                    diagnostics.event("mirror_sync", "live" to if (snapshot.live) 1 else 0, "entries" to snapshot.entries.size, "ms" to (android.os.SystemClock.elapsedRealtime()-started))
                }
            } while (pending)
        }
    }
}
