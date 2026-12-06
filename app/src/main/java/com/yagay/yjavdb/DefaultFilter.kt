package com.yagay.yjavdb

import java.net.URI
import java.net.URLDecoder

/** Explicitly saved catalogue destination; never replay individual filter requests. */
internal data class DefaultFilter(val url: String, val label: String) {
    companion object {
        fun normalize(url: String): String? = runCatching {
            if (!valid(url) || url.length > 4096) return null
            val uri = URI(url)
            if (SitePolicy.kind(url) !in setOf(PageKind.HOME, PageKind.LIST, PageKind.DIRECTORY)) return null
            if (SitePolicy.path(url).matches(Regex("(?i)/(?:api|auth|oauth|session|sessions|register|signup|sign_up|signout|sign_out|password|settings|profile|favorites|favourites|bookmarks|my|me|ajax|captcha|verify)(?:/.*)?"))) return null
            val query = uri.rawQuery.orEmpty().split('&').filter { it.isNotBlank() }
            fun key(part: String) = URLDecoder.decode(part.substringBefore('='), "UTF-8").lowercase()
            if (query.any { key(it) in setOf("token","access_token","auth_token","password","session","session_id","cookie","csrf","signature","code_verifier") }) return null
            val criteria = query.filterNot { key(it) == "page" }
            "https://" + uri.rawAuthority + uri.rawPath.orEmpty().ifEmpty { "/" } +
                if (criteria.isEmpty()) "" else "?" + criteria.joinToString("&")
        }.getOrNull()

        fun restore(url: String?, label: String?): DefaultFilter? =
            url?.let(::normalize)?.let { DefaultFilter(it, label?.take(200)?.ifBlank { "已保存的筛选" } ?: "已保存的筛选") }

        fun fromPage(page: CatalogPageState): DefaultFilter? {
            val snapshot = page.snapshot ?: return null
            if (page.loading || page.stale || page.error != null || page.rendererGone ||
                snapshot.url != page.url || snapshot.blocked || snapshot.listing == null) return null
            val target = normalize(page.url) ?: return null
            val currentTab = snapshot.home?.tabs?.firstOrNull { it.selected }?.title?.let(::homeOptionLabel)
            val criteria = CategoryRepository.groups(snapshot).flatMap { group ->
                group.links.filter { it.selected && !it.disabled }.map { it.title }
            }.distinct()
            val label = (listOfNotNull(currentTab) + criteria).distinct().joinToString(" · ")
                .ifBlank { if (isHomeList(target)) "首页列表" else "当前分类结果" }.take(200)
            return DefaultFilter(target,label)
        }

        fun homeRoute(saved: DefaultFilter?): String = saved?.url?.let(::normalize) ?: SITE

        // Only a retained in-process ViewModel signifies a configuration recreation.
        // A cold process/task restoration must not override the explicitly saved filter.
        fun startupRoute(incoming: String?, restored: String?, saved: DefaultFilter?, retained: Boolean = false): String =
            incoming?.takeIf(::valid) ?: (if (retained) restored?.takeIf(::valid) else null)
                ?: saved?.url?.let(::normalize) ?: restored?.takeIf(::valid) ?: SITE

        fun sameDestination(first: String, second: String): Boolean {
            val a = normalize(first) ?: return false
            val b = normalize(second) ?: return false
            return a == b
        }
    }
}
