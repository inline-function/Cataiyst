package com.cataiyst.editor

import androidx.compose.ui.text.PlatformTextStyle

/** The browser text engine has no font-padding concept; the style itself carries the box. */
actual val noFontPaddingPlatformStyle: PlatformTextStyle? = null
