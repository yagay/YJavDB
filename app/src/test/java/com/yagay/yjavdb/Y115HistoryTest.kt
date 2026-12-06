package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class Y115HistoryTest {
    private val now = 200_000_000L
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    @Test fun oldConfirmedDownloadMatchesWithoutLiveFile() {
        val snapshot = Y115Snapshot(syncedAt=now,live=true,
            historyEntries=mapOf(hash to mapOf("downloaded" to 1L)))
        assertTrue(snapshot.owns(hash,now))
        assertEquals(setOf("downloaded"),snapshot.confirmedLocations(hash,now))
        assertFalse(snapshot.copy(allowedLocations=setOf("saved")).owns(hash,now))
        assertFalse(snapshot.copy(live=false).owns(hash,now))
    }
    @Test fun historicalAndLiveEvidenceAreIndependent() {
        val snapshot = Y115Snapshot(syncedAt=now,live=true,
            entries=mapOf(hash to mapOf("temp" to 1L,"saved" to now)),
            historyEntries=mapOf(hash to mapOf("downloaded" to 1L,"played" to 2L)))
        assertEquals(setOf("downloaded","played","saved"),snapshot.confirmedLocations(hash,now))
        assertEquals(Y115Snapshot.Match.OBSERVATION_EXPIRED,snapshot.copy(allowedLocations=setOf("temp")).match(hash,now))
        assertEquals(Y115IndexCounts(1,1,0,1,now,1,1,1),Y115IndexCounts.from(snapshot))
    }
    @Test fun offlinePermanentMatchStillMarksCachedWork() {
        val work = "/v/example"
        val state = ResourceState(mapOf(work to WorkEvidence(setOf(hash))),Y115Snapshot(),
            mapOf(hash to setOf("downloaded")))
        assertTrue(state.flags("https://javdb.com/v/example").owned)
        assertFalse(state.copy(mirror=Y115Snapshot(allowedLocations=setOf("saved"))).flags("https://javdb.com/v/example").owned)
        assertFalse(state.copy(ownershipEnabled=false).flags("https://javdb.com/v/example").owned)
    }
    @Test fun unknownAndFutureEvidenceIsNotAccepted() {
        val snapshot = Y115Snapshot(syncedAt=now,live=true,
            historyEntries=mapOf(hash to mapOf("downloaded" to now+1)))
        assertFalse(snapshot.owns(hash,now))
        assertTrue(snapshot.confirmedLocations(hash,now).isEmpty())
        assertTrue(snapshot.confirmedLocations("other",now).isEmpty())
    }
}
