package com.cataiyst.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import com.cataiyst.editor.EditorStyle

/** The editor's palette, read off the same color roles the rest of the page uses. */
@Composable
fun editorStyle(ligatures: Boolean = true, fontFamily: FontFamily = FontFamily.Monospace): EditorStyle {
    val scheme = MaterialTheme.colorScheme
    return EditorStyle(
        textColor = scheme.onSurface,
        gutterColor = scheme.onSurfaceVariant.copy(alpha = 0.55f),
        caretColor = scheme.primary,
        selectionColor = scheme.primary.copy(alpha = 0.38f),
        background = scheme.surfaceContainerLow,
        popupBackground = scheme.surfaceContainerHigh,
        popupContentColor = scheme.onSurface,
        fontFamily = fontFamily,
        indicationColor = scheme.primary.copy(alpha = 0.32f),
        currentLineColor = scheme.surfaceContainer,
        dividerColor = scheme.outlineVariant,
        ligatures = ligatures,
    )
}
