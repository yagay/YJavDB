package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class CatalogVisibilityTest {
    private val a=MovieCard("https://javdb.com/v/a","A","A","")
    private val b=MovieCard("https://javdb.com/v/b","B","B","")
    private val c=MovieCard("https://javdb.com/v/c","C","C","")
    private val hash="0123456789abcdef0123456789abcdef01234567"
    private val resources=ResourceState(works=mapOf("/v/b" to WorkEvidence(setOf(hash))),
        ownedEvidence=mapOf(hash to setOf("downloaded")))
    @Test fun filtersCombineWithoutChangingOriginalOrder(){
        val items=listOf(a,b,c)
        val policy=CatalogVisibility(true,setOf("/v/a"),true,resources)
        assertEquals(listOf(c),policy.cards(items))
        assertEquals(listOf(b,c),policy.copy(hideOwned=false).cards(items))
        assertEquals(listOf(a,c),policy.copy(hideVisited=false).cards(items))
        assertEquals(items,policy.copy(hideVisited=false,hideOwned=false).cards(items))
    }
    @Test fun permanentVisitMatchesDetailAliasesAndIgnoresCategory(){
        val policy=CatalogVisibility(true,setOf("/v/a"))
        assertTrue(policy.hides("https://javdb.com/videos/a?x=1"))
        assertFalse(policy.hides("https://javdb.com/tags?c2=1"))
        assertFalse(policy.hides(b.url))
    }
    @Test fun emptyFilteredPageCanAdvanceWithoutChangingPagerSequence(){
        val route="https://javdb.com/search?q=x&page=1"
        val next="https://javdb.com/search?q=x&page=2"
        val third="https://javdb.com/search?q=x&page=3"
        val original=DetailBrowseSession.create(listOf(a),PageTab.LIST,route,next)
        val advanced=original.advanceEmpty(next,third)!!
        assertEquals(original.entries,advanced.entries)
        assertEquals(third,advanced.next(true))
        assertNull(advanced.advanceEmpty(next,third))
        assertEquals(listOf(a,c),advanced.append(third,listOf(c),null)!!.entries.map{it.movie})
    }
}
