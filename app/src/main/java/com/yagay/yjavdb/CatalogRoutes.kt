package com.yagay.yjavdb

import java.net.URI

internal data class NativeRouteDecision(val tab: PageTab, val showDirectory: Boolean, val selected: MovieCard?)

/** Pure navigation mapping: does not query WebView or mutate Compose state. */
internal fun resolveNativeRoute(url: String, tab: PageTab, showDirectory: Boolean, selected: MovieCard?,
    details: MovieDetails?, resetDirectory: Boolean): NativeRouteDecision {
    if (!valid(url)) return NativeRouteDecision(tab, showDirectory, selected)
    val path = SitePolicy.path(url)
    if (sameMoviePage(url, url)) {
        val info = details?.takeIf { sameMoviePage(it.url,url) }
        val current = selected?.takeIf { sameMoviePage(it.url,url) }
        return NativeRouteDecision(tab,showDirectory,current ?: MovieCard(url,info?.title ?: "影片详情",
            info?.code.orEmpty(),info?.cover.orEmpty()))
    }
    val destination = when {
        isHomeList(url) -> PageTab.HOME
        path == "/rankings" || path.startsWith("/rankings/") -> PageTab.RANK
        tab == PageTab.SEARCH && path == "/search" -> PageTab.SEARCH
        else -> PageTab.LIST
    }
    val noQuery = runCatching { URI(url).rawQuery.isNullOrEmpty() }.getOrDefault(false)
    val directory = path == "/tags" &&
        ((resetDirectory && noQuery) || (!resetDirectory && tab == PageTab.LIST && showDirectory))
    return NativeRouteDecision(destination,directory,null)
}
