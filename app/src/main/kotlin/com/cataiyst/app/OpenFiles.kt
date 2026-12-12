package com.cataiyst.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.state.EditSource
import com.cataiyst.editor.state.EditorController

/**
 * One workspace file this page has open, and the two texts it is standing between: [disk], what the
 * workspace holds, and the controller's buffer, what the reader holds. Whether those differ is the
 * whole of the dirty question.
 *
 * It lives here rather than in [FileTab]'s remembered state because `*` is asked from three places
 * at once — the tab strip, the tree row, the save button — and because a tab that is not the active
 * one leaves the composition entirely. An editor remembered inside the tab used to leave with it,
 * taking unsaved text nobody had been asked to throw away.
 */
internal class FileBuffer(diskText: String, journal: EditorJournal? = null) {

    val controller = EditorController(diskText)

    init {
        if (journal != null) {
            journal.restore(controller)
            controller.onHistoryChanged = { entries -> journal.save(controller.document.text(), entries) }
        }
    }

    /** What the workspace has for this path, as of the read that made this or a write that landed. */
    var disk by mutableStateOf(diskText)
        private set

    fun text(): String = controller.document.text()

    val isDirty: Boolean get() = controller.document.isDirty

    /**
     * Text that landed on disk while this buffer had unsaved edits of its own.
     *
     * Kept rather than applied: the user's unsaved text is the thing they were looking at when
     * something outside the buffer wrote, and overwriting it silently is the one failure a buffer
     * must not have. The tab asks which side wins.
     */
    var conflictText by mutableStateOf<String?>(null)
        private set

    /**
     * A write from outside this buffer: the local server, a guest command, or a revert that went
     * through the workspace.
     *
     * An identical write is not an edit — that is the user's own save coming back through the
     * workspace — so it only refreshes [disk]. A write to a clean buffer is applied with
     * [EditSource.External], which keeps it out of the user's undo stack while still marking the
     * text as not-typed-here.
     */
    fun applyExternal(text: String) {
        if (text == controller.document.text()) {
            disk = text
            return
        }
        if (isDirty) {
            conflictText = text
            return
        }
        controller.replace(
            DocumentRange(0, controller.document.length),
            text,
            EditSource.External,
            caretAfter = false,
            record = false,
        )
        disk = text
        controller.document.markSaved()
        conflictText = null
    }

    /** The disk wins: apply what was written and treat the buffer as saved. */
    fun acceptDisk() {
        val text = conflictText ?: return
        controller.replace(
            DocumentRange(0, controller.document.length),
            text,
            EditSource.System,
            caretAfter = false,
            record = false,
        )
        disk = text
        controller.document.markSaved()
        conflictText = null
    }

    /** The buffer wins: forget the incoming text, leave the `*` where it is. */
    fun keepMine() {
        conflictText = null
    }

    /** Only ever called with a write that actually landed, or the tab still says it is dirty. */
    fun markSaved(text: String) {
        disk = text
        controller.document.markSaved()
    }

    /**
     * Back to the workspace's text.
     *
     * The trip through [EditorController.replace] is a splice like any other, so it is reported as a
     * [EditSource.System] edit and the buffer is anchored again afterwards: discarding is not an
     * edit, and a flag that called it one would keep the `*` up over text that matches the file.
     */
    fun revert() {
        val document = controller.document
        controller.replace(DocumentRange(0, document.length), disk, EditSource.System, caretAfter = false)
        document.markSaved()
    }
}

/** The buffers open in tabs, keyed by workspace path. */
internal class OpenFiles(private val journalFor: ((String) -> EditorJournal?)? = null) {

    private val buffers = mutableStateMapOf<String, FileBuffer>()

    /** Null while the file is still being read, and forever for a path that is not readable text. */
    fun of(path: String): FileBuffer? = buffers[path]

    fun open(path: String, text: String): FileBuffer =
        buffers.getOrPut(path) { FileBuffer(text, journalFor?.invoke(path)) }

    fun isDirty(path: String): Boolean = of(path)?.isDirty == true

    /** A write to some path, whether or not that path is open. Closing the gap is the point. */
    fun applyExternal(path: String, text: String) {
        of(path)?.applyExternal(text)
    }

    /**
     * Closing forgets the buffer, so unsaved text goes with it. Nothing warns about that yet — the
     * save-or-discard question a close is supposed to ask is the next step.
     */
    fun close(path: String) {
        buffers -= path
    }
}
