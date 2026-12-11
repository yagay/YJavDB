package com.yagay.yjavdb

/** Local catalogue filters are independent of card appearance and website queries. */
internal data class CatalogVisibility(
    val hideVisited: Boolean = false,
    val visitedWorks: Set<String> = emptySet(),
    val hideOwned: Boolean = false,
    val resources: ResourceState = ResourceState(),
    val ltxMode: HistoryPresence = HistoryPresence.ANY,
    val onlyOwned: Boolean = false,
    val onlyVisited: Boolean = false
) {
    val hasFilters: Boolean get() = hideVisited || hideOwned || onlyVisited || onlyOwned || ltxMode != HistoryPresence.ANY
    fun hides(url: String): Boolean {
        val key = workKey(url) ?: return false
        val flags = resources.flags(url)
        val visited = key in visitedWorks
        return (hideVisited && visited) || (onlyVisited && !visited) ||
            (hideOwned && flags.owned) || (onlyOwned && !flags.owned) ||
            !ltxMode.matches(flags.ltx)
    }
    fun cards(items: List<MovieCard>): List<MovieCard> =
        items.filter { valid(it.url) && !hides(it.url) }
}
