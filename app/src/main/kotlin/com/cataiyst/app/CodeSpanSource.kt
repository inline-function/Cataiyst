package com.cataiyst.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.SpanStyle
import com.cataiyst.editor.highlight.Languages
import com.cataiyst.editor.highlight.LexerSpanSource
import com.cataiyst.editor.highlight.SpanSource

/**
 * The code colouring a path gets, in the app's own colour roles.
 *
 * Colours come from the scheme rather than a theme of their own so a highlighter cannot disagree
 * with the rest of the surface about what "important" looks like. Unknown extensions stay plain:
 * guessing a language is how a README ends up coloured like Java.
 */
@Composable
internal fun rememberCodeSpanSource(path: String): SpanSource {
    val scheme = MaterialTheme.colorScheme
    val spec = remember(path) { Languages.forPath(path) }
    return remember(spec, scheme) {
        if (spec == null) {
            SpanSource.None
        } else {
            LexerSpanSource(
                spec = spec,
                keyword = SpanStyle(color = scheme.primary),
                string = SpanStyle(color = scheme.tertiary),
                comment = SpanStyle(color = scheme.onSurfaceVariant),
                number = SpanStyle(color = scheme.secondary),
            )
        }
    }
}