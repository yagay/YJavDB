package com.yagay.yjavdb

import org.json.JSONObject

data class HomeOption(val title: String, val url: String, val selected: Boolean)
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
                        if (title.isNotBlank() && url.isNotBlank()) add(HomeOption(title,url,item.optBoolean("selected")))
                    }
                }.distinctBy { it.title to it.url }
            }
            return HomeOptions(json.optString("url"),read("tabs"),read("filters"),read("sorting"),json.optInt("unrecognized"))
        }
    }
}
