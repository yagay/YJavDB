package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class ResourceScanPolicyTest {
    @Test fun duplicateAndExternalDestinationsAreExcluded() {
        val urls = listOf("https://javdb.com/v/a","https://javdb.com/video/a","https://example.com/v/b",
            "https://javdb.com/tags") + (1..30).map { "https://javdb.com/v/item$it" }
        val result = ResourceScanPolicy.candidates(urls)
        assertEquals(12,result.size)
        assertEquals("https://javdb.com/v/a",result.first())
        assertFalse(result.contains("https://javdb.com/video/a"))
        assertFalse(result.any { it.contains("example.com") })
    }
    @Test fun cacheExpiresAndFutureClockDoesNotCountAsFresh() {
        val now = 100_000_000L
        assertTrue(ResourceScanPolicy.fresh(now-1000,now,24))
        assertFalse(ResourceScanPolicy.fresh(now-24*3_600_000L,now,24))
        assertFalse(ResourceScanPolicy.fresh(now+1000,now,24))
        assertFalse(ResourceScanPolicy.fresh(0,now,24))
    }
}
