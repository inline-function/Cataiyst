package com.cataiyst.app

import androidx.compose.ui.graphics.Color
import com.cataiyst.editor.highlight.BufferSpan
import com.cataiyst.editor.highlight.SpanSource
import com.cataiyst.editor.highlight.Squiggle

/**
 * Adds the language server's diagnostics to whatever the language highlighter already said.
 *
 * The editor draws a [Squiggle] for any span that carries the mark, so this is a source like any
 * other: it never touches rendering, and a file with no diagnostics is simply not wrapped.
 */
internal class DiagnosticSpanSource(
    private val diagnostics: List<Diagnostic>,
    private val color: Color,
) : SpanSource {

    override fun spansFor(line: Int, lineStart: Int, text: String): List<BufferSpan> =
        diagnostics.mapNotNull { diagnostic ->
            if (diagnostic.line != line) return@mapNotNull null
            val start = diagnostic.start.coerceIn(0, text.length)
            val end = diagnostic.end.coerceIn(start, text.length)
            if (end <= start) return@mapNotNull null
            BufferSpan(
                start = lineStart + start,
                end = lineStart + end,
                mark = Squiggle(color),
            )
        }
}
