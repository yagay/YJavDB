package com.yagay.javcatalog

import org.junit.Assert.*
import org.junit.Test

class SiteNavigationTest {
    @Test fun mergePreservesAllAndSeparateGroups() {
        val items = (0..99).map { SiteLink("Category $it", "https://javdb.com/catalog?tag=$it", listOf("Parent", "Child")) }
        val first = SiteNavigation("https://javdb.com/", items)
        val extra = items[0].copy(group = listOf("Other"))
        val next = SiteNavigation("https://javdb.com/catalog", listOf(items[0].copy(title = "Updated"), extra))
        val merged = first.merge(next)
        assertEquals(101, merged.links.size)
        assertEquals("Updated", merged.links.first().title)
        assertEquals(2, merged.links.count { it.url == extra.url })
        assertEquals(101, merged.merge(SiteNavigation("", emptyList())).links.size)
        assertEquals(100, merged.matching("Parent Child").size)
        assertEquals(1, merged.matching("Updated").size)
    }

    @Test fun rejectsUnsafeUrls() {
        assertTrue(SiteNavigation.allowed("https://javdb.com/catalog?tag=1"))
        assertTrue(SiteNavigation.allowed("https://sub.javdb.com/catalog"))
        assertFalse(SiteNavigation.allowed("http://javdb.com/"))
        assertFalse(SiteNavigation.allowed("https://javdb.com.evil.example/"))
        assertFalse(SiteNavigation.allowed("https://user@javdb.com/"))
    }
}
