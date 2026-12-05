package com.yagay.javcatalog

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

data class SiteLink(
    val title: String,
    val url: String,
    val group: List<String> = listOf("网站导航")
)

data class SiteNavigation(
    val url: String,
    val links: List<SiteLink>,
    val examined: Int = 0,
    val rejected: Int = 0,
    val duplicates: Int = 0
) {
    // A destination can legitimately appear under more than one group.
    fun merge(other: SiteNavigation): SiteNavigation {
        val merged = LinkedHashMap<Pair<List<String>, String>, SiteLink>()
        (links + other.links).forEach { merged[it.group to it.url] = it }
        return other.copy(links = merged.values.toList())
    }

    fun matching(query: String): List<SiteLink> {
        val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return links.filter { link ->
            val text = (link.group + link.title).joinToString(" ")
            terms.all { text.contains(it, ignoreCase = true) }
        }
    }

    fun toJson(): String = JSONObject().apply {
        put("url", url)
        put("links", JSONArray().apply {
            links.forEach { link ->
                put(JSONObject().apply {
                    put("title", link.title)
                    put("url", link.url)
                    put("group", JSONArray(link.group))
                })
            }
        })
    }.toString()

    companion object {
        fun allowed(url: String): Boolean = try {
            val u = URI(url)
            val host = u.host?.lowercase().orEmpty()
            u.scheme.equals("https", ignoreCase = true) && u.userInfo == null &&
                (host == "javdb.com" || host.endsWith(".javdb.com"))
        } catch (_: Exception) { false }

        fun parse(raw: String): SiteNavigation {
            val json = JSONObject(raw)
            val array = json.optJSONArray("links")
            val links = buildList {
                if (array != null) for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val title = item.optString("title").trim()
                    val url = item.optString("url")
                    val groupArray = item.optJSONArray("group")
                    val group = buildList {
                        if (groupArray != null) for (j in 0 until groupArray.length()) {
                            val name = groupArray.optString(j).trim()
                            if (name.isNotBlank()) add(name)
                        }
                    }.ifEmpty { listOf("网站导航") }
                    if (title.isNotEmpty() && allowed(url)) add(SiteLink(title, url, group))
                }
            }
            return SiteNavigation(
                json.optString("url"), links.distinctBy { it.group to it.url },
                json.optInt("examined"), json.optInt("rejected"), json.optInt("duplicates")
            )
        }
    }
}
