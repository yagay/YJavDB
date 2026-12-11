package com.yagay.yjavdb

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver

/** Saved presentation state; transient sheets and editable addresses never survive recreation. */
internal class CatalogUiState(initialTab: PageTab = PageTab.HOME, initialDirectory: Boolean = true,
    initialSearch: String = "", initialWebMode: Boolean = false, initialWebDetail: Boolean = false) {
    val tab = mutableStateOf(initialTab)
    val showDirectory = mutableStateOf(initialDirectory)
    val search = mutableStateOf(initialSearch)
    val selected = mutableStateOf<MovieCard?>(null)
    // After recreation the native detail selection is not yet hydrated. Restore the
    // visible website as full web mode instead of leaving a detail-only flag orphaned.
    val webMode = mutableStateOf(initialWebMode || initialWebDetail)
    val webDetail = mutableStateOf(false)
    val webAddress = mutableStateOf("")
    val showSiteMenu = mutableStateOf(false)
    val showFilters = mutableStateOf(false)
    val filterHost = mutableStateOf<PageTab?>(null)
    val showMagnets = mutableStateOf(false)
    private var route: String? = null

    fun applyRoute(decision: NativeRouteDecision) {
        selected.value = decision.selected
        tab.value = decision.tab
        showDirectory.value = decision.showDirectory
    }
    fun enterNative(keepFilterHost: Boolean = false) {
        if (!keepFilterHost) filterHost.value = null
        webMode.value = false
        webDetail.value = false
        showFilters.value = false
        showSiteMenu.value = false
        showMagnets.value = false
    }
    fun enterWebsite(url: String) {
        filterHost.value = null
        webMode.value = true
        webAddress.value = url
        showFilters.value = false
        showSiteMenu.value = false
        showMagnets.value = false
    }
    fun selectTab(value: PageTab) {
        enterNative()
        selected.value = null
        tab.value = value
    }
    fun onRouteChanged(url: String, keepFilters: Boolean = false) {
        if (route != url) {
            showMagnets.value = false
            if (!keepFilters && route != null && SitePolicy.path(route.orEmpty()) != SitePolicy.path(url)) showFilters.value = false
            route = url
        }
        webAddress.value = url
    }
    companion object {
        val Saver = listSaver<CatalogUiState, String>(
            save = { listOf(it.tab.value.name, it.showDirectory.value.toString(), it.search.value.take(500),
                it.webMode.value.toString(), it.webDetail.value.toString()) },
            restore = { values -> CatalogUiState(
                runCatching { PageTab.valueOf(values[0]) }.getOrDefault(PageTab.HOME),
                values.getOrNull(1)?.toBoolean() ?: true, values.getOrNull(2).orEmpty(),
                values.getOrNull(3)?.toBoolean() ?: false, values.getOrNull(4)?.toBoolean() ?: false) }
        )
    }
}
