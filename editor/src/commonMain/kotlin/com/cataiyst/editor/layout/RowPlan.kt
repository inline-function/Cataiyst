package com.cataiyst.editor.layout

import com.cataiyst.editor.model.DocumentRange

/** Text shown on a row that is not in the buffer, and why it is there. */
enum class VirtualKind {
    /** A suggestion the user has not accepted yet: Tab takes it, any caret move drops it. */
    Suggestion,

    /** A deletion an external edit made that has not been merged: read-only, and part of the task. */
    PendingMerge,
}

/**
 * One run of characters on a row, and where it came from.
 *
 * A row is a list of these rather than a string because the row is what gets laid out, and the
 * only honest way to know which visual position maps to which buffer offset is to have built
 * the row out of pieces that each say where they came from.
 */
sealed interface RowSegment {
    val display: String

    /** Characters that live in the buffer at [range]. */
    data class Text(val range: DocumentRange, override val display: String) : RowSegment

    /** Characters that do not live in the buffer. [anchor] is the offset they sit in front of. */
    data class Virtual(val anchor: Int, val kind: VirtualKind, override val display: String) : RowSegment

    /** A collapsed run of buffer text, shown as a marker. [hidden] is what is not being shown. */
    data class Folded(val marker: String, val hidden: DocumentRange) : RowSegment {
        override val display: String get() = marker
    }
}

/** A laid-out row of the document: one per visible line, after folding. */
class Row(
    val line: Int,
    val segments: List<RowSegment>,
    val documentRevision: Long,
) {
    val display: String = segments.joinToString(separator = "") { it.display }
    val visualLength: Int = display.length
    val hasVirtual: Boolean = segments.any { it is RowSegment.Virtual }

    /**
     * What the row is made of, not just what it says: two rows with the same characters but
     * different segments face different buffer offsets, so a layout cache keyed on the text
     * alone would hand back a mapping from the wrong row.
     *
     * Where each segment starts is part of that, not just what order they come in. An edit on an
     * earlier line moves this row without changing a character of it, and a key blind to the move
     * answers every visual-to-buffer question with the row's old position: the text still reads
     * right, and the selection in it stops two characters short.
     */
    val signature: String = display + '/' + segments.size + '/' +
        segments.joinToString(separator = "") { segment ->
            when (segment) {
                is RowSegment.Text -> "t${segment.range.start}"
                is RowSegment.Virtual -> "v${segment.anchor}"
                is RowSegment.Folded -> "f${segment.hidden.start}"
            }
        }
}

/**
 * The visual-to-buffer mapping for one row.
 *
 * Every caret, selection, hit test and clipboard read goes through this. It exists as its own
 * type because the moment a row carries anything that is not in the buffer, "offset" stops
 * being one number, and the failure mode of getting that wrong is silent: the caret looks
 * like it is between two characters while the edit lands two characters earlier.
 */
class RowOffsets private constructor(
    /** For each visual position, the buffer offset it faces, or -1 when inside virtual text. */
    internal val facing: IntArray,
    /** True when the character *before* this position is virtual. */
    internal val afterVirtual: BooleanArray,
) {

    fun bufferAt(visual: Int): Int? = facing[visual.coerceIn(0, facing.size - 1)].takeIf { it >= 0 }

    fun isVirtual(visual: Int): Boolean = visual > 0 && afterVirtual[visual]

    /**
     * The visual position facing a buffer offset. [after] chooses the right edge of a run when
     * the offset is the boundary between real and virtual text, which is what a caret should
     * land on when it walks into a suggestion from the left.
     */
    fun visualOf(buffer: Int, after: Boolean = false): Int {
        var best = 0
        var bestDistance = Int.MAX_VALUE
        for (index in facing.indices) {
            val target = facing[index]
            if (target < 0) continue
            val distance = if (target == buffer) {
                if (after == afterVirtual[index]) 0 else 1
            } else {
                kotlin.math.abs(target - buffer) + 2
            }
            if (distance < bestDistance) {
                bestDistance = distance
                best = index
            }
        }
        return best
    }

    /**
     * Snaps a position to a real-text boundary.
     *
     * Virtual text and inline markers may not be inserted in the middle of a ligature cluster
     * either: `!=` stops being adjacent, the substitution dies and the row reflows. Same rule,
     * same reason — a boundary is the only place anything can be attached.
     */
    fun snapToBoundary(visual: Int): Int =
        visual.coerceIn(0, facing.size - 1).let { position ->
            when {
                !isVirtual(position) -> position
                else -> (0 until facing.size).firstOrNull { !isVirtual(it) } ?: position
            }
        }

    companion object {
        /**
         * The mapping over a row as it is displayed, once the marks have claimed their cells.
         *
         * The arrays are handed over rather than derived because by this point they are not a
         * function of the segments alone: a mark that owns width adds positions the segments say
         * nothing about, and the one place that knows both is the pass that lays the row out.
         */
        internal fun of(facing: IntArray, afterVirtual: BooleanArray) = RowOffsets(facing, afterVirtual)

        fun build(row: Row): RowOffsets {
            val facing = IntArray(row.visualLength + 1) { -1 }
            val afterVirtual = BooleanArray(row.visualLength + 1)
            var visual = 0
            var pendingVirtual = false
            row.segments.forEach { segment ->
                when (segment) {
                    is RowSegment.Text -> {
                        var buffer = segment.range.start
                        repeat(segment.display.length) {
                            facing[visual] = buffer
                            afterVirtual[visual] = pendingVirtual
                            visual++
                            buffer++
                        }
                        facing[visual] = segment.range.end
                        afterVirtual[visual] = pendingVirtual
                        pendingVirtual = false
                    }

                    is RowSegment.Virtual -> {
                        pendingVirtual = true
                        repeat(segment.display.length) {
                            facing[visual] = -1
                            afterVirtual[visual] = true
                            visual++
                        }
                    }

                    is RowSegment.Folded -> {
                        facing[visual] = segment.hidden.start
                        repeat(segment.display.length) {
                            visual++
                            facing[visual] = segment.hidden.end
                        }
                        facing[visual] = segment.hidden.end
                        afterVirtual[visual] = pendingVirtual
                    }
                }
            }
            return RowOffsets(facing, afterVirtual)
        }
    }
}
