package com.cataiyst.editor.highlight

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import com.cataiyst.editor.model.DocumentRange

/** Spans from several sources, in order; the last one to cover a character owns its colour. */
class CompositeSpanSource(private val sources: List<SpanSource>) : SpanSource {
    override fun spansFor(line: Int, lineStart: Int, text: String): List<BufferSpan> =
        sources.flatMap { it.spansFor(line, lineStart, text) }

    // The row height is one number for the whole surface, so the composite asks every source and
    // takes the largest: a heading under a find hit still renders at the heading's size.
    override fun lineScale(line: Int, text: String): Float =
        sources.maxOfOrNull { it.lineScale(line, text) } ?: 1f
}

/**
 * Paints the search hits: every match in [color], the one the caret is on in [currentColor].
 *
 * A plain background span, because a hit is not a shape the text engine cannot draw — it is the
 * same glyphs with a different backdrop, which is exactly what [SpanStyle] does.
 */
class FindHighlightSource(
    private val matches: List<DocumentRange>,
    private val currentIndex: Int,
    private val color: Color,
    private val currentColor: Color,
) : SpanSource {

    override fun spansFor(line: Int, lineStart: Int, text: String): List<BufferSpan> {
        val lineEnd = lineStart + text.length
        return matches.mapIndexedNotNull { index, match ->
            val start = maxOf(match.start, lineStart)
            val end = minOf(match.end, lineEnd)
            if (start >= end) return@mapIndexedNotNull null
            BufferSpan(
                start = start,
                end = end,
                style = SpanStyle(background = if (index == currentIndex) currentColor else color),
            )
        }
    }
}