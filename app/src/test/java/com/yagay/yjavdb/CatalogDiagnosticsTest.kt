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

    @Test fun diskHistorySurvivesNewLoggerAndClear() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val logs = CatalogDiagnostics(context)
        logs.setEnabled(true)
        logs.clear()
        logs.event("page_loaded", "ms" to 12)
        assertEquals(1, logs.persisted().length())
        val restarted = CatalogDiagnostics(context)
        assertEquals("page_loaded", restarted.persisted().getJSONObject(0).getString("event"))
        restarted.setEnabled(false)
        restarted.event("ignored")
        assertEquals(1, restarted.persisted().length())
        restarted.clear()
        assertEquals(0, restarted.persisted().length())
        restarted.setEnabled(true)
    }
    @Test fun repeatedStateIsLoggedOnlyOnChange() {
        val log = CatalogDiagnostics()
        log.changed("sample","item","value" to 1)
        log.changed("sample","item","value" to 1)
        log.changed("sample","item","value" to 2)
        assertEquals(2,log.summary().getInt("sample"))
        log.clear()
        log.changed("sample","item","value" to 2)
        assertEquals(1,log.summary().getInt("sample"))
    }
}
