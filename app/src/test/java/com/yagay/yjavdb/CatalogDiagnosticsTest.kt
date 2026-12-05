package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogDiagnosticsTest {
    @Test fun historyIsBoundedWhileSummaryCountsAllEvents() {
        val diagnostics = CatalogDiagnostics()
        repeat(250) { diagnostics.event("parse_timeout", "ms" to it) }
        diagnostics.event("image_failed")
        val events = diagnostics.export()
        assertEquals(200, events.length())
        assertEquals("image_failed", events.getJSONObject(199).getString("event"))
        assertEquals(250, diagnostics.summary().getInt("parse_timeout"))
        assertEquals(1, diagnostics.summary().getInt("image_failed"))
    }
}
