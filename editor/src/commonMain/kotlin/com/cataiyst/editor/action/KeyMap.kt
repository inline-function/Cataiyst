package com.cataiyst.editor.action

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * A key press, translated into behaviour.
 *
 * This is the only place that knows what `Ctrl+Z` means; the action it produces is the same one a
 * menu item or a long-press row produces. Nothing here edits text — [EditorActionHost] does.
 */
object KeyMap {

    /**
     * [commandFor] is the shell's plugin-key lookup. It is consulted only after every built-in
     * mapping has declined the key, so a plugin can never shadow Ctrl+S or an arrow.
     */
    fun actionFor(event: KeyEvent, commandFor: (KeyEvent) -> String? = { null }): EditorAction? {
        if (event.type != KeyEventType.KeyDown) return null
        val builtIn = builtInAction(event)
        if (builtIn != null) return builtIn
        return commandFor(event)?.let { EditorAction.RunCommand(it) }
    }

    private fun builtInAction(event: KeyEvent): EditorAction? {
        val command = event.isCtrlPressed || event.isMetaPressed
        val shift = event.isShiftPressed

        if (command) {
            // Command chords are configurable and live in the app's ShortcutRegistry. Only the
            // word-delete pair stays here: it is a text-editing primitive, not a command.
            return when (event.key) {
                Key.Backspace -> EditorAction.DeleteWord(forward = false)
                Key.Delete -> EditorAction.DeleteWord(forward = true)
                else -> null
            }
        }

        return when (event.key) {
            Key.DirectionLeft -> EditorAction.MoveCaret(CaretUnit.CharBack, shift)
            Key.DirectionRight -> EditorAction.MoveCaret(CaretUnit.CharForward, shift)
            Key.DirectionUp -> EditorAction.MoveCaret(CaretUnit.LineUp, shift)
            Key.DirectionDown -> EditorAction.MoveCaret(CaretUnit.LineDown, shift)
            Key.MoveHome -> EditorAction.MoveCaret(CaretUnit.LineStart, shift)
            Key.MoveEnd -> EditorAction.MoveCaret(CaretUnit.LineEnd, shift)
            Key.Tab -> EditorAction.CompletionAccept
            Key.Escape -> EditorAction.Dismiss
            else -> null
        }
    }
}