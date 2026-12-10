package com.yagay.yjavdb
import org.junit.Assert.*
import org.junit.Test
class HistoryFilterTest {
    @Test fun independentlyCombinesBothFlags() {
        val both = ResourceFlags(ltx = true,owned = true)
        val ownedOnly = ResourceFlags(owned = true)
        val ltxOnly = ResourceFlags(ltx = true)
        assertTrue(historyMatches(both,HistoryPresence.YES,HistoryPresence.YES))
        assertFalse(historyMatches(ownedOnly,HistoryPresence.YES,HistoryPresence.YES))
        assertTrue(historyMatches(ownedOnly,HistoryPresence.YES,HistoryPresence.NO))
        assertTrue(historyMatches(ltxOnly,HistoryPresence.NO,HistoryPresence.YES))
        assertTrue(historyMatches(ResourceFlags(),HistoryPresence.NO,HistoryPresence.NO))
        assertTrue(historyMatches(both,HistoryPresence.ANY,HistoryPresence.ANY))
    }
}
