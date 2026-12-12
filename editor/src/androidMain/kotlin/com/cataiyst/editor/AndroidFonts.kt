package com.cataiyst.editor

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/**
 * The one monospace face the editor uses on Android. Terminal output and diffs are the same
 * voice as the code being edited, so they ask for this instead of the platform's generic
 * monospace. The web target loads the same two weights through its own font resources.
 */
val JetBrainsMono: FontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)
