package com.cataiyst.editor.layout

import kotlin.math.max
import kotlin.math.min

/**
 * Where each line sits once every line is allowed its own height.
 *
 * A markdown heading is taller than a paragraph, and the editor should not make every paragraph pay
 * for it. The old uniform grid did exactly that: one heading in the document set the height of every
 * row, and the numbers beside a normal line drifted away from the line they numbered. Heights are
 * kept per visible line and their tops are a prefix sum, so [yOf] is still O(log n) and the several
 * layers — gutter, selection, chips, caret — all read one answer instead of each deriving a row.
 *
 * A folded line is a line with no height, not a line that has gone away. [visible] keeps the mapping
 * from buffer line to slot, and every other question is answered against that slot.
 */
class RowMetrics private constructor(
    /** Per visible slot, in slot order. */
    private val heights: FloatArray,
    /** Per visible slot, the content y where it starts. */
    private val tops: FloatArray,
    val visible: IntArray,
) {

    /** The height of the scrolled content, folded lines contributing nothing. */
    val totalHeight: Float
        get() = if (heights.isEmpty()) 0f else tops[tops.lastIndex] + heights[heights.lastIndex]

    /** The top of a line's row, in content coordinates. */
    fun yOf(line: Int): Float = slotOf(line).takeIf { it >= 0 }?.let { tops[it] } ?: 0f

    /** The height of a line's row; zero when it is folded or outside the document. */
    fun heightOf(line: Int): Float = slotOf(line).takeIf { it >= 0 }?.let { heights[it] } ?: 0f

    /** The index of a line within [visible], or -1 when the line is folded away. */
    fun slotOf(line: Int): Int {
        var low = 0
        var high = visible.size - 1
        while (low <= high) {
            val mid = (low + high) / 2
            when {
                visible[mid] < line -> low = mid + 1
                visible[mid] > line -> high = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    /** The line whose row covers a position in content coordinates. Never a folded one. */
    fun lineAt(y: Float): Int {
        if (visible.isEmpty()) return 0
        val target = max(0f, y)
        var low = 0
        var high = tops.lastIndex
        var answer = 0
        while (low <= high) {
            val mid = (low + high) / 2
            if (tops[mid] <= target) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return visible[answer]
    }

    /**
     * The last line needed to fill a viewport starting at [from].
     *
     * The margin is not padding: a row the metrics think is one height can arrive as another — a
     * zoom mid-step, an animated scale — and has to be laid out before it is drawn.
     */
    fun lastVisibleAt(from: Int, heightPx: Int, margin: Int = 2): Int {
        if (visible.isEmpty()) return 0
        val start = slotOf(from).takeIf { it >= 0 } ?: nearestSlotBefore(from)
        val bottom = tops[start] + heightPx
        var slot = start
        while (slot + 1 < visible.size && tops[slot + 1] < bottom) slot++
        return visible[min(slot + margin, visible.lastIndex)]
    }

    private fun nearestSlotBefore(line: Int): Int {
        var low = 0
        var high = visible.lastIndex
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (visible[mid] <= line) low = mid else high = mid - 1
        }
        return low
    }

    companion object {
        fun of(lineCount: Int, heightOf: (Int) -> Float, hidden: BooleanArray): RowMetrics {
            val shown = ArrayList<Int>(lineCount)
            val heights = ArrayList<Float>(lineCount)
            for (line in 0 until lineCount) {
                if (line >= hidden.size || !hidden[line]) {
                    shown.add(line)
                    heights.add(heightOf(line).coerceAtLeast(1f))
                }
            }
            val tops = FloatArray(heights.size)
            var running = 0f
            heights.forEachIndexed { index, height ->
                tops[index] = running
                running += height
            }
            return RowMetrics(heights.toFloatArray(), tops, shown.toIntArray())
        }
    }
}
