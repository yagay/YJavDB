package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class GridPositionTest {
    @Test fun legacyPositionStillRestores() {
        val position = GridPosition.decode("5:24:100")
        assertEquals(5,position.index)
        assertEquals(24,position.offset)
        assertEquals(2,position.resolve(listOf("a","b","c")).index)
    }
    @Test fun anchorTracksReorderingAndFiltering() {
        val original = GridPosition(2,15,positionDigest("c"),123)
        val decoded = GridPosition.decode(original.encode())
        assertEquals(original, decoded)
        assertEquals(0,decoded.resolve(listOf("c","a")).index)
        assertEquals(15,decoded.resolve(listOf("c","a")).offset)
        assertEquals(1,decoded.resolve(listOf("a","b")).index)
        assertEquals(0,decoded.resolve(listOf("a","b")).offset)
        assertFalse(original.encode().contains(":c:"))
    }
}
