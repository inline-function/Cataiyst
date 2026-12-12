package com.cataiyst.editor

import androidx.compose.ui.text.PlatformTextStyle

/** Android measures rows against the font's own box; the extra padding would double-count it. */
actual val noFontPaddingPlatformStyle: PlatformTextStyle? = PlatformTextStyle(includeFontPadding = false)
