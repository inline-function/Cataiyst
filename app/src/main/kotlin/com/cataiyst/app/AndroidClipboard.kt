package com.cataiyst.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.cataiyst.editor.action.ClipboardPort

/**
 * The Android side of the editor's clipboard port.
 *
 * The toolbar's copy button and Ctrl+C must call the same action; this is only how the action
 * reaches the system clipboard. A desktop shell supplies the AWT-backed one.
 */
@Composable
internal fun rememberClipboardPort(): ClipboardPort {
    val manager = LocalClipboardManager.current
    return remember(manager) {
        object : ClipboardPort {
            override fun read(): String? = manager.getText()?.text
            override fun write(text: String) = manager.setText(AnnotatedString(text))
        }
    }
}