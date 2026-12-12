package com.cataiyst.editor.state

import com.cataiyst.editor.model.DocumentRange

/**
 * Undo history as a pure value structure: no Compose, no document, no clock of its own.
 *
 * Two kinds of entries live here and they do not mix. A user's typing is what a keyboard undo
 * pops; an external write is not, because taking back a sentence you typed and taking back a change
 * a teammate made are different acts with different questions attached ("did I mean that?" vs
 * "do I accept this handoff?"). External edits are therefore not recorded here at all — the event log
 * is where they belong — and they cannot block the user's own stack.
 *
 * [Entry.range] is where `after` sits in the buffer as it is now (empty for a deletion). Applying
 * an entry is a check plus one splice; [adopt] is what keeps those spans pointing at the same text
 * when something else — an external writer, an undo from another path — splices around them.
 */
class EditorHistory(private val limit: Int = 200) {

    data class Entry(
        val range: DocumentRange,
        val before: String,
        val after: String,
        val source: EditSource,
    )

    private val undoStack = ArrayDeque<Entry>()
    private val redoStack = ArrayDeque<Entry>()

    var canUndo: Boolean = false
        private set
    var canRedo: Boolean = false
        private set

    private var lastAtNanos: Long = 0
    private var lastWasGroupable: Boolean = false

    /**
     * Records one user splice.
     *
     * [applied] is where the replacement now sits; [removed] is the span it replaced (needed
     * because backspacing produces an empty [applied] and still has to merge with the previous
     * backspace). [group] is false when the caller wants one entry per commit.
     */
    fun record(
        applied: DocumentRange,
        removed: DocumentRange,
        before: String,
        after: String,
        source: EditSource,
        atNanos: Long,
        group: Boolean = true,
    ) {
        if (before == after) return
        if (source != EditSource.User) return

        redoStack.clear()

        val last = undoStack.lastOrNull()
        val withinWindow = group && lastWasGroupable && atNanos - lastAtNanos <= GROUP_WINDOW_NANOS
        val merged = if (last != null && withinWindow) merge(last, applied, removed, before, after) else null

        if (merged != null) {
            undoStack.removeLast()
            undoStack.addLast(merged)
        } else {
            undoStack.addLast(Entry(applied, before, after, source))
            while (undoStack.size > limit) undoStack.removeFirst()
        }

        lastAtNanos = atNanos
        lastWasGroupable = group
        canUndo = undoStack.isNotEmpty()
        canRedo = false
    }

    /** Pops the newest user entry; null when there is nothing the keyboard may take back. */
    fun undo(): Entry? {
        val entry = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(entry)
        lastWasGroupable = false
        canUndo = undoStack.isNotEmpty()
        canRedo = true
        return entry
    }

    fun redo(): Entry? {
        val entry = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(entry)
        lastWasGroupable = false
        canUndo = true
        canRedo = redoStack.isNotEmpty()
        return entry
    }

    /** The buffer no longer matches this entry, so it goes back where it came from untouched. */
    fun abandon(entry: Entry) {
        redoStack.removeLastOrNull()
        undoStack.addLast(entry)
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    /** Same for a failed redo: the entry returns to the redo stack, not to the undo stack. */
    fun abandonRedo(entry: Entry) {
        undoStack.removeLastOrNull()
        redoStack.addLast(entry)
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    /**
     * Shifts every recorded span for a splice nobody recorded: an external write, a revert, or an
     * undo applied through another path.
     *
     * Entries wholly after the change move by the delta; an entry the change overlaps is dropped,
     * because "the text is still here" is precisely the assumption the splice broke.
     */
    fun adopt(start: Int, removed: Int, inserted: Int, skip: Entry? = null) {
        val delta = inserted - removed
        if (delta == 0) return

        fun adjust(entry: Entry): Entry? = when {
            entry === skip -> entry
            entry.range.end <= start -> entry
            entry.range.start >= start + removed ->
                entry.copy(range = DocumentRange(entry.range.start + delta, entry.range.end + delta))
            else -> null
        }

        val keptUndo = undoStack.mapNotNull(::adjust)
        undoStack.clear()
        undoStack.addAll(keptUndo)

        val keptRedo = redoStack.mapNotNull(::adjust)
        redoStack.clear()
        redoStack.addAll(keptRedo)

        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    /**
     * The undo stack as plain values, for a journal that outlives the process.
     *
     * Ranges are only meaningful against the text they were recorded for; whoever persists these
     * is responsible for discarding them when the document on disk changed.
     */
    fun snapshot(): List<Entry> = undoStack.toList()

    /** Rebuilds the stack after a process restart. Redo is deliberately not restored. */
    fun restore(entries: List<Entry>) {
        undoStack.clear()
        redoStack.clear()
        entries.takeLast(limit).forEach { undoStack.addLast(it) }
        lastAtNanos = 0
        lastWasGroupable = false
        canUndo = undoStack.isNotEmpty()
        canRedo = false
    }

    private fun merge(
        last: Entry,
        applied: DocumentRange,
        removed: DocumentRange,
        before: String,
        after: String,
    ): Entry? {
        // Typing forward: the next character starts where the previous replacement ended.
        if (last.after.isNotEmpty() && after.isNotEmpty() && applied.start == last.range.end) {
            return last.copy(
                range = DocumentRange(last.range.start, applied.end),
                after = last.after + after,
            )
        }
        // Backspacing repeatedly: each deletion ends at the anchor the previous one left behind.
        if (last.after.isEmpty() && after.isEmpty() && removed.end == last.range.start) {
            return last.copy(
                range = DocumentRange(removed.start, removed.start),
                before = before + last.before,
            )
        }
        return null
    }

    private companion object {
        /** Long enough to swallow a word typed in one breath, short enough to stop at a pause. */
        const val GROUP_WINDOW_NANOS = 500_000_000L
    }
}