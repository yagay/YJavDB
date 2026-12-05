package com.yagay.yjavdb

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.content.Context

internal data class CatalogPageState(
    val url: String = SITE, val loading: Boolean = true,
    val canGoBack: Boolean = false, val canGoForward: Boolean = false,
    val snapshot: PageSnapshot? = null, val error: String? = null,
    val navigation: SiteNavigation? = null, val rendererGone: Boolean = false
) {
    val pageStatus: String get() = error ?: snapshot?.status ?: "正在加载网页"
    val detailStatus: String get() = error ?: snapshot?.let {
        if (it.usable()) "影片资料已读取" else it.status
    } ?: "正在读取详情"
}

/** Route-scoped immutable UI state, with a short-lived bounded snapshot cache. */
internal class CatalogPageModel : ViewModel() {
    private data class Cached(val value: PageSnapshot, val at: Long)
    private val cache = PageCache<Cached>(24)
    private val mutable = MutableStateFlow(CatalogPageState())
    val state = mutable.asStateFlow()
    private var mode = false
    private var navigationLoaded = false
    fun initialize(context: Context, mobile: Boolean) {
        if (navigationLoaded) return
        navigationLoaded = true
        mode = mobile
        val prefs = context.getSharedPreferences("navigation_cache", Context.MODE_PRIVATE)
        val nav = runCatching { prefs.getString("sections_v4", null)?.let(SiteNavigation::parse) }.getOrNull()
        mutable.value = mutable.value.copy(navigation = nav)
    }
    fun start(url: String, mobile: Boolean) {
        mode = mobile
        val cached = cache[key(url)]?.takeIf { System.currentTimeMillis() - it.at in 0..300_000 }?.value
        mutable.value = mutable.value.copy(url = url, loading = true, error = null, snapshot = cached, rendererGone = false)
    }
    fun finish(url: String, back: Boolean, forward: Boolean) {
        if (mutable.value.url != url) start(url, mode)
        mutable.value = mutable.value.copy(loading = false, canGoBack = back, canGoForward = forward)
    }
    fun history(back: Boolean, forward: Boolean) {
        mutable.value = mutable.value.copy(canGoBack = back, canGoForward = forward)
    }
    fun fail(url: String, error: String, rendererGone: Boolean = false) {
        if (mutable.value.url == url) {
            cache.remove(key(url))
            mutable.value = mutable.value.copy(loading = false, error = error, snapshot = null, rendererGone = rendererGone)
        }
    }
    fun accept(value: PageSnapshot) {
        val current = mutable.value
        if (current.url != value.url || current.loading || current.error != null) return
        val navigation = value.navigation?.takeIf { it.links.isNotEmpty() || it.menu.isNotEmpty() || it.categories.isNotEmpty() }
        val merged = navigation?.let { current.navigation?.merge(it) ?: it } ?: current.navigation
        if (value.blocked) cache.remove(key(value.url))
        else if (value.usable()) cache.put(key(value.url), Cached(value.copy(elapsedMs = 0), System.currentTimeMillis()))
        // Timing is diagnostic-only; equal DOM content should not recompose the UI.
        mutable.value = current.copy(snapshot = value.copy(elapsedMs = 0), navigation = merged)
    }
    fun clear(clearNavigation: Boolean = false) {
        cache.clear()
        mutable.value = mutable.value.copy(snapshot = null, navigation = if (clearNavigation) null else mutable.value.navigation)
    }
    private fun key(url: String) = "$mode|$url"
}
