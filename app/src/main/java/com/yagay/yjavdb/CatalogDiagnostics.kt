package com.yagay.yjavdb

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Numeric metadata and fixed event codes only. Never serialize exception messages or user data. */
internal class CatalogDiagnostics(private val context: Context? = null) {
    private val prefs = context?.getSharedPreferences("diagnostics_settings", Context.MODE_PRIVATE)
    private val enabledState = MutableStateFlow(prefs?.getBoolean("enabled", true) ?: true)
    val enabled = enabledState.asStateFlow()
    private val events = ArrayDeque<JSONObject>()
    private val counts = linkedMapOf<String, Int>()
    private val seen = object : LinkedHashMap<String, List<Pair<String, Number>>>(128,0.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,List<Pair<String,Number>>>?) = size > 2048
    }
    private val directory = context?.let { File(it.filesDir, "diagnostics") }
    private val sequence = java.util.concurrent.atomic.AtomicLong()
    private val session = java.util.UUID.randomUUID().toString()
    @Synchronized fun setEnabled(value: Boolean) {
        enabledState.value = value
        seen.clear()
        prefs?.edit()?.putBoolean("enabled", value)?.apply()
    }
    @Synchronized fun event(name: String, vararg numbers: Pair<String, Number>) {
        if (!enabledState.value) return
        counts[name] = (counts[name] ?: 0) + 1
        val event = JSONObject().put("event", name).put("at", System.currentTimeMillis())
            .put("seq", sequence.incrementAndGet()).put("session", session)
        numbers.forEach { (key, value) -> event.put(key, value) }
        events.addLast(event)
        while (events.size > 200) events.removeFirst()
        directory?.let { dir ->
            val line = event.toString() + "\n"
            writer.execute {
                runCatching {
                    dir.mkdirs()
                    val current = File(dir, "current.jsonl")
                    val previous = File(dir, "previous.jsonl")
                    if (current.length() + line.toByteArray().size > LIMIT) {
                        previous.delete()
                        if (!current.renameTo(previous)) current.delete()
                    }
                    current.appendText(line, Charsets.UTF_8)
                }
            }
        }
    }
    /** Key remains in memory only; neither raw identity nor hash is exported. */
    @Synchronized fun changed(name: String, key: String, vararg numbers: Pair<String, Number>) {
        if (!enabledState.value) return
        val id = name + ":" + key
        val signature = numbers.toList()
        if (seen.put(id,signature) != signature) event(name,*numbers)
    }
    @Synchronized fun export(): JSONArray = JSONArray(events.toList())
    @Synchronized fun summary(): JSONObject = JSONObject(counts.toMap())
    /** Called on IO. FIFO barrier includes all queued events before export. */
    fun persisted(): JSONArray {
        val dir = directory ?: return export()
        return runCatching {
            writer.submit<JSONArray> {
                val result = JSONArray()
                listOf("previous.jsonl","current.jsonl").forEach { name ->
                    val file = File(dir,name)
                    if (file.isFile) file.useLines { lines ->
                        lines.forEach { line -> runCatching { result.put(JSONObject(line)) } }
                    }
                }
                result
            }.get(5, TimeUnit.SECONDS)
        }.getOrElse { export() }
    }
    @Synchronized fun clear() {
        events.clear()
        counts.clear()
        seen.clear()
        directory?.let { dir -> writer.execute {
            runCatching { File(dir,"current.jsonl").delete(); File(dir,"previous.jsonl").delete() }
        } }
    }
    companion object {
        private const val LIMIT = 512 * 1024L
        private val writer = Executors.newSingleThreadExecutor()
        @Volatile private var instance: CatalogDiagnostics? = null
        @Synchronized fun get(context: Context): CatalogDiagnostics =
            instance ?: CatalogDiagnostics(context.applicationContext).also { instance = it }
    }
}
internal val LocalCatalogDiagnostics = staticCompositionLocalOf<CatalogDiagnostics?> { null }
internal fun Boolean.asLog() = if (this) 1 else 0
