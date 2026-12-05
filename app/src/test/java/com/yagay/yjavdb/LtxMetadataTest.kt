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
    @Test fun evidencePreservesLtxBeforeDedup() {
        val result = WorkEvidence.from(listOf(Magnet(uri, "LTX", ""), Magnet(uri, "other", "2 GB")))
        assertEquals(setOf(hash), result.ltx)
        assertEquals(setOf(hash), result.hashes)
        assertNull(workKey("https://example.org/v/test"))
    }
}
