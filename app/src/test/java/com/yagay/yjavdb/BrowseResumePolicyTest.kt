package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class BrowseResumePolicyTest {
    private val saved = DefaultFilter("https://javdb.com/tags?t=1","默认")
    private val last = "https://javdb.com/tags?t=1&page=7"
    @Test fun resumeKeepsExactPaginationAndCombinedFilters() {
        assertEquals(last,BrowseResumePolicy.startup(null,SITE,saved,false,true,last))
        assertEquals(last,BrowseResumePolicy.route(last+"#top"))
        assertEquals(saved.url,BrowseResumePolicy.startup(null,null,saved,false,false,last))
        assertEquals(saved.url,BrowseResumePolicy.startup(null,null,saved,false,true,null))
    }
    @Test fun explicitLinksAndConfigurationRestoreWin() {
        val detail = "https://javdb.com/v/example"
        assertEquals(detail,BrowseResumePolicy.startup(detail,null,saved,false,true,last))
        assertEquals(detail,BrowseResumePolicy.startup(null,detail,saved,true,true,last))
        assertEquals(last,BrowseResumePolicy.startup(null,detail,saved,false,true,last))
    }
    @Test fun nonCatalogueAndUnsafeRoutesAreNotSaved() {
        for (url in listOf("https://javdb.com/v/example","https://javdb.com/login",
            "https://example.org/tags","https://javdb.com/tags?token=secret"))
            assertNull(BrowseResumePolicy.route(url))
    }
}
