package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class DefaultFilterTest {
    @Test fun keepsCombinedCriteriaButDropsPaginationAndFragment() {
        assertEquals("https://javdb.com/tags?t=1&t=2&sort=rating",
            DefaultFilter.normalize("https://javdb.com/tags?t=1&page=5&t=2&sort=rating#top"))
        assertEquals("https://javdb.com/?sort=rating",
            DefaultFilter.normalize("https://javdb.com/?sort=rating&page=2"))
        assertEquals("https://javdb.com/search?q=a%20b",
            DefaultFilter.normalize("https://javdb.com/search?q=a%20b&page=3"))
    }
    @Test fun rejectsNonCatalogueOrSensitiveDestinations() {
        for (url in listOf("https://example.org/tags","https://javdb.com/v/abc",
            "https://javdb.com/login","https://javdb.com/oauth/authorize","https://javdb.com/tags?token=secret"))
            assertNull(url,DefaultFilter.normalize(url))
    }
    @Test fun startupRespectsExplicitLinksAndRestoredRoutes() {
        val saved = DefaultFilter.restore("https://javdb.com/tags?t=1","标签")!!
        assertEquals(saved.url,DefaultFilter.startupRoute(null,null,saved))
        assertEquals("https://javdb.com/v/abc",DefaultFilter.startupRoute("https://javdb.com/v/abc",SITE,saved))
        assertEquals(saved.url,DefaultFilter.startupRoute(null,SITE,saved))
        assertEquals(SITE,DefaultFilter.startupRoute(null,SITE,saved,retained = true))
        assertEquals(saved.url,DefaultFilter.homeRoute(saved))
        assertTrue(DefaultFilter.sameDestination(saved.url + "&page=3",saved.url))
        assertFalse(DefaultFilter.sameDestination(SITE,saved.url))
        assertEquals(SITE,DefaultFilter.homeRoute(null))
        assertEquals(SITE,DefaultFilter.startupRoute(null,null,null))
    }
}
