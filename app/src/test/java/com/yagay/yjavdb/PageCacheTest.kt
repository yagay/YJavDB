package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class PageCacheTest {
    @Test fun exactUrlAndEviction() {
        val cache = PageCache<String>(2)
        cache.put("page?x=1", "first")
        cache.put("page?x=2", "second")
        assertNull(cache["page?x=3"])
        assertEquals("first", cache["page?x=1"])
        cache.put("page?x=3", "third")
        assertNull(cache["page?x=2"])
        assertEquals("first", cache["page?x=1"])
        cache.clear()
        assertNull(cache["page?x=1"])
    }
}
