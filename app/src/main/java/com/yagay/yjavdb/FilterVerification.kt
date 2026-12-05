package com.yagay.yjavdb

internal data class FilterOutcome(val destinationMatches: Boolean, val selectionChanged: Boolean,
    val resultsChanged: Boolean, val selectedCount: Int)

internal fun verifyFilter(before: PageSnapshot?, after: PageSnapshot, target: String): FilterOutcome {
    val beforeSelected = CategoryRepository.groups(before).flatMap { group ->
        group.links.filter { it.selected }.map { group.id to it.id }
    }.toSet()
    val afterSelected = CategoryRepository.groups(after).flatMap { group ->
        group.links.filter { it.selected }.map { group.id to it.id }
    }.toSet()
    val beforeCards = before?.listing?.cards.orEmpty().map { it.url }
    val afterCards = after.listing?.cards.orEmpty().map { it.url }
    return FilterOutcome(after.url == target, beforeSelected != afterSelected,
        beforeCards != afterCards, afterSelected.size)
}
