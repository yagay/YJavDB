package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class DetailBrowseSessionTest{
    private val route="https://javdb.com/search?q=example&page=2"
    private val next="https://javdb.com/search?q=example&page=3"
    private fun card(id:String)=MovieCard("https://javdb.com/v/$id",id,id,"")
    @Test fun keepsVisibleOrderAndOriginalPageIndex(){
        val a=card("a");val b=card("b");val c=card("c")
        val session=DetailBrowseSession.create(listOf(a,b,c),PageTab.LIST,route,next)
        assertEquals(1,session.indexOf(b.url))
        assertEquals(a,session.entries[0].movie)
        assertEquals(c,session.entries[2].movie)
        assertEquals(2,session.entries[2].listIndex)
        assertEquals(next,session.next(true));assertNull(session.next(false))
    }
    @Test fun onlyAppendsSameFilterAndDeduplicates(){
        val session=DetailBrowseSession.create(listOf(card("a"),card("b")),PageTab.LIST,route,next)
        val appended=session.append(next,listOf(card("b"),card("c")),"https://javdb.com/search?q=other&page=4")!!
        assertEquals(listOf("a","b","c"),appended.entries.map{it.movie.code})
        assertEquals(next,appended.entries.last().route)
        assertEquals(1,appended.entries.last().listIndex)
        assertNull(appended.next(true))
        assertNull(session.append(route,listOf(card("c")),next))
        assertNull(session.append(next,listOf(card("a")),next))
    }
    @Test fun savedListHasNoRemotePagination(){
        val session=DetailBrowseSession.create(listOf(card("a"),card("b")),PageTab.SAVED)
        assertNull(session.next(true))
        assertNull(session.entries[0].route)
    }
}
