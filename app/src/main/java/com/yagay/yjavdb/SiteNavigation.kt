package com.yagay.yjavdb

import org.json.JSONObject

data class SiteLink(val title: String, val url: String, val path: List<String> = emptyList())

/** Site sections only; never render content categories as main navigation. */
internal fun isSiteSectionLink(link: SiteLink): Boolean {
    val title = link.title.trim().lowercase()
    if (title in setOf(
            "censored", "uncensored", "western", "fc2", "anime",
            "有码", "有碼", "无码", "無碼", "欧美", "歐美",
            "最新", "latest", "newest"
        )) return false
    val path = runCatching { java.net.URI(link.url).path.orEmpty() }.getOrDefault("")
    if (path.startsWith("/actors") &&
        title !in setOf("演员", "演員", "女优", "女優", "actors", "actresses", "stars")) return false
    return true
}
data class SiteNavigation(val url: String, val links: List<SiteLink>, val categories: List<SiteLink> = emptyList(),
    val menu: List<SiteLink> = emptyList()) {
    fun merge(other: SiteNavigation): SiteNavigation = other.copy(
        links = other.links.ifEmpty { links }.distinctBy { Triple(it.path, it.title, it.url) },
        menu = other.menu.ifEmpty { menu }.distinctBy { Triple(it.path, it.title, it.url) },
        categories = other.categories.ifEmpty { categories }.distinctBy { Triple(it.path, it.title, it.url) }
    )
    fun toJson(): String = JSONObject().apply {
        put("url", url)
        fun encode(items: List<SiteLink>) = org.json.JSONArray().apply {
            items.forEach { put(JSONObject().put("title", it.title).put("url", it.url).put("path", org.json.JSONArray(it.path))) }
        }
        put("links", encode(links))
        put("categories", encode(categories))
        put("menu", encode(menu))
    }.toString()
    companion object {
        fun parse(raw: String): SiteNavigation {
            val json = JSONObject(raw)
            fun read(key: String): List<SiteLink> {
            val array = json.optJSONArray(key)
            return buildList {
                if (array != null) for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val title = item.optString("title").trim()
                    val url = item.optString("url")
                    val parents = item.optJSONArray("path")
                    val path = buildList {
                        if (parents != null) for (j in 0 until parents.length()) {
                            val name = parents.optString(j).trim()
                            if (name.isNotBlank()) add(name)
                        }
                    }
                    if (title.isNotEmpty() && validNavigationUrl(url)) add(SiteLink(title, url, path))
                }
            }
            }
            val links = read("links")
            val categories = read("categories").filter { link ->
                val path = java.net.URI(link.url).path.orEmpty()
                path == "/" || path.matches(Regex("/(tags|rankings|categories)(/.*)?"))
            }
            return SiteNavigation(json.optString("url"), links.filter(::isSiteSectionLink).distinctBy { Triple(it.path, it.title, it.url) },
                categories.distinctBy { Triple(it.path, it.title, it.url) },
                read("menu").distinctBy { Triple(it.path, it.title, it.url) })
        }
    }
}

private fun validNavigationUrl(url: String): Boolean = runCatching {
    val uri = java.net.URI(url)
    val host = uri.host.orEmpty()
    uri.scheme == "https" && uri.userInfo == null && (host == "javdb.com" || host.endsWith(".javdb.com"))
}.getOrDefault(false)
