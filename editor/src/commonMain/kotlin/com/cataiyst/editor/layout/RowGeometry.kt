package com.cataiyst.editor.layout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.abs

/**
 * Caret position for every visual index of one row, with ligature clusters resolved.
 *
 * A ligature is one glyph with one advance, so there is no such thing as a position between
 * its two characters: the layout reports the cluster start for both of them, and a caret built
 * straight from that sits on the left edge of `!=` whether you are before the `!` or between
 * the two. The array is built once per row so the caret layer, the hit test and the popup
 * anchor all read the same numbers instead of each re-deriving them and disagreeing.
 */
class RowGeometry private constructor(
    /** Caret x for visual positions `0..visualLength`. */
    val caretX: FloatArray,
    /** True when the position to the *left* of this index is inside a ligature cluster. */
    val insideCluster: BooleanArray,
    val lineTop: Float,
    val lineBottom: Float,
    val baseline: Float,
    val width: Float,
) {

    val visualLength: Int get() = caretX.size - 1

    fun caretX(visual: Int): Float = caretX[visual.coerceIn(0, visualLength)]

    fun caret(visual: Int): Offset = Offset(caretX(visual), lineTop)

    /** The visual index nearest a horizontal position, used by tap and drag. */
    fun visualAt(x: Float): Int {
        var low = 0
        var high = visualLength
        while (low < high) {
            val mid = (low + high) / 2
            if (caretX[mid] < x) low = mid + 1 else high = mid
        }
        val before = (low - 1).coerceAtLeast(0)
        return if (abs(caretX[before] - x) <= abs(caretX[low] - x)) before else low
    }

    /**
     * Moves a position out of a ligature cluster.
     *
     * Virtual text and inline markers cannot be attached mid-cluster — separating the two
     * characters cancels the substitution and the row reflows under the caret.
     */
    fun snapToBoundary(visual: Int): Int = visual.coerceIn(0, visualLength).let { index ->
        if (!insideCluster[index]) index else index - 1
    }

    companion object {
        fun of(layout: TextLayoutResult, visualLength: Int, claimed: List<Int>, cellAdvance: Float): RowGeometry {
            if (visualLength == 0) {
                return RowGeometry(
                    caretX = floatArrayOf(0f),
                    insideCluster = booleanArrayOf(false),
                    lineTop = 0f,
                    lineBottom = layout.getLineBottom(0),
                    baseline = layout.firstBaseline,
                    width = 0f,
                )
            }
            val boxes = Array(visualLength) { layout.getBoundingBox(it) }
            chargeClaims(boxes, claimed, cellAdvance)
            val x = FloatArray(visualLength + 1)
            val interior = BooleanArray(visualLength + 1)
            var start = 0
            while (start < visualLength) {
                var end = start
                // A cluster is the shortest run whose last box carries the width.
                while (end < visualLength && abs(boxes[end].width) < 0.5f) end++
                if (end == visualLength) end = visualLength - 1
                val left = boxes[end].left
                val right = boxes[end].right
                val span = end - start + 1
                x[start] = left
                for (step in 1..span) {
                    x[start + step] = if (step == span) right else left + (right - left) * step / span
                    if (step < span) interior[start + step] = true
                }
                start = end + 1
            }
            return RowGeometry(
                caretX = x,
                insideCluster = interior,
                lineTop = boxes[0].top,
                lineBottom = boxes[0].bottom,
                baseline = layout.firstBaseline,
                width = rightEdge(boxes),
            )
        }

        /**
         * Give every claimed cell the box its advance buys, in place of the box the layout reports.
         *
         * A cell a mark owns is a space, and a space has no ink: read as the engine reports it, its
         * width is zero, which is exactly what the cluster pass below takes for the left half of a
         * ligature. It would then hand the cell's room to the following glyph, and this table —
         * which is the only answer to where the caret sits — would be one advance behind what the
         * row actually painted. So the box is rebuilt from the cell advance instead, chaining off
         * whatever ends the position before it, and the verticals come from a glyph that has ink so
         * that an empty box cannot set the row's height by accident.
         */
        private fun chargeClaims(boxes: Array<Rect>, claimed: List<Int>, cellAdvance: Float) {
            if (claimed.isEmpty()) return
            val set = claimed.toHashSet()
            val inked = boxes.indices.firstOrNull { it !in set }?.let { boxes[it] }
            var right = 0f
            boxes.forEachIndexed { index, box ->
                if (index in set) {
                    boxes[index] = Rect(right, inked?.top ?: box.top, right + cellAdvance, inked?.bottom ?: box.bottom)
                }
                right = boxes[index].right
            }
        }

        private fun rightEdge(boxes: Array<Rect>): Float =
            boxes.maxOfOrNull { it.right } ?: 0f
    }
}
