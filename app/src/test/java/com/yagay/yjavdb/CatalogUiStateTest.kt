package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class CatalogUiStateTest {
    @Test fun nativeTransitionClosesTransientSheets() {
        val ui = CatalogUiState()
        ui.showFilters.value = true
        ui.showSiteMenu.value = true
        ui.showMagnets.value = true
        ui.enterWebsite("https://javdb.com/")
        assertTrue(ui.webMode.value)
        assertFalse(ui.showFilters.value)
        assertFalse(ui.showMagnets.value)
        ui.selectTab(PageTab.SAVED)
        assertFalse(ui.webMode.value)
        assertEquals(PageTab.SAVED, ui.tab.value)
    }
    @Test fun routeChangeClosesStaleResourceSheetButKeepsSameCategoryFilter() {
        val ui = CatalogUiState()
        ui.onRouteChanged("https://javdb.com/tags")
        ui.showFilters.value = true
        ui.showMagnets.value = true
        ui.onRouteChanged("https://javdb.com/tags?t=1")
        assertTrue(ui.showFilters.value)
        assertFalse(ui.showMagnets.value)
        ui.onRouteChanged("https://javdb.com/rankings")
        assertFalse(ui.showFilters.value)
    }
    @Test fun restoredDetailWebModeDoesNotDependOnMissingSelection() {
        val ui = CatalogUiState(initialWebDetail = true)
        assertTrue(ui.webMode.value)
        assertFalse(ui.webDetail.value)
        assertNull(ui.selected.value)
    }
}
