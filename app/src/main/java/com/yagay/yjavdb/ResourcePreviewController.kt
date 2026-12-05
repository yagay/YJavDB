package com.yagay.yjavdb

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class ResourceScanProgress(val total: Int = 0, val completed: Int = 0,
    val cached: Int = 0, val deferred: Int = 0, val outside: Int = 0) {
    val handled: Int get() = (completed+cached+deferred+outside).coerceAtMost(total)
}

internal enum class ResourceScanStatus(val label: String) {
    IDLE(""), RUNNING("正在检测可见条目"), PAUSED("检测已暂停：网站限制或要求验证"),
    LOGIN("检测已暂停：需要确认网站登录"), ERROR("检测暂时失败")
}
/** Foreground-only, sequential preview. Uses the ordinary website session,
 * does not open external apps or follow resource links. */
@SuppressLint("SetJavaScriptEnabled")
internal class ResourcePreviewController(private val context: Context,
    val lifecycle: Lifecycle, private val scope: CoroutineScope, private val session: AccountSession,
    private val repository: CatalogDataRepository, private val diagnostics: CatalogDiagnostics) {
    private val prefs = context.getSharedPreferences("resource_scan_settings", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(ResourceScanSettings(
        runCatching { ResourceScanMode.valueOf(prefs.getString("mode","VISIBLE").orEmpty()) }.getOrDefault(ResourceScanMode.VISIBLE),
        prefs.getInt("hours",24).takeIf { it in ResourceScanSettings.positiveHours } ?: 24,
        prefs.getInt("negative_hours",24).takeIf { it in ResourceScanSettings.hours } ?: 24,
        prefs.getBoolean("detail_only",false)))
    val settings = mutable.asStateFlow()
    private val mutableStatus = MutableStateFlow(ResourceScanStatus.IDLE)
    val status = mutableStatus.asStateFlow()
    private val lock = Mutex()
    private val http: ResourceDataSource = ResourceHttpReader(diagnostics)
    private val web = ResourceWebReader(context,session,diagnostics)
    private var preferWeb = false
    private var lastAgent: String? = null
    private val mutableProgress = MutableStateFlow(ResourceScanProgress())
    val progress = mutableProgress.asStateFlow()
    private val unknownUntil = LinkedHashMap<String,Long>()
    private var lastRequest = -ResourceScanPolicy.REQUEST_INTERVAL_MS
    private var pausedUntil = prefs.getLong("paused_until",0L)
    private var loginPaused = false
    private val queue = ResourceViewportQueue()
    private val epoch = MutableStateFlow(0L)
    private var inLogin = false
    init {
        scope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                epoch.collectLatest {
                    queue.state.collect { request ->
                        if (request != null && request.urls.isNotEmpty()) scan(request)
                    }
                }
            }
        }
    }
    fun submitViewport(owner: Any, agent: String, urls: List<String>, manual: Boolean = false) {
        if (!inLogin && settings.value.listEnabled &&
            (manual == (settings.value.mode == ResourceScanMode.MANUAL))) queue.submit(owner,agent,urls,manual)
    }
    fun restrictViewport(owner: Any, urls: List<String>) = queue.restrict(owner,urls)
    fun detachViewport(owner: Any) = queue.detach(owner)
    fun suspendForLogin() {
        inLogin = true
        queue.clear()
        epoch.value++
    }

    fun update(value: ResourceScanSettings) {
        val previous = mutable.value
        mutable.value = value
        if (previous != value) { queue.clear(); epoch.value++ }
        prefs.edit().putString("mode",value.mode.name).putInt("hours",value.ttlHours).putInt("negative_hours",value.negativeTtlHours).putBoolean("detail_only",value.detailOnly).apply()
        diagnostics.event("preview_settings","mode" to value.mode.ordinal,"hours" to value.ttlHours,"negativeHours" to value.negativeTtlHours,"detailOnly" to value.detailOnly.asLog())
    }
    fun accountChanged() {
        queue.clear()
        epoch.value++
        inLogin = false
        loginPaused = false
        preferWeb = false
        if (mutableStatus.value == ResourceScanStatus.LOGIN) mutableStatus.value = ResourceScanStatus.IDLE
    }
    fun clearTimestamps() {
        queue.clear()
        epoch.value++
        repository.clearScanObservations()
        unknownUntil.clear()
        diagnostics.event("preview_cache_clear")
    }
    private fun rememberUnknown(url: String) {
        val key = workKey(url) ?: return
        unknownUntil[key] = SystemClock.elapsedRealtime() + ResourceScanPolicy.UNKNOWN_RETRY_MS
        while (unknownUntil.size > 300) unknownUntil.remove(unknownUntil.keys.first())
    }

    private suspend fun scan(request: ResourceViewport) = lock.withLock {
        val config = settings.value
        val agent = request.agent
        fun stillVisible(url: String) = !inLogin && queue.contains(request,url)
        if (!config.listEnabled || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@withLock
        if (loginPaused) { mutableStatus.value = ResourceScanStatus.LOGIN; return@withLock }
        if (System.currentTimeMillis() < pausedUntil) { mutableStatus.value = ResourceScanStatus.PAUSED; return@withLock }
        if (!repository.prepareScan()) return@withLock
        if (lastAgent != agent) { lastAgent = agent; preferWeb = false }
        mutableStatus.value = ResourceScanStatus.IDLE
        val targets = request.urls
        diagnostics.event("preview_batch","visible" to targets.size)
        var completed = 0
        var skipped = 0
        var started = 0
        var cached = 0
        var deferred = 0
        var outside = 0
        var waitMs = 0L
        fun publishProgress() {
            mutableProgress.value = ResourceScanProgress(targets.size,completed,cached,deferred,outside)
        }
        publishProgress()
        try {
            for (url in targets) {
                currentCoroutineContext().ensureActive()
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || config != settings.value) break
                val now = SystemClock.elapsedRealtime()
                val key = workKey(url) ?: continue
                if (!stillVisible(url)) { skipped++; outside++; publishProgress(); continue }
                if (repository.scanFresh(url,config.ttlHours,config.negativeTtlHours)) {
                    skipped++; cached++; publishProgress(); diagnostics.event("preview_cache_hit"); continue
                }
                if ((unknownUntil[key] ?: 0L) > now) {
                    skipped++; deferred++; publishProgress(); diagnostics.event("preview_retry_deferred"); continue
                }
                val wait = (ResourceScanPolicy.REQUEST_INTERVAL_MS - (now - lastRequest)).coerceAtLeast(0L)
                if (wait > 0) { val before = SystemClock.elapsedRealtime(); delay(wait); waitMs += SystemClock.elapsedRealtime()-before }
                currentCoroutineContext().ensureActive()
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || config != settings.value) break
                // The viewport may have moved while waiting. Do not start stale items.
                if (!stillVisible(url)) { skipped++; outside++; publishProgress(); continue }
                // A different foreground path may have committed the same record during the wait.
                if (repository.scanFresh(url,config.ttlHours,config.negativeTtlHours)) {
                    skipped++; cached++; publishProgress(); diagnostics.event("preview_cache_hit_after_wait"); continue
                }
                lastRequest = SystemClock.elapsedRealtime()
                mutableStatus.value = ResourceScanStatus.RUNNING
                started++
                diagnostics.event("preview_start","item" to started,"batchSize" to targets.size)
                val result = try {
                    val initial = if (preferWeb) ResourceReadResult.NeedsRendering else http.read(url,agent)
                    if (initial == ResourceReadResult.NeedsRendering) {
                        if (!preferWeb) {
                            preferWeb = true
                            diagnostics.event("preview_render_required")
                            // The HTTP and compatibility navigation share the same request budget.
                            delay((ResourceScanPolicy.REQUEST_INTERVAL_MS - (SystemClock.elapsedRealtime()-lastRequest)).coerceAtLeast(0))
                            currentCoroutineContext().ensureActive()
                            if (!stillVisible(url) || config != settings.value || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                skipped++; outside++; publishProgress(); continue
                            }
                            lastRequest = SystemClock.elapsedRealtime()
                        }
                        web.read(url,agent)
                    } else initial
                }
                    catch (e: CancellationException) { diagnostics.event("preview_item_cancelled"); throw e }
                    catch (_: Exception) { ResourceReadResult.Retry }
                completed++
                publishProgress()
                when (result) {
                    is ResourceReadResult.Success -> {
                        if (repository.observePreview(url,result.rows)) {
                            diagnostics.event("preview_result","rows" to result.rows.size,
                                "ltx" to result.rows.count(LtxMetadata::qualified))
                        } else rememberUnknown(url)
                    }
                    ResourceReadResult.Empty -> {
                        // A missing resource panel is not proof of absence.
                        rememberUnknown(url)
                        diagnostics.event("preview_empty")
                    }
                    ResourceReadResult.Login -> {
                        loginPaused = true
                        mutableStatus.value = ResourceScanStatus.LOGIN
                        diagnostics.event("preview_login_required")
                        break
                    }
                    is ResourceReadResult.Restricted -> {
                        val wall = System.currentTimeMillis()
                        pausedUntil = wall + maxOf(ResourceScanPolicy.RATE_PAUSE_MS,result.retryAfterMs).coerceAtMost(Long.MAX_VALUE-wall)
                        prefs.edit().putLong("paused_until",pausedUntil).apply()
                        mutableStatus.value = ResourceScanStatus.PAUSED
                        diagnostics.event("preview_restricted")
                        break
                    }
                    ResourceReadResult.Loaded, ResourceReadResult.NeedsRendering, ResourceReadResult.Retry -> {
                        rememberUnknown(url)
                        mutableStatus.value = ResourceScanStatus.ERROR
                        diagnostics.event("preview_failed")
                        break
                    }
                }
            }
        } catch (e: CancellationException) {
            diagnostics.event("preview_batch_cancelled","started" to started,"completed" to completed)
            throw e
        } finally {
            web.close()
            publishProgress()
            diagnostics.event("preview_batch_end","started" to started,"completed" to completed,
                "skipped" to skipped,"total" to targets.size,"cached" to cached,
                "deferred" to deferred,"outside" to outside,"waitMs" to waitMs)
            if (mutableStatus.value == ResourceScanStatus.RUNNING) mutableStatus.value = ResourceScanStatus.IDLE
        }
    }

}
