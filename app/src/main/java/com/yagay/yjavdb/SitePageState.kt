package com.yagay.yjavdb

import org.json.JSONObject

data class PageOption(val title: String, val url: String)
data class SitePagination(val url: String, val previous: String, val next: String, val pages: List<PageOption>) {
    companion object {
        fun parse(raw: String): SitePagination {
            val json = JSONObject(raw)
            val pages = json.optJSONArray("pages")
            return SitePagination(json.optString("url"), json.optString("previous"), json.optString("next"),
                buildList {
                    if (pages != null) for (i in 0 until pages.length()) {
                        val item = pages.optJSONObject(i) ?: continue
                        val title = item.optString("title")
                        val url = item.optString("url")
                        if (title.isNotBlank() && url.isNotBlank()) add(PageOption(title, url))
                    }
                }.distinctBy { it.url })
        }
    }
}

internal class PageCache<T>(private val capacity: Int = 24) {
    private val entries = LinkedHashMap<String, T>(capacity, 0.75f, true)
    operator fun get(url: String): T? = entries[url]
    fun put(url: String, value: T) {
        entries[url] = value
        while (entries.size > capacity) entries.remove(entries.keys.first())
    }
    fun remove(url: String) = entries.remove(url)
    fun clear() = entries.clear()
}
