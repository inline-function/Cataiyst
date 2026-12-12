package com.cataiyst.editor.completion

/**
 * The identifiers already in a buffer, in the order a completion popup wants them.
 *
 * This is not an index and does not pretend to be one: a file is small enough to scan when it
 * changes, and the answer is only ever offered for a prefix the reader already typed. Order is
 * first appearance, because that is the order the file itself uses when it introduces a name.
 */
object DocumentWords {

    fun of(text: String, minLength: Int = 3, limit: Int = 500): List<String> {
        if (text.isEmpty()) return emptyList()
        val seen = LinkedHashSet<String>()
        var i = 0
        while (i < text.length && seen.size < limit) {
            val c = text[i]
            if (c.isLetter() || c == '_') {
                var end = i + 1
                while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_')) end++
                if (end - i >= minLength) seen += text.substring(i, end)
                i = end
            } else {
                i++
            }
        }
        return seen.toList()
    }
}