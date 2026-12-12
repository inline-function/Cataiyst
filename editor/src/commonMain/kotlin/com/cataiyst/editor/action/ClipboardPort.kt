package com.cataiyst.editor.action

/**
 * The system clipboard, behind one method pair.
 *
 * The toolbar's copy button and Ctrl+C must not be two implementations: on Android the editor
 * currently reaches for `LocalClipboardManager`, and a desktop shell would reach for AWT. Both
 * answer this, and both are called from the same action.
 */
interface ClipboardPort {
    fun read(): String?
    fun write(text: String)
}