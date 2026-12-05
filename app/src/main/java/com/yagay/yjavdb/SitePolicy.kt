package com.yagay.yjavdb

import java.net.URI

internal const val SITE = "https://javdb.com/"
internal enum class PageKind { HOME, LIST, DETAIL, DIRECTORY, ACCOUNT, OTHER }
internal object SitePolicy {
    private val homePaths = setOf("", "/censored", "/uncensored", "/western", "/fc2", "/anime")
    fun allowed(url: String): Boolean = runCatching {
        val uri = URI(url)
        val host = uri.host.orEmpty().lowercase()
        uri.scheme.equals("https", true) && uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            (host == "javdb.com" || host.endsWith(".javdb.com"))
    }.getOrDefault(false)
    fun path(url: String): String = runCatching { URI(url).path.orEmpty().trimEnd('/') }.getOrDefault("")
    fun kind(url: String): PageKind {
        if (!allowed(url)) return PageKind.OTHER
        val path = path(url)
        return when {
            path in homePaths -> PageKind.HOME
            path.matches(Regex("/(?:v|video|videos)/[^/]+")) -> PageKind.DETAIL
            path.matches(Regex("/(?:login|logout|sign_in|account|users)(?:/.*)?")) -> PageKind.ACCOUNT
            path.matches(Regex("/(?:actors|makers|directors|series|publishers)(?:/.*)?")) -> PageKind.DIRECTORY
            else -> PageKind.LIST
        }
    }
    fun sameMovie(first: String, second: String): Boolean =
        kind(first) == PageKind.DETAIL && kind(second) == PageKind.DETAIL && path(first) == path(second)
    fun filterAllowed(source: String, target: String, groups: List<FilterGroup>): Boolean {
        if (!allowed(source) || !allowed(target)) return false
        if (path(source) == "/tags" && path(target) != "/tags") return false
        if (path(target).matches(Regex("/(?:actors|makers|directors|series|publishers)(?:/.*)?"))) return false
        return groups.any { group -> group.links.any { !it.disabled && it.url == target } }
    }
}
internal fun valid(url: String) = SitePolicy.allowed(url)
internal fun isHomeList(url: String) = SitePolicy.kind(url) == PageKind.HOME
internal fun sameMoviePage(first: String, second: String) = SitePolicy.sameMovie(first, second)
