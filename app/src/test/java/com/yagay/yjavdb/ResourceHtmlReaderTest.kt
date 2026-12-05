package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class ResourceHtmlReaderTest {
    private val url = "https://javdb.com/v/fixture"
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    @Test fun ordinaryDocumentExtractsOnlyValidResourceEvidence() {
        val html = """<html><body><div class="movie-panel-info">Details</div>
            <div class="item"><a href="magnet:?xt=urn:btih:$hash">LTX</a></div>
            <div class="item"><a href="ed2k://file/fixture">LTX</a></div></body></html>"""
        val result = ResourceHtmlParser.parse(html,url) as ResourceReadResult.Success
        assertEquals(1,result.rows.size)
        assertTrue(LtxMetadata.qualified(result.rows.single()))
    }
    @Test fun incompleteAndRestrictedPagesRemainDistinct() {
        assertEquals(ResourceReadResult.NeedsRendering,ResourceHtmlParser.parse("<div class='movie-panel-info'></div>",url))
        assertEquals(ResourceReadResult.Login,ResourceHtmlParser.parse("<input type='password'>",url))
        assertTrue(ResourceHtmlParser.parse("<title>Just a moment</title>",url) is ResourceReadResult.Restricted)
        assertEquals(ResourceReadResult.Retry,ResourceHtmlParser.parse("<div>unknown</div>",url))
    }
    @Test fun nonMatchingObservationUsesIndependentExpiry() {
        val now = 100_000_000L
        val old = now - 7*3_600_000L
        assertTrue(ResourceObservation(old,true).fresh(now,24,6))
        assertFalse(ResourceObservation(old,false).fresh(now,24,6))
        assertTrue(ResourceObservation(old,false).fresh(now,24,24))
    }
    @Test fun mixedRowsDoNotBorrowAnotherLinksLabel() {
        val html = """<div class="movie-panel-info">Details</div>
            <div class="item"><a href="magnet:?xt=urn:btih:$hash">Ordinary</a>
            <a href="ed2k://file/fixture">LTX</a></div>"""
        val result = ResourceHtmlParser.parse(html,url) as ResourceReadResult.Success
        assertEquals(1,result.rows.size)
        assertFalse(LtxMetadata.qualified(result.rows.single()))
    }
    @Test fun retryAfterRespectsServerInterval() {
        assertEquals(90_000L,ResourceHttpReader.retryAfter("90",0))
        assertEquals(60_000L,ResourceHttpReader.retryAfter("Thu, 1 Jan 1970 00:01:00 GMT",0))
        assertEquals(0L,ResourceHttpReader.retryAfter("bad",0))
    }
    @Test fun duplicateRowsRetainExplicitPositiveMetadata() {
        val uri = "magnet:?xt=urn:btih:$hash"
        val rows = listOf(Magnet(uri,"ordinary lengthy description","1 GB"),Magnet(uri,"LTX",""))
        val merged = MagnetTools.deduplicate(rows).single()
        assertTrue(LtxMetadata.qualified(merged))
        assertEquals("1 GB",merged.size)
    }
}
