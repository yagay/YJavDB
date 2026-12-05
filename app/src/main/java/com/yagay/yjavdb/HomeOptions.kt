package com.yagay.yjavdb

import org.json.JSONObject

data class HomeOption(val title: String, val url: String, val selected: Boolean, val group: Int = 0, val disabled: Boolean = false, val path: List<String> = emptyList())
data class HomeOptions(val url: String, val tabs: List<HomeOption>, val filters: List<HomeOption>,
    val sorting: List<HomeOption>, val unrecognized: Int) {
    companion object {
        fun parse(raw: String): HomeOptions {
            val json = JSONObject(raw)
            fun read(key: String): List<HomeOption> {
                val items = json.optJSONArray(key)
                return buildList {
                    if (items != null) for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val title = item.optString("title")
                        val url = item.optString("url")
                        val path = item.optJSONArray("path")
                        val parents = buildList {
                            if (path != null) for (j in 0 until path.length()) {
                                val label = path.optString(j).trim()
                                if (label.isNotBlank()) add(label)
                            }
                        }
                        if (title.isNotBlank() && url.isNotBlank()) add(HomeOption(title,url,item.optBoolean("selected"),item.optInt("group"),item.optBoolean("disabled"),parents))
                    }
                }.distinctBy { Triple(it.group, it.title, it.url) }
            }
            return HomeOptions(json.optString("url"),read("tabs"),read("filters"),read("sorting"),json.optInt("unrecognized"))
        }
    }
}
