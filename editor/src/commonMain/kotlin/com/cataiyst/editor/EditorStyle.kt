package com.cataiyst.editor

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The platform's answer to "no extra font padding", supplied per target. */
expect val noFontPaddingPlatformStyle: PlatformTextStyle?

/**
 * The look of an editor surface, supplied by whoever owns the theme.
 *
 * No defaults for the colors on purpose. The app's rule is that state is carried by Material
 * color roles and hex lives in one file; an engine that shipped its own palette would be a
 * second palette nobody noticed, so the caller has to say what each part looks like.
 *
 * [fontFamily] has a default that is not a brand choice: the platform's generic monospace.
 * A shell that has a real mono face (Android's JetBrains Mono, the web's loaded font) passes
 * it in; the kernel stays free of any one platform's font resources.
 */
@Immutable
data class EditorStyle(
    val textColor: Color,
    val gutterColor: Color,
    val caretColor: Color,
    val selectionColor: Color,
    val background: Color,
    val popupBackground: Color,
    val popupContentColor: Color,
    /**
     * What a hit pad shows the finger it accepted.
     *
     * Separate from the chip it spreads over, because the plate is the source's claim about what a
     * run means and the ripple is the kernel's answer to a touch: one is data, the other is feedback,
     * and making the reader pass both down would let a theme change the meaning of a checkbox by
     * changing the colour of a tap.
     */
    val indicationColor: Color,
    /** The plate under the row the caret is on, and the rule between the numbers and the text. */
    val currentLineColor: Color,
    val dividerColor: Color,
    val fontFamily: FontFamily = FontFamily.Monospace,
    val virtualTextColor: Color = textColor.copy(alpha = 0.45f),
    val fontSize: TextUnit = 13.sp,
    val lineHeight: TextUnit = 19.sp,
    val ligatures: Boolean = true,
) {
    /**
     * Ligatures are on by default and switched off by asking the font to stop applying the
     * features, not by picking a different font: the cluster handling in the caret geometry is
     * built for the on case, and turning it off should not change anything else about the row.
     */
    val textStyle: TextStyle = TextStyle(
        fontFamily = fontFamily,
        fontSize = fontSize,
        lineHeight = lineHeight,
        color = textColor,
        platformStyle = noFontPaddingPlatformStyle,
        fontFeatureSettings = if (ligatures) null else "\"liga\" 0, \"calt\" 0",
    )
}
