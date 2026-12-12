package com.cataiyst.editor.action

import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.state.EditSource
import com.cataiyst.editor.state.EditorController

/**
 * The one place an [EditorAction] becomes a change.
 *
 * A shell translates a key press or a gesture into an action and stops there; everything about
 * *what the action means* — where a word starts, how a line moves, whether an indent applies to a
 * selection — lives here. That is the difference between two UIs and two editors.
 *
 * Returning `false` means "this host does not own that one", never "I silently did nothing":
 * saving, finding and opening files belong to the shell, folding and completion to the surface.
 */
class EditorActionHost(
    val controller: EditorController,
    private val clipboard: ClipboardPort,
    private val indentUnit: String = "    ",
) {

    fun perform(action: EditorAction): Boolean = when (action) {
        is EditorAction.MoveCaret -> moveCaret(action.unit, action.extend)
        EditorAction.SelectAll -> { controller.selectAll(); true }
        EditorAction.Copy -> copy()
        EditorAction.Cut -> cut()
        EditorAction.Paste -> paste()
        is EditorAction.DeleteWord -> { deleteWord(action.forward); true }
        EditorAction.Indent -> { indent(); true }
        EditorAction.Outdent -> { outdent(); true }
        EditorAction.DuplicateLine -> { duplicateLine(); true }
        is EditorAction.MoveLine -> moveLine(action.up)
        EditorAction.Undo -> controller.undo()
        EditorAction.Redo -> controller.redo()
        else -> false
    }

    private fun moveCaret(unit: CaretUnit, extend: Boolean): Boolean {
        val document = controller.document
        val text = document.text()
        val selection = controller.selection

        if (!extend && selection != null) {
            val collapsed = when (unit) {
                CaretUnit.CharBack, CaretUnit.WordBack, CaretUnit.LineUp,
                CaretUnit.LineStart, CaretUnit.DocStart,
                -> selection.start
                else -> selection.end
            }
            controller.setCaret(collapsed)
            return true
        }

        val caret = controller.caret
        val target = when (unit) {
            CaretUnit.CharBack -> (caret - 1).coerceAtLeast(0)
            CaretUnit.CharForward -> (caret + 1).coerceAtMost(document.length)
            CaretUnit.WordBack -> wordStart(text, caret)
            CaretUnit.WordForward -> wordEnd(text, caret)
            CaretUnit.LineUp -> vertical(caret, -1)
            CaretUnit.LineDown -> vertical(caret, 1)
            CaretUnit.LineStart -> document.startOf(document.lineOf(caret))
            CaretUnit.LineEnd -> document.endOf(document.lineOf(caret))
            CaretUnit.DocStart -> 0
            CaretUnit.DocEnd -> document.length
        }
        controller.setCaret(target, extend)
        return true
    }

    /** Same column on the neighbouring line, clamped to that line's length, as every editor does. */
    private fun vertical(caret: Int, delta: Int): Int {
        val document = controller.document
        val line = document.lineOf(caret)
        val target = line + delta
        if (target !in 0 until document.lineCount) return caret
        val column = caret - document.startOf(line)
        return document.startOf(target) + column.coerceAtMost(document.lineText(target).length)
    }

    private fun copy(): Boolean {
        val text = controller.selection?.let(controller.document::slice)
            ?: controller.document.lineText(controller.caretLine)
        clipboard.write(text)
        return true
    }

    private fun cut(): Boolean {
        val document = controller.document
        val selection = controller.selection
        if (selection != null) {
            clipboard.write(document.slice(selection))
            controller.replace(selection, "", EditSource.User)
            return true
        }
        val line = controller.caretLine
        val start = document.startOf(line)
        val end = (document.endOf(line) + 1).coerceAtMost(document.length)
        clipboard.write(document.lineText(line))
        controller.replace(DocumentRange(start, end), "", EditSource.User)
        return true
    }

    private fun paste(): Boolean {
        val text = clipboard.read() ?: return true
        if (text.isEmpty()) return true
        controller.type(text)
        return true
    }

    private fun deleteWord(forward: Boolean) {
        val document = controller.document
        val selection = controller.selection
        if (selection != null) {
            controller.replace(selection, "", EditSource.User)
            return
        }
        val caret = controller.caret
        val text = document.text()
        val range = if (forward) {
            DocumentRange(caret, wordEnd(text, caret))
        } else {
            DocumentRange(wordStart(text, caret), caret)
        }
        if (range.empty) return
        controller.replace(range, "", EditSource.User, caretAfter = false)
    }

    private fun indent() {
        val document = controller.document
        val selection = controller.selection
        val caretLine = controller.caretLine
        val first = document.lineOf(selection?.start ?: controller.caret)
        val last = document.lineOf(selection?.end ?: controller.caret)
        val column = controller.caret - document.startOf(caretLine)

        for (line in last downTo first) {
            val at = document.startOf(line)
            controller.replace(DocumentRange(at, at), indentUnit, EditSource.User, caretAfter = false)
        }
        controller.setCaret((document.startOf(caretLine) + column + indentUnit.length).coerceAtMost(document.length))
    }

    private fun outdent() {
        val document = controller.document
        val selection = controller.selection
        val caretLine = controller.caretLine
        val first = document.lineOf(selection?.start ?: controller.caret)
        val last = document.lineOf(selection?.end ?: controller.caret)
        val column = controller.caret - document.startOf(caretLine)
        var removedOnCaretLine = 0

        for (line in last downTo first) {
            val start = document.startOf(line)
            val text = document.lineText(line)
            var remove = 0
            while (remove < text.length && remove < indentUnit.length && text[remove] == ' ') remove++
            if (remove == 0 && text.startsWith("\t")) remove = 1
            if (remove == 0) continue
            if (line == caretLine) removedOnCaretLine = remove
            controller.replace(DocumentRange(start, start + remove), "", EditSource.User, caretAfter = false)
        }
        controller.setCaret(
            (document.startOf(caretLine) + (column - removedOnCaretLine).coerceAtLeast(0))
                .coerceAtMost(document.length),
        )
    }

    private fun duplicateLine() {
        val document = controller.document
        val line = controller.caretLine
        val column = controller.caret - document.startOf(line)
        val text = document.lineText(line)

        if (line + 1 < document.lineCount) {
            val at = document.startOf(line + 1)
            controller.replace(DocumentRange(at, at), text + "\n", EditSource.User, caretAfter = false)
            controller.setCaret((at + text.length + 1 + column).coerceAtMost(document.length))
        } else {
            val at = document.length
            controller.replace(DocumentRange(at, at), "\n" + text, EditSource.User, caretAfter = false)
            controller.setCaret((at + 1 + column).coerceAtMost(document.length))
        }
    }

    private fun moveLine(up: Boolean): Boolean {
        val document = controller.document
        val line = controller.caretLine
        val column = controller.caret - document.startOf(line)

        if (up) {
            if (line == 0) return false
            val start = document.startOf(line - 1)
            val current = document.lineText(line)
            val previous = document.lineText(line - 1)
            controller.replace(
                DocumentRange(start, document.endOf(line)),
                current + "\n" + previous,
                EditSource.User,
                caretAfter = false,
            )
            controller.setCaret(start + column)
            return true
        }

        if (line >= document.lineCount - 1) return false
        val start = document.startOf(line)
        val current = document.lineText(line)
        val next = document.lineText(line + 1)
        controller.replace(
            DocumentRange(start, document.endOf(line + 1)),
            next + "\n" + current,
            EditSource.User,
            caretAfter = false,
        )
        controller.setCaret(start + next.length + 1 + column)
        return true
    }

    private fun isWordChar(char: Char): Boolean = char.isLetterOrDigit() || char == '_'

    /** Where the word before [from] starts: skip separators, then the word itself. */
    private fun wordStart(text: String, from: Int): Int {
        var index = from.coerceIn(0, text.length)
        while (index > 0 && !isWordChar(text[index - 1])) index--
        while (index > 0 && isWordChar(text[index - 1])) index--
        return index
    }

    /** Where the next word after [from] ends; a run of separators is skipped first. */
    private fun wordEnd(text: String, from: Int): Int {
        var index = from.coerceIn(0, text.length)
        while (index < text.length && !isWordChar(text[index])) index++
        while (index < text.length && isWordChar(text[index])) index++
        return index
    }
}