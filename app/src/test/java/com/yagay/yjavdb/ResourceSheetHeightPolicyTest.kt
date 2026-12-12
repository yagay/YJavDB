package com.yagay.yjavdb

import org.junit.Assert.*
import org.junit.Test

class ResourceSheetHeightPolicyTest {
    @Test fun automaticHeightFitsEveryRowWhenSpaceAllows() {
        val one = ResourceSheetHeightPolicy.calculate(800f,true,80f,listOf(76f))
        val three = ResourceSheetHeightPolicy.calculate(800f,true,80f,listOf(76f,110f,92f))
        assertEquals(172f,one.peek,0.01f)
        assertEquals(378f,three.peek,0.01f)
        assertTrue(three.peek>one.peek)
        assertTrue(three.expanded>three.peek)
    }
    @Test fun wrappedTitlesAndBiggerButtonsIncreasePeek() {
        val short = ResourceSheetHeightPolicy.calculate(800f,true,80f,listOf(64f,64f))
        val wrapped = ResourceSheetHeightPolicy.calculate(800f,true,90f,listOf(110f,128f))
        assertTrue(wrapped.peek>short.peek)
    }
    @Test fun manyRowsRespectAvailableSpaceAndKeepSeparateAnchor() {
        val many = ResourceSheetHeightPolicy.calculate(600f,true,80f,List(20){108f})
        assertEquals(492f,many.peek,0.01f)
        assertTrue(many.expanded>many.peek)
        assertTrue(many.expanded<=564f)
    }
    @Test fun manualOpenKeepsExistingHeight() {
        val manual = ResourceSheetHeightPolicy.calculate(800f,false,80f,listOf(100f))
        assertEquals(240f,manual.peek,0.01f)
        assertEquals(576f,manual.expanded,0.01f)
        assertEquals(manual,ResourceSheetHeightPolicy.calculate(800f,true,80f,emptyList()))
    }
}
