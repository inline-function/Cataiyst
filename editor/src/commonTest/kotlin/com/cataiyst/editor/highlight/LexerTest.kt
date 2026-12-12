package com.cataiyst.editor.highlight

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LexerTest {

    private val keyword = SpanStyle(color = Color(0xFFFF0000))
    private val string = SpanStyle(color = Color(0xFF00FF00))
    private val comment = SpanStyle(color = Color(0xFF0000FF))
    private val number = SpanStyle(color = Color(0xFFFFFF00))

    private fun source(path: String) = LexerSpanSource(
        spec = requireNotNull(Languages.forPath(path)),
        keyword = keyword,
        string = string,
        comment = comment,
        number = number,
    )

    private fun List<BufferSpan>.of(style: SpanStyle) =
        filter { it.style == style }.map { it.start until it.end }

    @Test
    fun `keywords match whole words only`() {
        val spans = source("a.kt").spansFor(0, 0, "val value = 1")
        assertEquals(listOf(0 until 3), spans.of(keyword))
        assertEquals(listOf(12 until 13), spans.of(number))
    }

    @Test
    fun `a marker inside a string is not a comment`() {
        val text = """val x = "a // b" // real"""
        val spans = source("a.kt").spansFor(0, 0, text)
        val stringSpan = spans.of(string).single()
        assertEquals(8 until 16, stringSpan)
        val commentSpan = spans.of(comment).single()
        assertEquals(17 until text.length, commentSpan)
    }

    @Test
    fun `an unterminated string stops at the end of the line`() {
        val spans = source("a.kt").spansFor(0, 0, "\"abc")
        assertEquals(listOf(0 until 4), spans.of(string))
    }

    @Test
    fun `a block comment that closes on the same line is one span`() {
        val text = "/* x */ val y = 2"
        val spans = source("a.kt").spansFor(0, 0, text)
        assertEquals(listOf(0 until 7), spans.of(comment))
        assertEquals(listOf(8 until 11), spans.of(keyword))
        assertEquals(listOf(16 until 17), spans.of(number))
    }

    @Test
    fun `a line comment colours the rest of the line`() {
        val text = "x = 1 # why"
        val spans = source("a.py").spansFor(3, 30, text)
        assertEquals(listOf(36 until 30 + text.length), spans.of(comment))
        assertEquals(listOf(34 until 35), spans.of(number))
    }

    @Test
    fun `numbers keep suffixes and separators`() {
        val spans = source("a.kt").spansFor(0, 0, "1_000L 0xFF")
        assertEquals(listOf(0 until 6, 7 until 11), spans.of(number))
    }

    @Test
    fun `unknown extensions have no language`() {
        assertTrue(Languages.forPath("notes.txt") == null)
        assertTrue(Languages.forPath("Makefile") == null)
    }
}