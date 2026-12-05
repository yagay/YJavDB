package com.yagay.yjavdb

import org.json.JSONObject

data class FilterLink(val title: String, val url: String, val selected: Boolean)
data class FilterGroup(val title: String, val links: List<FilterLink>, val path: List<String> = listOf(title))
data class SiteFilters(val url: String, val groups: List<FilterGroup>) {
    companion object {
        fun parse(raw: String): SiteFilters {
            val obj = JSONObject(raw)
            val groups = obj.optJSONArray("groups")
            return SiteFilters(obj.optString("url"), buildList {
                if (groups != null) for (i in 0 until groups.length()) {
                    val group = groups.optJSONObject(i) ?: continue
                    val links = group.optJSONArray("links") ?: continue
                    val options = buildList {
                        for (j in 0 until links.length()) {
                            val item = links.optJSONObject(j) ?: continue
                            val title = item.optString("title")
                            val url = item.optString("url")
                            if (title.isNotBlank() && url.isNotBlank()) {
                                add(FilterLink(title, url, item.optBoolean("selected")))
                            }
                        }
                    }.distinctBy { it.title to it.url }
                    if (options.isNotEmpty()) {
                        val title = group.optString("title").ifBlank { "分类" }
                        val array = group.optJSONArray("path")
                        val path = buildList {
                            if (array != null) for (index in 0 until array.length()) {
                                val label = array.optString(index).trim()
                                if (label.isNotBlank()) add(label)
                            }
                        }.ifEmpty { listOf(title) }
                        add(FilterGroup(title, options, path))
                    }
                }
            })
        }
    }
}
