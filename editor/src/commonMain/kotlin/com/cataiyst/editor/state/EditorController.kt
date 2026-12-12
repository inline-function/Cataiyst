package com.cataiyst.editor.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cataiyst.editor.layout.Row
import com.cataiyst.editor.layout.RowSegment
import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.model.EditorDocument
import com.cataiyst.editor.structure.FoldRegion
import kotlin.time.TimeSource

/**
 * Everything the editor knows right now: where the caret is, what is selected, what the input
 * method is still composing.
 *
 * The document is the only text store, and every change to it leaves through [edit] or
 * [replaceLineFromIme] as an event. That is what lets the app treat an edit in this file the
 * same way it treats an edit from outside: one event, one owner, one place to decide whether it
 * belongs in the project log.
 */
class EditorController(initialText: String = "") {

    val document = EditorDocument(initialText)

    var caret by mutableIntStateOf(0)
        private set

    /** -1 means no selection; otherwise the caret is the far end of a range anchored here. */
    var anchor by mutableIntStateOf(-1)
        private set

    var composition by mutableStateOf<DocumentRange?>(null)
        private set

    /**
     * Which regions are collapsed, keyed by the line that owns them and holding the last line it
     * hides.
     *
     * View state and not document state: folding hides text, it does not change it, and a second
     * reader of the same file — including an external writer — must not inherit how this
     * one chose to look at it. Nothing here reaches the event log.
     *
     * The value is the end of the region rather than a flag because a fold keyed on a line number
     * is only honest while that number still means the same span. An edit that moved the closing
     * line makes [FoldRegion.stillCovers] false, and the region shows unfolded rather than hiding
     * lines nobody collapsed.
     *
     * The hidden range is `anchor + 1..end` by the convention every [FoldRegion] is built to; the
     * anchor itself is never hidden, since it is what the fold is a fold *of*.
     */
    var folds by mutableStateOf(emptyMap<Int, Int>())
        private set

    private val listeners = mutableListOf<(EditorEvent) -> Unit>()
    private val history = EditorHistory()
    private val clockStart = TimeSource.Monotonic.markNow()

    /** Mirrors the history's plain flags so a toolbar can recompose when they change. */
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private fun nowNanos(): Long = clockStart.elapsedNow().inWholeNanoseconds

    private fun syncHistory() {
        canUndo = history.canUndo
        canRedo = history.canRedo
        // One owner, not multicast: the journal is the only thing that persists this stack.
        onHistoryChanged?.invoke(history.snapshot())
    }

    /**
     * Told after every stack change, so a journal can outlive the process. Ranges are only valid
     * for the text they were recorded against; the caller owns the hash guard.
     */
    var onHistoryChanged: ((List<EditorHistory.Entry>) -> Unit)? = null

    fun historySnapshot(): List<EditorHistory.Entry> = history.snapshot()

    fun restoreHistory(entries: List<EditorHistory.Entry>) {
        history.restore(entries)
        syncHistory()
    }

    private val rowsByLine = HashMap<Int, Row>()
    private var rowsRevision = -1L

    val lineCount: Int get() = document.lineCount
    val caretLine: Int get() = document.lineOf(caret)
    val caretColumn: Int get() = caret - document.startOf(caretLine)

    val selection: DocumentRange?
        get() = if (anchor >= 0 && anchor != caret) DocumentRange.between(anchor, caret) else null

    val hasSelection: Boolean get() = selection != null

    fun addListener(block: (EditorEvent) -> Unit) {
        listeners += block
    }

    fun removeListener(block: (EditorEvent) -> Unit) {
        listeners -= block
    }

    /**
     * The row for a line, rebuilt whenever the document moved on.
     *
     * Rows are thrown away wholesale rather than patched, but the layout cache behind this keys
     * on the row's signature, so an edit on line 40 costs the layout of line 40 and nothing
     * else. Rebuilding cheap objects to keep a cache keyed on content is the trade this makes.
     */
    fun rowAt(index: Int): Row {
        if (rowsRevision != document.revision) {
            rowsByLine.clear()
            rowsRevision = document.revision
        }
        return rowsByLine.getOrPut(index) {
            val text = document.lineText(index)
            val start = document.startOf(index)
            Row(index, listOf(RowSegment.Text(DocumentRange.of(start, text.length), text)), document.revision)
        }
    }

    fun selectedText(): String = selection?.let(document::slice).orEmpty()

    fun isFolded(region: FoldRegion): Boolean = folds[region.anchor] == region.to

    fun toggleFold(region: FoldRegion) {
        if (isFolded(region)) {
            folds = folds - region.anchor
            return
        }
        folds = folds + (region.anchor to region.to)
        // Collapsing a region from under a caret that is inside it would leave the reader typing
        // into text they cannot see. The caret goes back to the line they just collapsed.
        if (region.contains(document.lineOf(caret))) {
            caret = document.endOf(region.anchor)
            anchor = -1
            emit(EditorEvent.CaretMoved(caret, selection))
        }
    }

    /**
     * Opens the fold hiding a line, if there is one.
     *
     * A caret, a selection or a jump target that lands inside a collapsed region expands it first.
     * The alternative is a caret the reader cannot see being moved by the keys they are pressing,
     * which reads as the editor having lost the plot.
     */
    private fun unfoldCovering(line: Int) {
        val anchor = folds.keys.firstOrNull { line in (it + 1)..(folds.getValue(it)) } ?: return
        folds = folds - anchor
    }

    fun setCaret(offset: Int, extend: Boolean = false) {
        val clamped = offset.coerceIn(0, document.length)
        unfoldCovering(document.lineOf(clamped))
        if (clamped == caret && (extend == hasSelection)) return
        when {
            !extend -> anchor = -1
            anchor < 0 -> anchor = caret
        }
        caret = clamped
        emit(EditorEvent.CaretMoved(caret, selection))
    }

    fun selectAll() {
        anchor = 0
        caret = document.length
        emit(EditorEvent.CaretMoved(caret, selection))
    }

    fun clearSelection() {
        if (anchor < 0) return
        anchor = -1
        emit(EditorEvent.CaretMoved(caret, selection))
    }

    fun type(text: String, source: EditSource = EditSource.User) {
        if (text.isEmpty()) return
        selection?.let { replace(it, "", source) }
        replace(DocumentRange(caret, caret), text, source)
    }

    fun deleteBackward(count: Int = 1) {
        selection?.let {
            replace(it, "", EditSource.User)
            return
        }
        if (caret == 0) return
        replace(DocumentRange((caret - count).coerceAtLeast(0), caret), "", EditSource.User, caretAfter = false)
    }

    fun deleteForward(count: Int = 1) {
        selection?.let {
            replace(it, "", EditSource.User)
            return
        }
        if (caret >= document.length) return
        replace(DocumentRange(caret, (caret + count).coerceAtMost(document.length)), "", EditSource.User, caretAfter = false)
    }

    /**
     * Backspace at the start of a line joins it with the one above.
     *
     * The IME channel is a single line with nothing before the caret, so the delete key it sends
     * at column 0 is a no-op — the newline between the lines is the character the reader meant.
     */
    fun joinWithPreviousLine() {
        if (selection != null || composition != null) return
        val line = caretLine
        if (line == 0) return
        val start = document.startOf(line)
        if (caret != start) return
        replace(DocumentRange(document.endOf(line - 1), start), "", EditSource.User, caretAfter = false)
    }

    /** Splices [replacement] over [range] and tells everyone about it. */
    fun replace(
        range: DocumentRange,
        replacement: String,
        source: EditSource,
        caretAfter: Boolean = true,
        record: Boolean = true,
        adoptHistory: Boolean = true,
        /** False for a command (replace, paste-as-command): it must not merge with typing. */
        group: Boolean = true,
    ) {
        val before = document.slice(range)
        if (before == replacement && !range.empty) return
        val applied = document.replace(range, replacement)
        composition = null
        anchor = -1
        if (caretAfter) caret = applied.end.coerceIn(0, document.length) else caret = applied.start.coerceIn(0, document.length)
        // An undo/redo applies an entry that is already off the stack; shifting the rest for it is
        // right, but the entry in flight must not be shifted out from under itself.
        if (adoptHistory) history.adopt(range.start, range.length, replacement.length)
        if (record) {
            history.record(applied, range, before, replacement, source, nowNanos(), group = group)
        }
        // adopt() may have shifted spans even when nothing was recorded, so the journal is told
        // on every splice, not only on user ones.
        syncHistory()
        emit(EditorEvent.TextChanged(applied, before, replacement, source))
        emit(EditorEvent.CaretMoved(caret, selection))
    }

    /**
     * Takes back the newest user edit. External and system splices are not on this stack: a keyboard
     * undo answers "did I mean that", and a teammate's write is a different question.
     *
     * The entry is applied only if the buffer still holds the text it put there. A stale range
     * means something outside rewrote that spot; splicing the old text at an address that no longer holds
     * it would damage text nobody asked about, so the entry is abandoned instead.
     */
    fun undo(): Boolean {
        val entry = history.undo() ?: return false
        if (document.slice(entry.range) != entry.after) {
            history.abandon(entry)
            syncHistory()
            return false
        }
        replace(entry.range, entry.before, EditSource.System, caretAfter = false, record = false, adoptHistory = false)
        history.adopt(entry.range.start, entry.range.length, entry.before.length, skip = entry)
        setCaret(entry.range.start + entry.before.length)
        syncHistory()
        return true
    }

    fun redo(): Boolean {
        val entry = history.redo() ?: return false
        val from = DocumentRange(entry.range.start, entry.range.start + entry.before.length)
        if (document.slice(from) != entry.before) {
            history.abandonRedo(entry)
            syncHistory()
            return false
        }
        replace(from, entry.after, EditSource.System, caretAfter = false, record = false, adoptHistory = false)
        history.adopt(from.start, from.length, entry.after.length, skip = entry)
        setCaret(from.start + entry.after.length)
        syncHistory()
        return true
    }

    /**
     * Admits what the input method just produced.
     *
     * The IME channel is a single line, so it hands back a whole line rather than a delta, and
     * [spliceOf] is what turns that back into the one edit that actually happened. The caret is
     * then re-derived from the column the input method reports, because a paste can change the
     * line count under it and the surface will reseed the channel on the next pass.
     */
    fun replaceLineFromIme(
        line: Int,
        text: String,
        column: Int,
        imeComposition: Pair<Int, Int>?,
    ) {
        val previous = document.lineText(line)
        val lineStart = document.startOf(line)
        composition = imeComposition?.let { DocumentRange(lineStart + it.first, lineStart + it.second) }
        if (previous == text) {
            // A delete on an empty line arrives here as "same empty line": the newline above it is
            // the character the reader meant, so join rather than report a caret move.
            if (text.isEmpty() && line > 0 && column == 0) joinWithPreviousLine()
            else {
                caret = (lineStart + column).coerceIn(0, document.length)
                anchor = -1
                emit(EditorEvent.CaretMoved(caret, selection))
            }
            return
        }
        val (head, removedEnd, inserted) = document.spliceOf(previous, text)
        val start = lineStart + head
        val removed = DocumentRange(start, start + removedEnd - head)
        val applied = document.replace(removed, inserted)
        caret = (start + column - head).coerceIn(0, document.length)
        anchor = -1
        val newStart = document.startOf(document.lineOf(caret))
        composition = imeComposition?.let { DocumentRange(newStart + it.first, newStart + it.second) }
        history.adopt(removed.start, removed.length, inserted.length)
        history.record(
            applied,
            removed,
            previous.substring(head, removedEnd),
            inserted,
            EditSource.User,
            nowNanos(),
        )
        syncHistory()
        emit(EditorEvent.TextChanged(applied, previous.substring(head, removedEnd), inserted, EditSource.User))
        emit(EditorEvent.CaretMoved(caret, selection))
    }

    /** Replaces the caret and composition from a channel that was reseeded for another line. */
    fun syncFromChannel(line: Int, column: Int, imeComposition: Pair<Int, Int>?) {
        val start = document.startOf(line)
        caret = (start + column).coerceIn(0, document.length)
        anchor = -1
        composition = imeComposition?.let { DocumentRange(start + it.first, start + it.second) }
        emit(EditorEvent.CaretMoved(caret, selection))
    }

    private fun emit(event: EditorEvent) {
        listeners.toList().forEach { it(event) }
    }
}
