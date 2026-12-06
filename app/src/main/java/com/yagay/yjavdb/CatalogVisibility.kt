package com.yagay.yjavdb

/** Local catalogue filters are independent of card appearance and website queries. */
internal data class CatalogVisibility(
    val hideVisited: Boolean = false,
    val visitedWorks: Set<String> = emptySet(),
    val hideOwned: Boolean = false,
    val resources: ResourceState = ResourceState()
) {
    fun hides(url: String): Boolean {
        val key = workKey(url) ?: return false
        return (hideVisited && key in visitedWorks) || (hideOwned && resources.flags(url).owned)
    }
    fun cards(items: List<MovieCard>): List<MovieCard> =
        items.filter { valid(it.url) && !hides(it.url) }
}
