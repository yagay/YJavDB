package com.yagay.yjavdb

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One foreground owner at a time. Publishing a viewport never starts network I/O.
 * The single worker consumes the newest snapshot; outdated owners cannot clear it. */
internal data class ResourceViewport(val owner: Any, val agent: String, val urls: List<String>,
    val revision: Long, val manual: Boolean)
internal class ResourceViewportQueue {
    private val mutable = MutableStateFlow<ResourceViewport?>(null)
    val state = mutable.asStateFlow()
    private var revision = 0L
    fun submit(owner: Any, agent: String, urls: List<String>, manual: Boolean = false) {
        val normalized = ResourceScanPolicy.candidates(urls)
        val old = mutable.value
        if (!manual && old != null && old.owner === owner && old.agent == agent && old.urls == normalized && !old.manual) return
        mutable.value = ResourceViewport(owner,agent,normalized,++revision,manual)
    }
    fun restrict(owner: Any, urls: List<String>) {
        val old = mutable.value ?: return
        if (old.owner !== owner || !old.manual) return
        val allowed = urls.toHashSet()
        val remaining = old.urls.filter { it in allowed }
        if (remaining != old.urls) mutable.value = old.copy(urls = remaining,revision = ++revision)
    }
    fun detach(owner: Any) {
        if (mutable.value?.owner === owner) mutable.value = null
    }
    fun clear() { mutable.value = null }
    fun contains(request: ResourceViewport, url: String): Boolean {
        val latest = mutable.value ?: return false
        return latest.owner === request.owner && latest.agent == request.agent && url in latest.urls
    }
}
