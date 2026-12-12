package com.cataiyst.editor.completion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DocumentWordsTest {

    @Test
    fun `identifiers keep first-appearance order and are unique`() {
        val words = DocumentWords.of("alpha beta alpha gamma_beta delta")
        assertEquals(listOf("alpha", "beta", "gamma_beta", "delta"), words)
    }

    @Test
    fun `short runs and digits-only runs are not identifiers`() {
        val words = DocumentWords.of("a ab abc 123 4567 xy_9")
        assertEquals(listOf("abc", "xy_9"), words)
    }

    @Test
    fun `cjk text is treated as letters`() {
        val words = DocumentWords.of("把 需求大纲 写进 需求大纲")
        assertEquals(listOf("需求大纲"), words)
    }

    @Test
    fun `the scan is capped`() {
        val text = (1..100).joinToString(" ") { "word$it" }
        assertEquals(10, DocumentWords.of(text, limit = 10).size)
    }

    @Test
    fun `empty text has no words`() {
        assertTrue(DocumentWords.of("").isEmpty())
    }
}