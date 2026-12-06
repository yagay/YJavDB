package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class AutoSkipPolicyTest {
    private fun route(page:Int)="https://javdb.com/tags?c2=5&sort=recent&page=$page"
    @Test fun boundedAndSameFilterOnly(){
        val first=AutoSkipSession().advance(route(1),listOf(route(2)),2)
        assertEquals(route(2),first.expected)
        assertEquals(1,first.count)
        val second=first.advance(route(2),listOf(route(3)),2)
        assertEquals(2,second.count)
        assertTrue(second.advance(route(3),listOf(route(4)),2).stopped)
        assertTrue(first.advance(route(2),listOf("https://javdb.com/tags?c2=6&page=3"),10).stopped)
    }
    @Test fun loopsRedirectsAndStopsNeverContinue(){
        val first=AutoSkipSession().advance(route(1),listOf(route(2)),10)
        assertTrue(first.advance(route(2),listOf(route(1)),10).stopped)
        assertTrue(first.advance(route(3),listOf(route(4)),10).stopped)
        val stopped=first.stop("manual")
        assertEquals(stopped,stopped.advance(route(2),listOf(route(3)),10))
        assertTrue(AutoSkipSession().advance(route(1),emptyList(),10).stopped)
    }
}
