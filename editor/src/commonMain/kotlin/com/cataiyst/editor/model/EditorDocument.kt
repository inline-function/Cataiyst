package com.cataiyst.editor.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import kotlin.math.min

/** A line and a column inside it, the address every consumer of this editor thinks in. */
data class LinePosition(val line: Int, val column: Int)

/** Half-open range over buffer offsets. */
data class DocumentRange(val start: Int, val end: Int) {
    val length: Int get() = end - start
    val empty: Boolean get() = start == end

    companion object {
        fun of(start: Int, length: Int) = DocumentRange(start, start + length)
        fun between(a: Int, b: Int) = if (a <= b) DocumentRange(a, b) else DocumentRange(b, a)
    }
}

/**
 * The buffer, stored as lines.
 *
 * Lines rather than one string because everything above this — the layout cache, the gutter,
 * the caret, fold markers — addresses a row. A single string would make each of them recompute
 * line starts on every keystroke, and that is the one cost a per-keystroke path cannot absorb.
 *
 * The document never records history. Edits report what they changed and the caller decides
 * whether that belongs on an undo stack, because in this app an edit is also an event in the
 * project log and the two must not drift apart.
 */
class EditorDocument(source: String) {

    private val lines: MutableList<String> = source.split('\n').toMutableList()
    private val starts: MutableList<Int> = ArrayList(lines.size)

    /** Bumped on every splice so a layout cache can key itself to it. */
    var revision by mutableLongStateOf(0L)
        private set

    /**
     * The revision whose text was last reported as safely somewhere else — written to the workspace,
     * or the state the buffer was opened in.
     *
     * A second revision rather than one flag because [isDirty] has to be asked from outside the
     * composition that edited the text, and a flag set by hand drifts from the text it describes the
     * moment one writer forgets it.
     */
    var savedRevision by mutableLongStateOf(0L)
        private set

    /**
     * Whether this buffer holds text that is not also outside it.
     *
     * Comparing revisions and not content, so an edit that is undone still counts as unsaved: the
     * file on disk does not know the buffer came back to where it started, and neither should the
     * thing that decides whether to warn about losing text.
     */
    val isDirty: Boolean get() = revision != savedRevision

    init {
        rebuildStarts(0)
    }

    val lineCount: Int get() = lines.size
    val length: Int get() = starts[lineCount - 1] + lines[lineCount - 1].length

    fun lineText(index: Int): String = lines[index]

    fun startOf(index: Int): Int = starts[index]

    fun endOf(index: Int): Int = starts[index] + lines[index].length

    fun text(): String = lines.joinToString("\n")

    /** The characters in [range], without building the whole buffer first. */
    fun slice(range: DocumentRange): String {
        if (range.end <= range.start) return ""
        val from = positionOf(range.start)
        val to = positionOf(range.end)
        if (from.line == to.line) return lines[from.line].substring(from.column, to.column)
        val out = StringBuilder()
        out.append(lines[from.line], from.column, lines[from.line].length)
        for (index in from.line + 1 until to.line) out.append('\n').append(lines[index])
        out.append('\n').append(lines[to.line], 0, to.column)
        return out.toString()
    }

    fun positionOf(offset: Int): LinePosition {
        val clamped = offset.coerceIn(0, length)
        var low = 0
        var high = lineCount - 1
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (starts[mid] <= clamped) low = mid else high = mid - 1
        }
        return LinePosition(low, clamped - starts[low])
    }

    fun lineOf(offset: Int): Int = positionOf(offset).line

    fun offsetOf(position: LinePosition): Int {
        val line = position.line.coerceIn(0, lineCount - 1)
        return starts[line] + position.column.coerceIn(0, lines[line].length)
    }

    /**
     * Splices [replacement] over [range] and returns the range the replacement now occupies,
     * which is what a caller needs to put the caret after it or to undo the edit.
     */
    fun replace(range: DocumentRange, replacement: String): DocumentRange {
        val from = positionOf(range.start)
        val to = positionOf(range.end)
        val merged = lines[from.line].substring(0, from.column) +
            replacement +
            lines[to.line].substring(to.column)
        val rebuilt = merged.split('\n')
        val next = ArrayList<String>(from.line + rebuilt.size + (lineCount - to.line - 1))
        next.addAll(lines.subList(0, from.line))
        next.addAll(rebuilt)
        next.addAll(lines.subList(to.line + 1, lineCount))
        lines.clear()
        lines.addAll(next)
        rebuildStarts(from.line)
        revision++
        return DocumentRange(starts[from.line] + from.column, starts[from.line] + from.column + replacement.length)
    }

    /** Says that the text this buffer holds is also what is outside it, until the next edit. */
    fun markSaved() {
        savedRevision = revision
    }

    private fun rebuildStarts(from: Int) {
        while (starts.size < lines.size) starts.add(0)
        var cursor = if (from == 0) 0 else starts[from - 1] + lines[from - 1].length + 1
        for (index in from until lines.size) {
            starts[index] = cursor
            cursor += lines[index].length + 1
        }
    }

    /**
     * The smallest splice that turns [previous] into [current], in coordinates of [previous].
     *
     * The IME channel hands us a whole line that has already changed, so this is how a line
     * snapshot becomes an edit the document can apply and the undo stack can name. Prefix and
     * suffix are stripped because a keystroke in the middle of a line must not look like a
     * rewrite of it.
     */
    fun spliceOf(previous: String, current: String): Triple<Int, Int, String> {
        if (previous == current) return Triple(0, 0, "")
        var head = 0
        val sharedMax = min(previous.length, current.length)
        while (head < sharedMax && previous[head] == current[head]) head++
        var tail = 0
        while (tail < sharedMax - head &&
            previous[previous.length - 1 - tail] == current[current.length - 1 - tail]
        ) tail++
        return Triple(head, previous.length - tail, current.substring(head, current.length - tail))
    }
}
