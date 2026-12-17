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
    val observations: Map<String, ResourceObservation> = emptyMap(),
    val ownedEvidence: Map<String, Set<String>> = emptyMap(),
    val visitedWorks: Set<String> = emptySet(),
    val visitTimes: Map<String, VisitTimes> = emptyMap()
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
            mutable.value = CatalogDataState(store.pages("bookmarks"), store.pages("history"), store.magnets(), store.loadEvidence(), store.loadObservations(), store.loadOwnedEvidence(), store.visitedWorks(), store.visitTimes())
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
            history = store.pages("history"), magnets = store.magnets(), works = store.loadEvidence(),
            observations = store.loadObservations(), ownedEvidence = store.loadOwnedEvidence(), visitedWorks = store.visitedWorks(), visitTimes = store.visitTimes())
    }
    fun visit(url: String, title: String) = work("visit") {
        if (valid(url)) {
            store.history(url, title)
            val key = workKey(url)
            val previous = mutable.value
            val entry = store.page("history",url)
            mutable.value = previous.copy(history = if(entry == null) previous.history else
                (listOf(entry) + previous.history.filterNot { it.url == url }).sortedWith(compareByDescending<Page> { it.visitedAt }.thenByDescending { it.url }),
                visitedWorks = if (key == null || key in previous.visitedWorks) previous.visitedWorks else previous.visitedWorks + key,
                visitTimes = store.visitTimes())
            if (key != null && key !in previous.visitedWorks) diagnostics.event("visited_work_saved")
        }
    }
    fun toggleBookmark(url: String, title: String, card: MovieCard? = null) = work("bookmark") {
        if (!valid(url)) return@work
        if (card != null) store.rememberMetadata(card)
        if (store.hasBookmark(url)) { store.removeBookmark(url); diagnostics.event("bookmark_remove") }
        else { store.bookmark(url, title); diagnostics.event("bookmark_add") }
        val entry = store.page("bookmarks",url)
        val rest = mutable.value.bookmarks.filterNot { it.url == url }
        mutable.value = mutable.value.copy(bookmarks = if(entry == null) rest else
            (listOf(entry) + rest).sortedWith(compareByDescending<Page> { it.visitedAt }.thenByDescending { it.url }))
    }
    fun observe(snapshot: PageSnapshot, mirror: Y115Snapshot = Y115Snapshot()) = work("observe") {
        if (snapshot.blocked || snapshot.kind != PageKind.DETAIL) return@work
        val key = workKey(snapshot.url) ?: return@work
        snapshot.details?.let {
            store.rememberMetadata(MovieCard(it.url,it.title,it.code,it.cover))
            fun updateMetadata(pages: List<Page>) = pages.map { existing ->
                if(workKey(existing.url) == key) existing.copy(
                    cover = it.cover.ifBlank { existing.cover }, code = it.code.ifBlank { existing.code }) else existing
            }
            mutable.value = mutable.value.copy(history = updateMetadata(mutable.value.history), bookmarks = updateMetadata(mutable.value.bookmarks))
        }
        val rows = snapshot.magnetRows.orEmpty()
        if (rows.isNotEmpty()) {
            recordObservation(key, rows)
            recordOwned(rows.mapNotNull { MagnetTools.hash(it.uri) }.toSet(),mirror)
        }
    }
    // Local provider sync matches every cached work, without requesting catalogue pages.
    fun rememberOwned(snapshot: Y115Snapshot) = work("owned_evidence") {
        if (!snapshot.live) return@work
        val hashes = mutable.value.works.values.flatMap { it.hashes }.toSet()
        recordOwned(hashes,snapshot)
    }
    private fun recordOwned(hashes: Set<String>, snapshot: Y115Snapshot) {
        val old = mutable.value.ownedEvidence
        val changes = linkedMapOf<String, Set<String>>()
        val now = System.currentTimeMillis()
        var matched = 0
        var missing = 0
        var expired = 0
        hashes.forEach { hash ->
            val locations = snapshot.confirmedLocations(hash,now)
            if(locations.isNotEmpty()) matched++
            else if(hash in snapshot.entries || hash in snapshot.historyEntries) expired++ else missing++
            val extra = locations - old[hash].orEmpty()
            if (extra.isNotEmpty()) changes[hash] = extra
        }
        diagnostics.event("owned_match_summary","checked" to hashes.size,"matched" to matched,
            "missing" to missing,"expired" to expired,"new" to changes.size)
        if (changes.isEmpty()) return
        store.writeOwnedEvidence(changes)
        val merged = old.toMutableMap()
        changes.forEach { (hash, locations) -> merged[hash] = old[hash].orEmpty() + locations }
        mutable.value = mutable.value.copy(ownedEvidence = merged.toMap())
        diagnostics.event("owned_evidence_saved","hashes" to changes.size)
    }
    /** Record an explicitly opened magnet against its verified detail route, before handoff. */
    fun rememberOpenedMagnet(magnet: Magnet) = work("opened_magnet") {
        val key = workKey(magnet.pageUrl) ?: return@work
        if (MagnetTools.hash(magnet.uri) == null) return@work
        recordObservation(key,listOf(magnet))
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
        val entry = store.magnet(magnet.uri) ?: return@work
        mutable.value = mutable.value.copy(magnets = listOf(entry) + mutable.value.magnets.filterNot { it.uri == entry.uri })
    }
}
