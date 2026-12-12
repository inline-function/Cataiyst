package com.cataiyst.web

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import cataiyst.web.generated.resources.Res
import cataiyst.web.generated.resources.jetbrains_mono_regular
import cataiyst.web.generated.resources.maple_cn_fallback
import org.jetbrains.compose.resources.Font as ComposeFont

/**
 * The primary (Latin/code) face for the web shell: JetBrains Mono only.
 *
 * The wasm shell resolves one face per text run, so the default style carries only this face;
 * [scriptAwareAnnotatedString] overrides the CJK runs with the Maple CN face
 * ([cjkFontFamily]) so Chinese stays readable.
 */
@Composable
fun uiFontFamily(): FontFamily = FontFamily(
    ComposeFont(Res.font.jetbrains_mono_regular, FontWeight.Normal),
)

/** The CJK fallback face: Maple CN. */
@Composable
fun cjkFontFamily(): FontFamily = FontFamily(
    ComposeFont(Res.font.maple_cn_fallback, FontWeight.Normal),
)

/** CJK ideographs, compatibility ideographs, extension blocks, CJK punctuation and fullwidth forms. */
internal fun Char.isCjk(): Boolean {
    val cp = code
    return cp in 0x4E00..0x9FFF ||
        cp in 0xF900..0xFAFF ||
        cp in 0x3400..0x4DBF ||
        cp in 0x20000..0x2A6DF ||
        cp in 0x3000..0x303F ||
        cp in 0xFF00..0xFFEF
}

/**
 * Append [s] to this builder, wrapping each CJK run in a span with [cjkFont]. Non-CJK runs are
 * appended unstyled, so they keep whatever style the enclosing scope already set (bold, italic,
 * code colour, and so on); the CJK span only overrides the font family.
 */
internal fun AnnotatedString.Builder.appendScriptAware(s: String, cjkFont: FontFamily) {
    var start = 0
    var i = 0
    val n = s.length
    while (i < n) {
        if (s[i].isCjk()) {
            var j = i
            while (j < n && s[j].isCjk()) j++
            if (i > start) append(s.substring(start, i))
            withStyle(SpanStyle(fontFamily = cjkFont)) {
                append(s.substring(i, j))
            }
            start = j
            i = j
        } else {
            i++
        }
    }
    if (start < n) append(s.substring(start))
}

/**
 * Split [text] into an AnnotatedString whose CJK runs carry the CJK font; the rest inherits
 * the default style (JetBrains Mono). Needed because Compose's FontFamily does not fall back
 * per character on wasm.
 */
@Composable
fun scriptAwareAnnotatedString(text: String): AnnotatedString {
    val cjkFont = cjkFontFamily()
    return buildAnnotatedString {
        appendScriptAware(text, cjkFont)
    }
}
