package com.cataiyst.editor.action

/**
 * A thing the editor can be asked to do, in the words of the behaviour and not of an input device.
 *
 * A keyboard shortcut and a long-press menu item are both *translators*: they produce one of these
 * and hand it to [EditorActionHost]. Nothing in this file knows what a `Key` or a `PointerInput` is,
 * which is what lets the phone and the desktop share the same editing behaviour instead of each
 * growing its own copy.
 */
sealed interface EditorAction {

    data class MoveCaret(val unit: CaretUnit, val extend: Boolean = false) : EditorAction

    data object SelectAll : EditorAction
    data object Copy : EditorAction
    data object Cut : EditorAction
    data object Paste : EditorAction

    /** Ctrl+Backspace / Ctrl+Delete. A selection, if any, is what gets deleted. */
    data class DeleteWord(val forward: Boolean) : EditorAction

    data object Indent : EditorAction
    data object Outdent : EditorAction

    data object DuplicateLine : EditorAction
    data class MoveLine(val up: Boolean) : EditorAction

    data object Undo : EditorAction
    data object Redo : EditorAction

    /** Handled by the shell: it owns the workspace, the history file and the panels. */
    data object Save : EditorAction
    data object Find : EditorAction
    data object GoToLine : EditorAction
    data object QuickOpen : EditorAction

    /**
     * A key a plugin claimed, already resolved to its command id.
     *
     * The editor does not know what the command does: it carries the id to the shell, which is the
     * same place every other shell-owned action lands.
     */
    data class RunCommand(val id: String) : EditorAction

    /** Handled by the surface: it owns hit testing and the fold chips. */
    data object ToggleFold : EditorAction
    data object CompletionAccept : EditorAction
    data object Dismiss : EditorAction
}

/**
 * Which way a caret move goes, and how far.
 *
 * Page and viewport-dependent motions are deliberately absent: "one page" is a fact about a
 * surface, not about a document, so the surface implements it instead of pretending to know.
 */
enum class CaretUnit {
    CharBack,
    CharForward,
    WordBack,
    WordForward,
    LineUp,
    LineDown,
    LineStart,
    LineEnd,
    DocStart,
    DocEnd,
}