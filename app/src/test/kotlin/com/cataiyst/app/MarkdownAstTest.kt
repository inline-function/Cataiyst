package com.cataiyst.app

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownAstTest {

    private val palette = MdPalette(
        heading = SpanStyle(),
        body = SpanStyle(),
        code = SpanStyle(),
        link = SpanStyle(),
        raw = SpanStyle(),
    )

    @Test
    fun gfmTablesBecomeOneRowWithHeaderAndAlignment() {
        val ast = parseMarkdown(
            """
            | Name | Qty |
            | :--- | ---: |
            | tea  | 3 |
            """.trimIndent(),
            palette,
        )

        val table = ast.rows.filterIsInstance<MdRow>().single { it.kind == MdKind.Table }.table!!
        assertEquals(2, table.rows.size)
        assertTrue(table.rows[0].header)
        assertEquals(listOf("Name", "Qty"), table.rows[0].cells.map { it.text })
        assertEquals(listOf(MdAlign.Start, MdAlign.End), table.alignments)
    }

    @Test
    fun strikethroughKeepsItsTextAndAddsALineThrough() {
        val ast = parseMarkdown("a ~~gone~~ b", palette)
        val row = ast.rows.single { it.kind == MdKind.Paragraph }
        assertEquals("a gone b", row.text.text)
        assertTrue(
            row.text.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough },
        )
    }

    @Test
    fun anImageInAParagraphBecomesItsOwnRow() {
        val ast = parseMarkdown("before ![logo](images/logo.png) after", palette)
        val rows = ast.rows.filter { it.kind != MdKind.Raw }
        assertEquals(listOf(MdKind.Paragraph, MdKind.Image, MdKind.Paragraph), rows.map { it.kind })
        assertEquals("images/logo.png", rows[1].image!!.destination)
        assertEquals("logo", rows[1].image!!.alt)
        assertEquals("before", rows[0].text.text.trim())
        assertEquals("after", rows[2].text.text.trim())
    }
}
