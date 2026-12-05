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
    @Test fun latestViewportWinsWithoutOldOwnerClearingIt() {
        val queue = ResourceViewportQueue()
        val first = Any()
        val second = Any()
        val a = "https://javdb.com/v/a"
        val b = "https://javdb.com/v/b"
        queue.submit(first,"agent",listOf(a,a))
        val request = queue.state.value!!
        assertEquals(listOf(a),request.urls)
        queue.submit(second,"agent",listOf(b))
        queue.detach(first)
        assertFalse(queue.contains(request,a))
        assertEquals(listOf(b),queue.state.value?.urls)
    }
    @Test fun manualViewportCanOnlyShrinkUntilAnotherExplicitRequest() {
        val queue = ResourceViewportQueue()
        val owner = Any()
        val a = "https://javdb.com/v/a"
        val b = "https://javdb.com/v/b"
        queue.submit(owner,"agent",listOf(a),manual=true)
        val revision = queue.state.value!!.revision
        queue.restrict(owner,listOf(a,b))
        assertEquals(listOf(a),queue.state.value?.urls)
        queue.restrict(owner,listOf(b))
        assertTrue(queue.state.value!!.urls.isEmpty())
        queue.submit(owner,"agent",listOf(b),manual=true)
        assertTrue(queue.state.value!!.revision > revision)
    }
    @Test fun permanentConfirmedEvidenceSurvivesObservationPruning() {
        val now = 2_000_000_000L
        val permanent = ResourceScanSettings.PERMANENT
        assertTrue(ResourceScanPolicy.observationFresh(true,null,now,permanent,24))
        assertFalse(ResourceScanPolicy.observationFresh(true,null,now,24,24))
        assertFalse(ResourceScanPolicy.observationFresh(false,null,now,permanent,24))
        val old = ResourceObservation(now-48*3_600_000L,false)
        assertFalse(ResourceScanPolicy.observationFresh(false,old,now,permanent,24))
        assertFalse(old.fresh(now,permanent,permanent))
    }
    @Test fun detailOnlyOverridesListModeWithoutChangingPreviousChoice() {
        val original = ResourceScanSettings(mode = ResourceScanMode.MANUAL)
        assertTrue(original.listEnabled)
        val detail = original.copy(detailOnly = true)
        assertFalse(detail.listEnabled)
        assertEquals(ResourceScanMode.MANUAL,detail.mode)
        assertTrue(detail.copy(detailOnly = false).listEnabled)
        assertFalse(ResourceScanSettings(mode=ResourceScanMode.CACHE).listEnabled)
    }
}
