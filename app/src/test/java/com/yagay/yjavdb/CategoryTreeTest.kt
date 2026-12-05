package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class CategoryTreeTest {
    @Test fun preservesArbitraryDepthAndSameNamesInDifferentParents() {
        val paths = listOf(listOf("A", "B", "C", "D"), listOf("X", "B", "C"), listOf("A"))
        val tree = categoryTree(paths) { it }
        assertEquals(listOf("A", "X"), tree.map { it.title })
        assertEquals(listOf("A"), tree[0].entries.single())
        assertEquals("D", tree[0].children[0].children[0].children[0].title)
        assertEquals(paths.first(), tree[0].children[0].children[0].children[0].entries.single())
        assertTrue(tree[0].children[0].entries.isEmpty())
        assertTrue(tree[1].entries.isEmpty())
        assertNotEquals(tree[0].children[0].id, tree[1].children[0].id)
    }

    @Test fun collapsedNodesDoNotRenderDescendants() {
        val tree = categoryTree(listOf(listOf("A", "B", "C"), listOf("X", "Y"))) { it }
        assertEquals(listOf("A", "X"), visibleCategoryRows(tree, { false }, { false }).map { it.node.title })
        assertEquals(listOf("A", "B", "X"), visibleCategoryRows(tree, { false }, { it.title == "A" }).map { it.node.title })
        assertEquals(listOf(0, 1, 2, 0, 1), visibleCategoryRows(tree, { false }, { true }).map { it.depth })
    }

    @Test fun supportsGroupsWithOptionsAndNestedGroups() {
        val parent = FilterGroup("A", listOf(FilterLink("one", "https://example.com/1", false)), listOf("A"))
        val child = FilterGroup("B", listOf(FilterLink("two", "https://example.com/2", true)), listOf("A", "B"))
        val tree = categoryTree(listOf(parent, child)) { it.categoryPath() }
        assertEquals(parent, tree.single().entries.single())
        assertEquals(child, tree.single().children.single().entries.single())
        assertEquals(1, visibleCategoryRows(tree, { it.entries.isNotEmpty() }, { false }).size)
    }
}
