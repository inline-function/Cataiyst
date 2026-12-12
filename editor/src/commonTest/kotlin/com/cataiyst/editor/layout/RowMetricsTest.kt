package com.cataiyst.editor.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RowMetricsTest {

    private fun metrics(heights: List<Float>, hidden: List<Boolean> = emptyList()): RowMetrics =
        RowMetrics.of(heights.size, { heights[it] }, hidden.toBooleanArray())

    @Test
    fun eachLineUsesItsOwnHeight() {
        val m = metrics(listOf(10f, 40f, 10f))
        assertEquals(0f, m.yOf(0))
        assertEquals(10f, m.yOf(1))
        assertEquals(50f, m.yOf(2))
        assertEquals(60f, m.totalHeight)
        assertEquals(40f, m.heightOf(1))
    }

    @Test
    fun foldedLinesContributeNoHeight() {
        val m = metrics(listOf(10f, 40f, 10f, 10f), listOf(false, true, false, false))
        assertEquals(listOf(0, 2, 3), m.visible.toList())
        assertEquals(0f, m.yOf(0))
        assertEquals(10f, m.yOf(2))
        assertEquals(20f, m.yOf(3))
        assertEquals(30f, m.totalHeight)
        assertEquals(-1, m.slotOf(1))
        assertEquals(0f, m.heightOf(1))
    }

    @Test
    fun lineAtWalksThePrefixSums() {
        val m = metrics(listOf(10f, 40f, 10f))
        assertEquals(0, m.lineAt(0f))
        assertEquals(0, m.lineAt(9.9f))
        assertEquals(1, m.lineAt(10f))
        assertEquals(1, m.lineAt(49f))
        assertEquals(2, m.lineAt(50f))
        assertEquals(2, m.lineAt(999f))
    }

    @Test
    fun lastVisibleAtUsesTheTallRowsItMeets() {
        val m = metrics(listOf(10f, 10f, 100f, 10f, 10f))
        assertTrue(m.lastVisibleAt(0, 30) >= 2)
        assertTrue(m.lastVisibleAt(2, 30) >= 2)
    }
}
