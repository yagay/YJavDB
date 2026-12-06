package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class LtxMetadataTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val uri = "magnet:?xt=urn:btih:$hash"
    @Test fun onlyExplicitMagnetTokens() {
        assertTrue(LtxMetadata.qualified(Magnet(uri, "sample-LTX2.mkv", "")))
        assertTrue(LtxMetadata.qualified(Magnet(uri + "&dn=sample%20LTX", "sample", "")))
        assertFalse(LtxMetadata.qualified(Magnet("ed2k://file/LTX", "LTX", "")))
        assertFalse(LtxMetadata.qualified(Magnet(uri + "&tr=https://example.org/LTX", "sample", "")))
        assertFalse(LtxMetadata.qualified(Magnet(uri, "ALTXABC", "")))
    }
    @Test fun nameAndHistoricalLtxAreStablePriority() {
        val other = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val third = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        val fourth = "cccccccccccccccccccccccccccccccccccccccc"
        val url = "https://javdb.com/v/example"
        val rows = listOf(Magnet("magnet:?xt=urn:btih:$third","ordinary 1","",url),
            Magnet(uri,"ordinary label","",url,"Sample-LTX.mkv"),
            Magnet("magnet:?xt=urn:btih:$fourth","ordinary 2","",url),
            Magnet("magnet:?xt=urn:btih:$other","ordinary label","",url))
        val state = ResourceState(mapOf("/v/example" to WorkEvidence(setOf(other),setOf(other))))
        assertTrue(LtxMetadata.qualified(rows[1]))
        assertEquals(listOf(rows[1],rows[3],rows[0],rows[2]),state.prioritize(rows,true))
        assertEquals(rows,state.prioritize(rows,false))
    }
    @Test fun detailShowsAllLtxOrOneAndAppendsRemainingRows() {
        fun row(index: Int, name: String): Magnet =
            Magnet("magnet:?xt=urn:btih:" + index.toString(16).padStart(40,'0'), name, "")
        val rows = (1..6).map { row(it, "file-" + it) }
        val state = ResourceState()
        val ordinary = state.detailMagnets(rows)
        assertEquals(rows.take(1),ordinary.visible(false))
        assertEquals(rows.drop(1),ordinary.additional)
        assertEquals(6,ordinary.count)
        assertEquals(rows,ordinary.visible(true))
        assertEquals(0,state.detailMagnets(emptyList()).count)
        assertTrue(state.detailMagnets(rows.take(1)).additional.isEmpty())
        assertEquals(rows.take(1),state.detailMagnets(rows.take(2)).primary)
        assertEquals(rows.drop(1).take(1),state.detailMagnets(rows.take(2)).additional)
        val historicalHash = MagnetTools.hash(rows[4].uri)!!
        val marked = rows.toMutableList().apply { this[1] = this[1].copy(name = "file-LTX") }
        val cached = ResourceState(mapOf("/v/test" to WorkEvidence(setOf(historicalHash),setOf(historicalHash))))
        val grouped = cached.detailMagnets(marked)
        assertEquals(listOf(marked[1],marked[4]),grouped.visible(false))
        assertEquals(listOf(marked[1],marked[4],marked[0],marked[2],marked[3],marked[5]),grouped.visible(true))
        assertEquals(marked.size,grouped.count)
        assertTrue(cached.detailMagnets(listOf(marked[1],marked[4])).additional.isEmpty())
    }
    @Test fun evidencePreservesLtxBeforeDedup() {
        val result = WorkEvidence.from(listOf(Magnet(uri, "LTX", ""), Magnet(uri, "other", "2 GB")))
        assertEquals(setOf(hash), result.ltx)
        assertEquals(setOf(hash), result.hashes)
        assertNull(workKey("https://example.org/v/test"))
    }
}
