package com.cataiyst.editor.search

import com.cataiyst.editor.model.DocumentRange

/**
 * What to look for. Kept as data so the model can be tested without a surface, an Android device
 * or a document — the same query drives the phone's find bar and the desktop's later on.
 */
data class FindQuery(
    val text: String,
    val caseSensitive: Boolean = false,
    val regex: Boolean = false,
)

object FindMatches {

    /**
     * Every non-overlapping hit, in buffer order.
     *
     * An invalid regex yields no matches rather than an exception: the user is still typing it,
     * and a half-written `[` must not be treated as a failed command.
     */
    fun of(text: String, query: FindQuery): List<DocumentRange> {
        if (query.text.isEmpty()) return emptyList()
        return if (query.regex) regexMatches(text, query) else literalMatches(text, query)
    }

    private fun literalMatches(text: String, query: FindQuery): List<DocumentRange> {
        val out = ArrayList<DocumentRange>()
        var from = 0
        while (from <= text.length - query.text.length) {
            val index = text.indexOf(query.text, from, ignoreCase = !query.caseSensitive)
            if (index < 0) break
            out += DocumentRange(index, index + query.text.length)
            from = index + query.text.length.coerceAtLeast(1)
        }
        return out
    }

    private fun regexMatches(text: String, query: FindQuery): List<DocumentRange> {
        val options = if (query.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        val regex = runCatching { Regex(query.text, options) }.getOrNull() ?: return emptyList()
        return regex.findAll(text)
            .filter { it.value.isNotEmpty() }
            .map { DocumentRange(it.range.first, it.range.last + 1) }
            .toList()
    }
}