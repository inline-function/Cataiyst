package com.cataiyst.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TextDeltaTest {

    @Test
    fun identicalTextsHaveNoDelta() {
        assertEquals(0 to 0, TextDelta.lineDelta("a\nb", "a\nb"))
    }

    @Test
    fun aReplacedLineCountsOnceEachWay() {
        assertEquals(1 to 1, TextDelta.lineDelta("a\nb\nc", "a\nB\nc"))
    }

    @Test
    fun anInsertionCountsOnlyAsAdded() {
        assertEquals(1 to 0, TextDelta.lineDelta("a\nc", "a\nb\nc"))
    }
}
