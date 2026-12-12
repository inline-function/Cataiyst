package com.cataiyst.editor.state

import com.cataiyst.editor.model.DocumentRange

/**
 * What the kernel reports outward.
 *
 * This is the seam the app plugs into: a save, an undo entry and a task's file lease all want
 * to know that text changed and who caused it, and none of them should have to poll.
 */
sealed interface EditorEvent {
    /** An edit that has already been applied. [before] is what was removed, [after] what took its place. */
    data class TextChanged(val range: DocumentRange, val before: String, val after: String, val source: EditSource) : EditorEvent

    /** Caret or selection moved without the text changing. */
    data class CaretMoved(val caret: Int, val selection: DocumentRange?) : EditorEvent

    /** The caret left the visible area and the surface should follow it. */
    data class CaretScrolled(val line: Int) : EditorEvent
}

/**
 * Who caused an edit.
 *
 * Not decoration: undo is scoped by it. An entry written outside the keyboard is not yours to take back
 * with a keystroke, and the only way to know that at undo time is to have said it at edit time.
 */
enum class EditSource { User, External, System }
