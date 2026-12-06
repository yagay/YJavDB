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
    @Test fun evidencePreservesLtxBeforeDedup() {
        val result = WorkEvidence.from(listOf(Magnet(uri, "LTX", ""), Magnet(uri, "other", "2 GB")))
        assertEquals(setOf(hash), result.ltx)
        assertEquals(setOf(hash), result.hashes)
        assertNull(workKey("https://example.org/v/test"))
    }
}
