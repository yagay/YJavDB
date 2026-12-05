package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class ResourceDisplayNameTest {
    private val uri = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"
    @Test fun existingEmbeddedNameIsDecodedForDisplay() {
        assertEquals("Sample File.mp4",MagnetTools.displayName(Magnet(uri+"&dn=Sample%20File.mp4","copy","")))
    }
    @Test fun explicitNameSurvivesDeduplicationOfMetadata() {
        val rows = listOf(Magnet(uri,"Sample File.mp4","1 GB"),Magnet(uri,"LTX",""))
        val merged = MagnetTools.deduplicate(rows).single()
        assertEquals("Sample File.mp4",MagnetTools.displayName(merged))
        assertEquals("1 GB",merged.size)
        assertTrue(LtxMetadata.qualified(merged))
    }
    @Test fun genericActionIsNotAName() {
        assertEquals("磁力链接",MagnetTools.displayName(Magnet(uri,"复制","")))
        assertEquals("磁力链接",MagnetTools.displayName(Magnet(uri+"&dn=%ZZ","copy","")))
    }
}
