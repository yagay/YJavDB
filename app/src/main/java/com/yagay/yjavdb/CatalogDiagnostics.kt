package com.yagay.yjavdb

import org.json.JSONArray
import org.json.JSONObject

/** Bounded structured diagnostics. Never record URLs, account values, or resource names. */
internal class CatalogDiagnostics {
    private val events = ArrayDeque<JSONObject>()
    private val counts = linkedMapOf<String, Int>()
    @Synchronized fun event(name: String, vararg numbers: Pair<String, Number>) {
        counts[name] = (counts[name] ?: 0) + 1
        val event = JSONObject().put("event", name).put("at", System.currentTimeMillis())
        numbers.forEach { (key, value) -> event.put(key, value) }
        events.addLast(event)
        while (events.size > 200) events.removeFirst()
    }
    @Synchronized fun export(): JSONArray = JSONArray(events.toList())
    @Synchronized fun summary(): JSONObject = JSONObject(counts.toMap())
}
