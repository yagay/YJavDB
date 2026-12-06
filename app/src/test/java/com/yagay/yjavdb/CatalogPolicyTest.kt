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

    @Test fun blockedPageInvalidatesPreviouslyCachedSnapshot() {
        val model = CatalogPageModel()
        val url = "https://javdb.com/"
        val listing = MovieListing(url, "list", listOf(MovieCard("https://javdb.com/v/a", "a", "", "")), "")
        model.start(url, false)
        model.finish(url, false, false)
        model.accept(PageSnapshot(url, PageKind.HOME, listing = listing))
        model.start(url, false)
        assertNotNull(model.state.value.snapshot)
        model.finish(url, false, false)
        model.accept(PageSnapshot(url, PageKind.HOME, blocked = true))
        model.start(url, false)
        assertNull(model.state.value.snapshot)
    }

    @Test fun failureInvalidatesCachedRoute() {
        val model = CatalogPageModel()
        val url = "https://javdb.com/"
        model.start(url, false)
        model.finish(url, false, false)
        model.accept(PageSnapshot(url, PageKind.HOME, listing = MovieListing(url, "list",
            listOf(MovieCard("https://javdb.com/v/a", "a", "", "")), "")))
        model.start(url, false)
        model.fail(url, "network")
        model.start(url, false)
        assertNull(model.state.value.snapshot)
    }

    @Test fun sameDestinationInDifferentCategoryPathsIsNotDiscarded() {
        val route = "https://javdb.com/"
        val target = route + "?filter=1"
        val existing = FilterGroup("A", listOf(FilterLink("same",target,false)), listOf("Root","A"))
        val home = HomeOptions(route, emptyList(), listOf(HomeOption("same",target,false,1,false,listOf("Root","B"))), emptyList(),0)
        val groups = homeFilterGroups(home, SiteFilters(route,listOf(existing)))
        assertEquals(setOf(listOf("Root","A"),listOf("Root","B")), groups.map { it.categoryPath() }.toSet())
    }

    @Test fun filterVerificationDistinguishesSameSizeFromSameResults() {
        val source = "https://javdb.com/"
        val target = source + "?sort=recent"
        val first = PageSnapshot(source,PageKind.HOME,listing=MovieListing(source,"list",
            listOf(MovieCard("https://javdb.com/v/a","a","","")),""))
        val second = PageSnapshot(target,PageKind.HOME,listing=MovieListing(target,"list",
            listOf(MovieCard("https://javdb.com/v/b","b","","")),""))
        val changed = verifyFilter(first,second,target)
        assertTrue(changed.destinationMatches)
        assertTrue(changed.resultsChanged)
        assertFalse(verifyFilter(first,first,target).destinationMatches)
        assertFalse(verifyFilter(first,first,source).resultsChanged)
    }
    @Test fun transientFailureKeepsOnlyTheSameRoute() {
        val model = CatalogPageModel()
        val url = "https://javdb.com/"
        val original = PageSnapshot(url,PageKind.HOME,listing=MovieListing(url,"list",listOf(MovieCard("https://javdb.com/v/a","a","","")),""))
        model.start(url,false)
        model.finish(url,false,false)
        model.accept(original)
        model.start(url,false)
        model.fail(url,"temporary",retainSnapshot=true)
        assertTrue(model.state.value.stale)
        assertEquals(original,model.state.value.snapshot)
        model.start(url+"?page=2",false)
        model.fail(url+"?page=2","temporary",retainSnapshot=true)
        assertNull(model.state.value.snapshot)
    }
    @Test fun historicalOwnershipSurvivesOfflineAndRespectsLocationSettings() {
        val now = 100000000L
        val hash = "0123456789abcdef0123456789abcdef01234567"
        val url = "https://javdb.com/v/sample"
        val mirror = Y115Snapshot("token", mapOf(hash to mapOf("saved" to now,"played" to 1L)),now,true)
        assertEquals(setOf("saved"),mirror.confirmedLocations(hash,now+Y115Mirror.MAX_AGE-1))
        assertTrue(mirror.copy(live=false).confirmedLocations(hash,now).isEmpty())
        val state = ResourceState(mapOf("/v/sample" to WorkEvidence(setOf(hash))),Y115Snapshot(),
            mapOf(hash to setOf("saved")))
        assertTrue(state.flags(url).owned)
        assertFalse(state.copy(mirror=Y115Snapshot(allowedLocations=setOf("played"))).flags(url).owned)
        assertFalse(state.copy(ownershipEnabled=false).flags(url).owned)
    }
    @Test fun mirrorReportsWhyMatchingFailed() {
        val now = 100000000L
        val mirror = Y115Snapshot("v",mapOf("a" to mapOf("saved" to now)),now,true)
        assertEquals(Y115Snapshot.Match.MISSING,mirror.match("b",now))
        assertEquals(Y115Snapshot.Match.OUT_OF_SCOPE,mirror.copy(allowedLocations=setOf("temp")).match("a",now))
        assertEquals(Y115Snapshot.Match.OWNED,mirror.match("a",now))
    }
}
