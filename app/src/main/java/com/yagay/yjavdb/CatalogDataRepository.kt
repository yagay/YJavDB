package com.yagay.yjavdb

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class CatalogDataState(
    val bookmarks: List<Page> = emptyList(),
    val history: List<Page> = emptyList(),
    val magnets: List<Magnet> = emptyList(),
    val works: Map<String, WorkEvidence> = emptyMap(),
    val observations: Map<String, ResourceObservation> = emptyMap()
)

/** Serialize DB operations on IO. No database queries in Compose or WebView callbacks. */
internal class CatalogDataRepository(context: Context, private val scope: CoroutineScope,
    private val diagnostics: CatalogDiagnostics) {
    private val app = context.applicationContext
    private val store = Store(app)
    private val lock = Mutex()
    private var initialized = false
    private val mutable = MutableStateFlow(CatalogDataState())
    val state = mutable.asStateFlow()
    init { scope.coroutineContext[Job]?.invokeOnCompletion { runCatching { store.close() } } }
    private suspend fun initialize() {
        if (!initialized) {
            migrateWorkEvidence(app, store)
            store.pruneObservations(System.currentTimeMillis())
            mutable.value = CatalogDataState(store.pages("bookmarks"), store.pages("history"), store.magnets(), store.loadEvidence(), store.loadObservations())
            initialized = true
            diagnostics.event("storage_initialized", "bookmarks" to mutable.value.bookmarks.size, "history" to mutable.value.history.size, "resources" to mutable.value.magnets.size, "index" to mutable.value.works.size)
        }
    }
    private fun work(operation: String, block: suspend () -> Unit) {
        scope.launch(Dispatchers.IO) {
            try { lock.withLock { initialize(); block() }; diagnostics.event("storage_" + operation + "_ok") }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { diagnostics.event("storage_" + operation + "_error") }
        }
    }
    fun refresh() = work("refresh") {
        mutable.value = mutable.value.copy(bookmarks = store.pages("bookmarks"),
            history = store.pages("history"), magnets = store.magnets())
    }
    fun visit(url: String, title: String) = work("visit") {
        if (valid(url)) {
            store.history(url, title)
            mutable.value = mutable.value.copy(history = store.pages("history"))
        }
    }
    fun toggleBookmark(url: String, title: String, card: MovieCard? = null) = work("bookmark") {
        if (!valid(url)) return@work
        if (card != null) store.rememberMetadata(card)
        if (store.hasBookmark(url)) { store.removeBookmark(url); diagnostics.event("bookmark_remove") }
        else { store.bookmark(url, title); diagnostics.event("bookmark_add") }
        mutable.value = mutable.value.copy(bookmarks = store.pages("bookmarks"))
    }
    fun observe(snapshot: PageSnapshot) = work("observe") {
        if (snapshot.blocked) return@work
        if (snapshot.kind != PageKind.DETAIL) {
            recordListEvidence(snapshot.listing?.observedResources.orEmpty())
            return@work
        }
        val key = workKey(snapshot.url) ?: return@work
        snapshot.details?.let {
            store.rememberMetadata(MovieCard(it.url,it.title,it.code,it.cover))
            mutable.value = mutable.value.copy(history = store.pages("history"), bookmarks = store.pages("bookmarks"))
        }
        val rows = snapshot.magnetRows.orEmpty()
        if (rows.isNotEmpty()) {
            recordObservation(key, rows)
        }
    }
    private fun recordListEvidence(values: Map<String,List<Magnet>>) {
        if (values.isEmpty()) return
        val next = mutable.value.works.toMutableMap()
        val changed = linkedMapOf<String,WorkEvidence>()
        for ((url,rows) in values) {
            val key = workKey(url) ?: continue
            val evidence = WorkEvidence.from(rows)
            if (evidence.hashes.isEmpty()) continue
            val old = next[key] ?: WorkEvidence()
            val merged = old.merge(evidence)
            if (old == merged) continue
            next[key] = merged
            changed[key] = merged
        }
        if (changed.isEmpty()) return
        store.writeEvidenceBatch(changed)
        mutable.value = mutable.value.copy(works = next.toMap())
        diagnostics.event("list_index_batch","items" to changed.size,"ltx" to changed.values.sumOf { it.ltx.size })
    }
    suspend fun observePreview(url: String, rows: List<Magnet>): Boolean = withContext(Dispatchers.IO) {
        val key = workKey(url) ?: return@withContext false
        try {
            lock.withLock {
                initialize()
                if (rows.none { MagnetTools.hash(it.uri) != null }) return@withLock false
                recordObservation(key, rows)
                val merged = mutable.value.works[key] ?: WorkEvidence()
                diagnostics.event("preview_index_verified","hashes" to merged.hashes.size,"ltx" to merged.ltx.size)
                true
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { diagnostics.event("preview_storage_error"); false }
    }
    suspend fun prepareScan(): Boolean = withContext(Dispatchers.IO) {
        try { lock.withLock { initialize() }; true }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { diagnostics.event("preview_storage_error"); false }
    }
    fun scanFresh(url: String, hours: Int, negativeHours: Int): Boolean {
        val key = workKey(url) ?: return false
        val state = mutable.value
        return ResourceScanPolicy.observationFresh(state.works[key]?.ltx?.isNotEmpty() == true,
            state.observations[key],System.currentTimeMillis(),hours,negativeHours)
    }
    fun clearScanObservations() = work("clear_observations") {
        store.clearObservations()
        mutable.value = mutable.value.copy(observations = emptyMap())
    }
    private fun recordObservation(key: String, rows: List<Magnet>) {
        val evidence = WorkEvidence.from(rows)
        if (evidence.hashes.isEmpty()) return
        val old = mutable.value.works[key] ?: WorkEvidence()
        val merged = old.merge(evidence)
        val stamp = ResourceObservation(System.currentTimeMillis(),evidence.ltx.isNotEmpty())
        store.writeResourceObservation(key,evidence.takeIf { old != merged },stamp)
        val observations = mutable.value.observations + (key to stamp)
        mutable.value = mutable.value.copy(
            works = if (old == merged) mutable.value.works else mutable.value.works + (key to merged),
            observations = if (observations.size <= 2000) observations
                else observations.entries.sortedByDescending { it.value.at }.take(2000).associate { it.key to it.value })
        if (old != merged) diagnostics.event("work_evidence", "hashes" to evidence.hashes.size, "ltx" to evidence.ltx.size)
    }
    fun remember(card: MovieCard) = work("metadata") { store.rememberMetadata(card) }
    fun saveMagnet(magnet: Magnet) = work("save_resource") {
        if (MagnetTools.hash(magnet.uri) == null) return@work
        store.saveMagnet(magnet)
        mutable.value = mutable.value.copy(magnets = store.magnets())
    }
}
