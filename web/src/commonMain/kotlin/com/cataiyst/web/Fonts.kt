package com.cataiyst.web

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import cataiyst.web.generated.resources.Res
import cataiyst.web.generated.resources.jetbrains_mono_regular
import cataiyst.web.generated.resources.maple_cn_fallback
import org.jetbrains.compose.resources.Font as ComposeFont

/**
 * The interface face for the web shell.
 *
 * Compose's FontFamily does not fall back per character on wasm: it uses one resolved face for
 * the whole run. So the default style carries only JetBrains Mono ([uiFontFamily]); callers that
 * render text through [scriptAwareAnnotatedString] override the CJK runs with the Maple CN face
 * ([cjkFontFamily]) so Chinese stays readable.
 */
@androidx.compose.runtime.Composable
internal fun interfaceTypography(): Typography {
    val family = uiFontFamily()
    val default = Typography()
    return Typography(
        displayLarge = default.displayLarge.copy(fontFamily = family),
        displayMedium = default.displayMedium.copy(fontFamily = family),
        displaySmall = default.displaySmall.copy(fontFamily = family),
        headlineLarge = default.headlineLarge.copy(fontFamily = family),
        headlineMedium = default.headlineMedium.copy(fontFamily = family),
        headlineSmall = default.headlineSmall.copy(fontFamily = family),
        titleLarge = default.titleLarge.copy(fontFamily = family),
        titleMedium = default.titleMedium.copy(fontFamily = family),
        titleSmall = default.titleSmall.copy(fontFamily = family),
        bodyLarge = default.bodyLarge.copy(fontFamily = family),
        bodyMedium = default.bodyMedium.copy(fontFamily = family),
        bodySmall = default.bodySmall.copy(fontFamily = family),
        labelLarge = default.labelLarge.copy(fontFamily = family),
        labelMedium = default.labelMedium.copy(fontFamily = family),
        labelSmall = default.labelSmall.copy(fontFamily = family),
    )
}

/** The same chain for the editor: JB Mono for code, with CJK still legible in comments. */
@androidx.compose.runtime.Composable
internal fun editorFontFamily(): FontFamily = FontFamily(
    ComposeFont(Res.font.jetbrains_mono_regular, FontWeight.Normal),
    ComposeFont(Res.font.maple_cn_fallback, FontWeight.Normal),
)
