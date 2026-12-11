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
    private val pages = (1..30).map { Page("https://javdb.com/v/$it", "Item $it", it.toLong(), code = "CODE-$it") }
    private val flags = pages.associate { it.url to ResourceFlags(ltx = it.visitedAt % 2 == 0L, owned = it.visitedAt % 3 == 0L) }

    @Test fun sortingNeverChangesFilterMembership() {
        val filtered = filterHistory(pages,flags,HistoryPresence.NO,HistoryPresence.YES)
        assertTrue(filtered.isNotEmpty())
        for (sort in HistorySort.entries) {
            val result = sortHistory(filtered,flags,sort,123L)
            assertEquals(filtered.size,result.size)
            assertEquals(filtered.toSet(),result.toSet())
        }
    }

    @Test fun seededRandomPreservesRelativeOrderAcrossUpdatesAndFiltering() {
        val first = sortHistory(pages,flags,HistorySort.RANDOM,123L)
        val changed = pages.reversed().map { it.copy(visitedAt = it.visitedAt + 100) }
        assertEquals(first.map { it.url },sortHistory(changed,emptyMap(),HistorySort.RANDOM,123L).map { it.url })
        val subset = pages.filter { it.visitedAt % 2 == 0L }
        assertEquals(first.filter { it in subset },sortHistory(subset,flags,HistorySort.RANDOM,123L))
        assertNotEquals(first,sortHistory(pages,flags,HistorySort.RANDOM,456L))
    }

    @Test fun priorityRandomKeepsLtxFirst() {
        val result = sortHistory(pages,flags,HistorySort.LTX_RANDOM,123L)
        assertTrue(result.take(15).all { flags[it.url]?.ltx == true })
        assertTrue(result.drop(15).none { flags[it.url]?.ltx == true })
    }
    @Test fun recentAndOldestUseVisitTime() {
        assertEquals(pages.reversed(),sortHistory(pages,flags,HistorySort.RECENT,0L))
        assertEquals(pages,sortHistory(pages.reversed(),flags,HistorySort.OLDEST,0L))
    }
}
