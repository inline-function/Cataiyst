package com.cataiyst.editor.highlight

import androidx.compose.ui.text.SpanStyle

/**
 * One language's line-local vocabulary: enough to colour identifiers, literals and comments
 * without a parser.
 *
 * Deliberately not a lexer for a grammar. A tree that does not exist yet cannot be consulted, and
 * a half-parser would be wrong in ways a reader cannot predict. This table answers one question per
 * character run — keyword, literal, comment, number — and stops. Block comments and multi-line
 * strings are recognised only when they open and close on the same line; the rest of the run is
 * coloured to the end of the line, which is the one visible approximation.
 */
data class LanguageSpec(
    val keywords: Set<String> = emptySet(),
    val lineComments: List<String> = listOf("//"),
    val blockComment: Pair<String, String>? = "/*" to "*/",
    val strings: List<Char> = listOf('"'),
    val charLiterals: Boolean = false,
    val numbers: Boolean = true,
)

class LexerSpanSource(
    private val spec: LanguageSpec,
    private val keyword: SpanStyle,
    private val string: SpanStyle,
    private val comment: SpanStyle,
    private val number: SpanStyle,
) : SpanSource {

    override fun spansFor(line: Int, lineStart: Int, text: String): List<BufferSpan> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<BufferSpan>()
        var i = 0
        while (i < text.length) {
            val char = text[i]

            val commentAt = spec.lineComments.firstOrNull { text.startsWith(it, i) }
            if (commentAt != null) {
                out += span(lineStart, i, text.length, comment)
                break
            }

            val block = spec.blockComment
            if (block != null && text.startsWith(block.first, i)) {
                val close = text.indexOf(block.second, i + block.first.length)
                val end = if (close < 0) text.length else close + block.second.length
                out += span(lineStart, i, end, comment)
                i = end
                continue
            }

            if (char in spec.strings || (spec.charLiterals && char == '\'')) {
                var end = i + 1
                var escaped = false
                while (end < text.length) {
                    val c = text[end]
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == char) {
                        end++
                        break
                    }
                    end++
                }
                out += span(lineStart, i, end, string)
                i = end
                continue
            }

            if (spec.numbers && char.isDigit()) {
                var end = i + 1
                while (end < text.length && isNumberPart(text[end])) end++
                out += span(lineStart, i, end, number)
                i = end
                continue
            }

            if (char.isLetter() || char == '_') {
                var end = i + 1
                while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_')) end++
                if (text.substring(i, end) in spec.keywords) out += span(lineStart, i, end, keyword)
                i = end
                continue
            }

            i++
        }
        return out
    }

    private fun span(lineStart: Int, from: Int, to: Int, style: SpanStyle) =
        BufferSpan(lineStart + from, lineStart + to, style)

    /** `0xFF`, `1_000`, `3.5f`, `12L`: one run while it still reads as part of a number. */
    private fun isNumberPart(c: Char): Boolean =
        c.isLetterOrDigit() || c == '.' || c == '_' || c == 'x' || c == 'X'
}