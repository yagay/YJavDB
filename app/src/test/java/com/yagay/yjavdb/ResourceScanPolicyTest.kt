package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.Channel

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
    @Test fun viewportChangesDoNotCancelTheInFlightItem() = runBlocking {
        withTimeout(5_000) {
            val viewport = Channel<List<String>>(Channel.UNLIMITED)
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val observed = mutableListOf<String>()
            val worker = launch {
                viewport.receiveAsFlow().conflate().collect { urls ->
                    if (urls == listOf("a")) {
                        started.complete(Unit)
                        finish.await()
                        observed += "a completed"
                    } else observed += urls
                }
            }
            viewport.send(listOf("a"))
            started.await()
            viewport.send(emptyList())
            viewport.send(listOf("b"))
            yield()
            finish.complete(Unit)
            viewport.close()
            worker.join()
            assertEquals(listOf("a completed","b"),observed)
        }
    }
}
