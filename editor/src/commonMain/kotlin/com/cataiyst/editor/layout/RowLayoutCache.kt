package com.cataiyst.editor.layout

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import com.cataiyst.editor.highlight.Activation
import com.cataiyst.editor.highlight.BufferSpan
import com.cataiyst.editor.highlight.SpanMark
import com.cataiyst.editor.model.DocumentRange

/** One laid-out row: what was drawn, where it came from, where a caret lands on it, and what is painted and tapped over it. */
class RowLayout internal constructor(
    val signature: String,
    val style: TextStyle,
    val row: Row,
    val offsets: RowOffsets,
    val text: AnnotatedString,
    val layout: TextLayoutResult,
    val geometry: RowGeometry,
    val marks: List<VisualMark>,
    val actions: List<VisualAction>,
    /** Kept so a span that changed without the text changing cannot be answered with the old row. */
    internal val spans: List<BufferSpan>,
    /** The visual positions that are a mark's own cells rather than a character of the buffer. */
    internal val claimed: List<Int>,
)

/**
 * A run of one laid-out row that needs a shape the text engine cannot produce.
 *
 * The bounds are positions in the *displayed* row, which is the row's text plus whatever cells a mark
 * claimed, so a layer that draws a shape asks nothing outside this: the width it is allowed is
 * [to] minus [from], and a mark that owns cells starts at the first of them.
 */
class VisualMark(val from: Int, val to: Int, val mark: SpanMark)

/**
 * The region a tap belongs to, in visual offsets.
 *
 * [range] travels with it because a handler has to know what to act on, and deriving the buffer
 * range back out of the offsets here would be a second answer to a question the span already asked.
 *
 * The pad and the plate it sits over are separate objects on purpose: the tap goes by this, and a
 * card whose painted bounds differ from the region it can be activated in is a bug in whichever of
 * the two was drawn, not in the reader's aim.
 *
 * A pad starts where its run's claimed cells start, so a shape a mark owns is part of the region it
 * labels rather than dead space beside it.
 */
class VisualAction(val from: Int, val to: Int, val range: DocumentRange, val activation: Activation)

/** What annotating one row produces: the string the engine measures, the mapping for it, and the layers above it. */
private class Annotated(
    val text: AnnotatedString,
    val offsets: RowOffsets,
    val marks: List<VisualMark>,
    val actions: List<VisualAction>,
    val claimed: List<Int>,
)

/**
 * Visible rows only, keyed by line.
 *
 * This cache is what makes the per-keystroke path affordable: typing one character rebuilds one
 * row, not the file. Entries far from the caret are dropped, so scrolling a long way down a long
 * file does not leave a layout behind for every line it has ever shown.
 */
class RowLayoutCache {

    private val entries = HashMap<Int, RowLayout>()

    private var advance: Pair<TextStyle, Float>? = null

    fun layoutFor(row: Row, style: TextStyle, measurer: TextMeasurer, spans: List<BufferSpan>): RowLayout {
        val previous = entries[row.line]?.takeIf { it.style == style }
        // The row's signature says what the row is: its text, its segments, and where in the
        // buffer they sit. All three are needed, because a row whose segments moved is a different
        // row as far as a caret is concerned even though it still measures the same.
        //
        // The spans join the key because a highlighter is allowed to answer the same row
        // differently a second time — a diagnostic arriving is exactly that — and a cache blind to
        // the answer would keep drawing the row without it.
        previous?.takeIf { it.signature == row.signature && it.sameSpans(spans) }?.let { return it }
        val annotated = annotate(row, spans)
        val text = annotated.text
        // Measuring is the expensive half, and it depends on the annotated text, the style, and on
        // which positions are claimed cells — a claim is the one thing that changes where the caret
        // lands without changing a single glyph. So an edit above this line, which moves the offsets
        // and not the shape, rebuilds the mapping and keeps the layout: without that split a
        // keystroke on line 3 re-measures every line on the screen.
        val shape = previous?.takeIf { it.text == text && it.claimed == annotated.claimed }
        val measured = shape?.layout
            ?: measurer.measure(
                text = text,
                style = style,
                softWrap = false,
                maxLines = 1,
                constraints = Constraints(maxWidth = Constraints.Infinity),
            )
        val geometry = shape?.geometry ?: RowGeometry.of(
            measured, text.length, annotated.claimed,
            if (annotated.claimed.isEmpty()) 0f else cellAdvance(style, measurer),
        )
        return RowLayout(
            row.signature, style, row, annotated.offsets, text, measured, geometry,
            annotated.marks, annotated.actions, spans, annotated.claimed,
        ).also { entries[row.line] = it }
    }

    /**
     * The advance of one cell of the row's font, which is what a claimed cell is charged for.
     *
     * The placeholder a claim is made of paints nothing, so its own bounding box cannot be trusted
     * to report the room it takes; the digit's box can, and a monospace font is the one the editor
     * insists on, which makes the two the same number.
     */
    private fun cellAdvance(style: TextStyle, measurer: TextMeasurer): Float =
        advance?.takeIf { it.first == style }?.second ?: measurer.measure(
            text = AnnotatedString("0"),
            style = style,
            softWrap = false,
            maxLines = 1,
            constraints = Constraints(maxWidth = Constraints.Infinity),
        ).size.width.toFloat().also { advance = style to it }

    /**
     * Whether the same spans came back.
     *
     * Identity first, because the common answer is the same list object handed out by a memoising
     * highlighter; content second, because a line-local tokenizer rebuilds its list on every call.
     */
    private fun RowLayout.sameSpans(spans: List<BufferSpan>): Boolean =
        this.spans === spans || this.spans == spans

    fun retainAround(center: Int, radius: Int) {
        val outside = entries.keys.filter { it !in (center - radius)..(center + radius) }
        outside.forEach { entries.remove(it) }
    }

    fun clear() = entries.clear()

    /**
     * The row as it is displayed: the segments' text, the cells its marks claim, and one mapping
     * covering both.
     *
     * Building the string and the mapping together is the whole point. Measured separately they
     * drift — a width here, a position there — and the drift is invisible in the text and obvious in
     * the caret, which is the worst possible combination.
     */
    private fun annotate(row: Row, spans: List<BufferSpan>): Annotated {
        val raw = RowOffsets.build(row)
        // A claim lands in front of the run it belongs to, in the row's own coordinates. Two marks
        // on the same position share one stretch of room rather than each adding a copy of it.
        // A HashMap is fine: lookups only go through the position loop, never an ordered walk.
        val claims = HashMap<Int, Int>()
        spans.forEach { span ->
            val cells = span.mark?.advanceCells ?: 0
            if (cells > 0) {
                val at = raw.visualOf(span.start)
                claims[at] = (claims[at] ?: 0) + cells
            }
        }
        val display = row.display
        val builder = AnnotatedString.Builder()
        val length = display.length + claims.values.sum()
        val facing = IntArray(length + 1) { -1 }
        val afterClaim = BooleanArray(length + 1)
        val real = IntArray(display.length + 1)
        val firstClaim = IntArray(display.length + 1) { -1 }
        val claimed = mutableListOf<Int>()
        var visual = 0
        for (position in 0..display.length) {
            firstClaim[position] = if (claims.containsKey(position)) visual else -1
            repeat(claims[position] ?: 0) {
                builder.append(Cell)
                // A cell faces the offset it stands in front of, so a tap inside a shape means the
                // caret goes to the label rather than nowhere. It is on the claimed side of that
                // boundary, which is what makes the two lookups come out the two right answers: a
                // caret or selection *starting* at the offset wants the label, so it takes the real
                // position, and a selection *ending* at it wants to stop before the shape, so it
                // takes the cell. The shape belongs to the run after the offset, not the one before.
                facing[visual] = raw.facing[position]
                afterClaim[visual] = true
                claimed += visual
                visual++
            }
            real[position] = visual
            facing[visual] = raw.facing[position]
            afterClaim[visual] = raw.afterVirtual[position]
            if (position < display.length) {
                builder.append(display[position])
                visual++
            }
        }
        val marks = mutableListOf<VisualMark>()
        val actions = mutableListOf<VisualAction>()
        spans.forEach { span ->
            // One translation serves all three layers, so a run cannot be styled in one place,
            // waved in another and tapped in a third: the row's offsets are the only answer to
            // where a buffer offset sits. The cells join the same answer, because they were added
            // by it.
            val start = raw.visualOf(span.start)
            val from = real[start]
            val to = real[raw.visualOf(span.end, after = true)]
            val cells = span.mark?.advanceCells ?: 0
            // A mark that owns cells is bounded by them and not by the run: the shape gets its two
            // cells, and the run's own width is nobody else's business. A mark that merely shares
            // the position starts with the same cells, so a shape and the plate behind it are one
            // box the layers agree on rather than two that have to work the same arithmetic out
            // separately.
            val claim = firstClaim[start]
            val left = if (claim >= 0) claim else from
            if (to <= from && claim < 0) return@forEach
            if (to > from) builder.addStyle(span.style, from, to)
            span.mark?.let { marks += VisualMark(left, if (cells > 0) left + cells else to, it) }
            span.activation?.let { actions += VisualAction(left, to, DocumentRange(span.start, span.end), it) }
        }
        return Annotated(
            builder.toAnnotatedString(),
            RowOffsets.of(facing, afterClaim),
            marks,
            actions,
            claimed,
        )
    }

    private companion object {
        /**
         * What a claimed cell is made of: a space, the one glyph a monospace font both paints
         * nothing for and gives a full advance. It is what the row is *charged*, not what the row
         * shows — the shape is drawn over it by a layer, and the mark's bounds say how wide that
         * shape may be.
         */
        const val Cell = ' '
    }
}
