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
    @Test fun exactMagnetRowsNeverInheritOtherRowsOwnership() {
        val other = "a".repeat(40)
        val ltx = "b".repeat(40)
        val url = "https://javdb.com/v/example"
        val rows = listOf(
            Magnet("magnet:?xt=urn:btih:$hash", "ordinary", "", url),
            Magnet("magnet:?xt=urn:btih:$other", "ordinary", "", url),
            Magnet("magnet:?xt=urn:btih:$ltx", "file-LTX", "", url))
        val state = ResourceState(mapOf("/v/example" to WorkEvidence(setOf(hash,other,ltx))),
            ownedEvidence=mapOf(hash to setOf("downloaded"),ltx to setOf("saved")))
        assertTrue(state.flags(url).owned)
        assertEquals(ResourceFlags(owned=true),state.flags(rows[0]))
        assertEquals(ResourceFlags(),state.flags(rows[1]))
        assertEquals(ResourceFlags(ltx=true,owned=true),state.flags(rows[2]))
        assertEquals(2,state.ownedCount(rows+rows[0]))
        val grouped=state.detailMagnets(rows)
        assertEquals(listOf(rows[2]),grouped.primary)
        assertEquals(1,state.ownedCount(grouped.additional))
        assertEquals(0,state.copy(ownershipEnabled=false).ownedCount(rows))
    }
    @Test fun unknownAndFutureEvidenceIsNotAccepted() {
        val snapshot = Y115Snapshot(syncedAt=now,live=true,
            historyEntries=mapOf(hash to mapOf("downloaded" to now+1)))
        assertFalse(snapshot.owns(hash,now))
        assertTrue(snapshot.confirmedLocations(hash,now).isEmpty())
        assertTrue(snapshot.confirmedLocations("other",now).isEmpty())
    }
    @Test fun historicalOwnershipDoesNotImplyFreshLocation() {
        val snapshot = Y115Snapshot(syncedAt=now,live=true,
            historyEntries=mapOf(hash to mapOf("downloaded" to 1L)))
        assertTrue(snapshot.owns(hash,now))
        assertFalse(snapshot.hasFreshLocation(hash,now))
        val fresh=snapshot.copy(entries=mapOf(hash to mapOf("saved" to now)))
        assertTrue(fresh.hasFreshLocation(hash,now))
        assertFalse(fresh.copy(live=false).hasFreshLocation(hash,now))
        assertFalse(fresh.copy(allowedLocations=setOf("temp")).hasFreshLocation(hash,now))
    }
}
