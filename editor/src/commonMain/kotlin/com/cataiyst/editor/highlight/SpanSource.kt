package com.cataiyst.editor.highlight

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle

/**
 * A run of buffer text, and the three separate things that can be said about it.
 *
 * [style] is what the text engine can be asked to do to glyphs. [mark] is the shape it cannot
 * produce. [activation] is the region a tap belongs to. They are three fields on one object rather
 * than one field with three variants because the same characters routinely are all three: a task
 * checkbox is a plate behind `[ ]`, a glyph the engine cannot draw, and a button — and the layers
 * have to be able to disagree about where each ends. A card paints its own bounds and promises
 * nothing about clicking; the pad decides what a tap hits.
 *
 * None of the three carries a lambda. A highlighter runs at a scope the kernel has no business
 * trusting, so it says what a run *means* — an id — and the app decides whether that id does
 * anything. That is also the only way a span can survive being cached, replayed, or logged.
 */
data class BufferSpan(
    val start: Int,
    val end: Int,
    val style: SpanStyle = SpanStyle(),
    val mark: SpanMark? = null,
    val activation: Activation? = null,
)

/**
 * What a tap inside this run resolves to.
 *
 * [id] is looked up by whoever owns the surface; an id nobody recognises is a run that looks
 * clickable and does nothing, which is a source's bug to own, not the kernel's.
 */
data class Activation(val id: String, val ripple: Boolean = true)

/** A shape the text engine cannot produce, drawn behind or under the run it covers. */
sealed interface SpanMark {
    val color: Color

    /**
     * How many cells of the row this mark claims for itself, to be drawn into rather than typed.
     *
     * Zero — the answer for every mark that only decorates glyphs that are already there — means the
     * mark covers its run and nothing else. A positive number makes the row display that many
     * characters which are not in the buffer, and that is affordable for exactly one reason: the
     * pass which inserts them is the same pass that rebuilds the offset mapping and the caret table,
     * so one string is measured, one string is painted, and every layer reads one set of numbers.
     * A mark whose width lived outside those numbers would put the caret one cell away from where
     * the eye says it is, in a row that still reads correctly.
     *
     * Cells, not pixels, because the cell is the unit the font already agrees to: an owned width in
     * cells follows the text size and the zoom for free, and needs no second layout. A mark that
     * genuinely needs a width which is not a whole number of them is the case that has to buy a
     * row made of separately laid-out pieces, and that is a different and larger change.
     */
    val advanceCells: Int get() = 0
}

/**
 * A wavy rule under a run, which is what a diagnostic is drawn with.
 *
 * Not a [SpanStyle] property because there is no such property: the engine's only underline is a
 * straight one, and every editor marks a problem with a wave.
 */
data class Squiggle(override val color: Color) : SpanMark

/**
 * A rounded plate behind a run — the small card.
 *
 * It paints and nothing more: the label stays buffer text so the row cannot lie about what is in
 * the file, and whether the plate can be tapped is the [activation] sitting over it. A source that
 * wants a decorative background with no meaning leaves activation out.
 */
data class Chip(override val color: Color) : SpanMark

/**
 * A shape standing in front of the run it labels, in room of its own.
 *
 * It claims cells rather than borrowing the blank before the run, because borrowing made the shape
 * a function of how the prose happened to be typed: the same shortcode after one space drew a mark
 * half the height of the line, after two spaces a slightly larger one, and with no space at all
 * nothing. A source that asks for two cells gets two cells whoever wrote the line.
 *
 * A block of colour is deliberately *not* one of these. The engine already paints a background
 * behind a run, so a colour literal is a [androidx.compose.ui.text.SpanStyle] and nothing more.
 */
data class Icon(
    val kind: InlineGlyph,
    override val color: Color,
    override val advanceCells: Int = 1,
) : SpanMark

/** The shapes the kernel knows how to draw itself; a source names one and hands over no code. */
enum class InlineGlyph { Warning, Check, Bug, Mention }

/**
 * How a highlighter talks to the kernel.
 *
 * Spans come back in buffer offsets rather than visual ones on purpose: a highlighter reads
 * text, and the row a line is displayed as may carry suggestions and fold markers that a
 * highlighter has no business knowing about. Translating into visual space is the cache's job,
 * and it is the one place that can do it correctly.
 */
fun interface SpanSource {
    /**
     * Styles for one line. [lineStart] is the buffer offset of the line's first character, so a
     * tokenizer that works line-locally can emit absolute offsets without holding the document.
     */
    fun spansFor(line: Int, lineStart: Int, text: String): List<BufferSpan>

    /**
     * The font-size scale this line asks for, 1f for plain. The surface measures the row with the
     * scaled style and grows the uniform line height to the largest scale in view, so a heading
     * renders bigger without the gutter losing its alignment. Defaults to 1f: a source that has
     * no opinion about size says so once rather than per line.
     */
    fun lineScale(line: Int, text: String): Float = 1f

    companion object {
        val None = SpanSource { _, _, _ -> emptyList() }
    }
}
