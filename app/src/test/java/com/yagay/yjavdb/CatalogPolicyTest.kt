package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class CatalogPolicyTest {
    @Test fun pageKindsAndUrlBoundaries() {
        assertEquals(PageKind.HOME, SitePolicy.kind("https://javdb.com/censored?page=2"))
        assertEquals(PageKind.DETAIL, SitePolicy.kind("https://javdb.com/v/abc"))
        assertEquals(PageKind.DIRECTORY, SitePolicy.kind("https://javdb.com/actors/abc"))
        assertEquals(PageKind.ACCOUNT, SitePolicy.kind("https://javdb.com/login"))
        assertFalse(valid("https://javdb.com.evil.example/v/abc"))
        assertFalse(valid("https://javdb.com:444/v/abc"))
        assertFalse(valid("https://user@javdb.com/v/abc"))
    }
    @Test fun supplementaryHomeControlsRemainSelectable() {
        val source = "https://javdb.com/"
        val target = source + "?sort=recent"
        val options = HomeOptions(source, emptyList(), emptyList(),
            listOf(HomeOption("排序", target, false)), 0)
        val groups = homeFilterGroups(options, null)
        assertTrue(SitePolicy.filterAllowed(source, target, groups))
        assertFalse(SitePolicy.filterAllowed(source, "https://javdb.com/actors", groups))
        assertFalse(SitePolicy.filterAllowed("https://javdb.com/tags", target, groups))
    }
    @Test fun mirrorLocationAndFreshness() {
        val now = 100000000L
        val hash = "0123456789abcdef0123456789abcdef01234567"
        val snapshot = Y115Snapshot("token", mapOf(hash to mapOf("saved" to now, "played" to now-1)), now, true)
        assertTrue(snapshot.copy(allowedLocations = setOf("played")).owns(hash,now))
        assertFalse(snapshot.copy(allowedLocations = setOf("temp")).owns(hash,now))
        assertFalse(snapshot.copy(live = false).owns(hash,now))
        assertFalse(snapshot.owns(hash,now + Y115Mirror.MAX_AGE + 1))
    }
    @Test fun oldRouteSnapshotCannotOverwriteNewRoute() {
        val model = CatalogPageModel()
        val first = "https://javdb.com/v/a"
        val second = "https://javdb.com/v/b"
        model.start(first,false)
        model.finish(first,false,false)
        model.start(second,false)
        model.finish(second,false,false)
        model.accept(PageSnapshot(first,PageKind.DETAIL,status="old"))
        assertEquals(second,model.state.value.url)
        assertNull(model.state.value.snapshot)
    }
}
