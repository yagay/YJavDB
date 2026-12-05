package com.yagay.yjavdb

import org.json.JSONObject

enum class ControlKind { LINK, SINGLE, MULTIPLE, SORT }
data class FilterLink(val title: String, val url: String, val selected: Boolean,
    val kind: ControlKind = ControlKind.LINK, val id: String = title, val disabled: Boolean = false)
enum class GroupRole { FILTER, SORT }
data class FilterGroup(val title: String, val links: List<FilterLink>, val path: List<String> = listOf(title),
    val id: String = title, val role: GroupRole = GroupRole.FILTER)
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
                                add(FilterLink(title, url, item.optBoolean("selected"),
                                    runCatching { ControlKind.valueOf(item.optString("kind", group.optString("kind", "LINK")).uppercase()) }.getOrDefault(ControlKind.LINK),
                                    item.optString("id", title), item.optBoolean("disabled")))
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
                        val role = if (group.optString("role") == "SORT" || options.all { it.kind == ControlKind.SORT })
                            GroupRole.SORT else GroupRole.FILTER
                        add(FilterGroup(title, options, path, group.optString("id", title), role))
                    }
                }
            })
        }
    }
}
