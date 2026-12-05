package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class CategoryRenderTest {
    private val group = FilterGroup("A",(1..2001).map { FilterLink("option $it","https://javdb.com/tags?t=$it",false) },
        listOf("Root","A"))
    @Test fun expandedOptionsAreIndividualRowsAndCollapsedChildrenAreAbsent() {
        val roots = categoryTree(listOf(group)) { it.categoryPath() }
        val closed = filterRenderItems(roots,emptyList()) { false }
        assertEquals(1,closed.size)
        val rootOnly = filterRenderItems(roots,emptyList()) { it.title == "Root" }
        assertEquals(2,rootOnly.size)
        val expanded = filterRenderItems(roots,emptyList()) { true }
        val rows = expanded.filterIsInstance<FilterRenderItem.Options>()
        assertEquals(1001,rows.size)
        assertTrue(rows.all { it.links.size in 1..2 })
        assertEquals(2001,rows.sumOf { it.links.size })
        assertEquals(expanded.size,expanded.map { it.key }.toSet().size)
    }
    @Test fun routeResolutionPreservesDetailContextAndCategoryChooser() {
        val card = MovieCard("https://javdb.com/v/example","title","code","")
        val detail = resolveNativeRoute(card.url,PageTab.RANK,false,card,null,true)
        assertEquals(PageTab.RANK,detail.tab)
        assertEquals(card,detail.selected)
        assertTrue(resolveNativeRoute("https://javdb.com/tags",PageTab.HOME,false,null,null,true).showDirectory)
        assertFalse(resolveNativeRoute("https://javdb.com/tags?t=1",PageTab.LIST,true,null,null,true).showDirectory)
        assertEquals(PageTab.RANK,resolveNativeRoute("https://javdb.com/rankings",PageTab.LIST,true,null,null,true).tab)
    }
}
