package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class Y115LinkCountsTest {
    @Test fun countsUniqueIndexHashesAndOverlappingLocations() {
        val snapshot = Y115Snapshot(entries = mapOf(
            "a" to mapOf("saved" to 1L, "played" to 1L),
            "b" to mapOf("temp" to 1L)), syncedAt = 2L, live = true)
        assertEquals(Y115IndexCounts(2,1,1,1,2L),Y115IndexCounts.from(snapshot))
    }
    @Test fun countsHistoricalMatchesWithoutDoubleCountingHashes() {
        val works = mapOf("1" to WorkEvidence(setOf("a","b"),setOf("a")),
            "2" to WorkEvidence(setOf("a","c"),setOf("a")),
            "3" to WorkEvidence(setOf("d"),emptySet()))
        val owned = mapOf("a" to setOf("saved","played"), "b" to setOf("temp"),
            "c" to emptySet(), "outside" to setOf("saved"))
        assertEquals(Y115MatchCounts(3,4,2,2,1),Y115MatchCounts.from(works,owned))
        assertEquals(Y115MatchCounts(0,0,0,0,0),Y115MatchCounts.from(emptyMap(),owned))
    }
}
