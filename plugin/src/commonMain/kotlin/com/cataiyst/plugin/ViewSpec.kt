package com.cataiyst.plugin

/**
 * How a contributed area is drawn, said as data.
 *
 * [Native] is the escape hatch reserved for the built-ins: the editor surface, the document
 * reader and the scope list are not things a plugin may invent, because they carry the kernel's
 * own editing behaviour. Everything else is a shape both shells already know how to render.
 */
sealed interface ViewSpec {
    data class Native(val id: String) : ViewSpec
    data class Text(val source: String? = null) : ViewSpec
    data class Markdown(val source: String? = null) : ViewSpec
    data class Web(val url: String? = null) : ViewSpec
    data object Image : ViewSpec
    data class Table(val source: String? = null) : ViewSpec
    data class Tree(val source: String? = null) : ViewSpec
    data class Form(val source: String? = null) : ViewSpec

    /** A view whose content comes from a plugin script; it updates a model, never native widgets. */
    data class Script(val entry: String) : ViewSpec

    /** A type this host does not render. Kept so the shell can say so instead of drawing nothing. */
    data class Unknown(val type: String) : ViewSpec
}

/**
 * Glob matching for `match` declarations.
 *
 * `**` crosses separators, `*` does not, `?` is one character. Deliberately not a regex: a
 * manifest is written by a plugin author, and a regex that can run away is a denial of service
 * aimed at the tab list.
 */
object Glob {

    fun matches(pattern: String?, target: String): Boolean {
        if (pattern.isNullOrBlank()) return false
        val regex = buildString {
            append('^')
            var index = 0
            while (index < pattern.length) {
                val char = pattern[index]
                when {
                    char == '*' && index + 1 < pattern.length && pattern[index + 1] == '*' -> {
                        // `**/` matches zero or more whole segments, so `**/*.md` also accepts a
                        // file at the root; `**` elsewhere is a plain "anything".
                        if (index + 2 < pattern.length && pattern[index + 2] == '/') {
                            append("(?:.*/)?")
                            index += 3
                        } else {
                            append(".*")
                            index += 2
                        }
                        continue
                    }
                    char == '*' -> append("[^/]*")
                    char == '?' -> append('.')
                    char in ".\\+()^$|{}[]" -> append('\\').append(char)
                    else -> append(char)
                }
                index++
            }
            append('$')
        }
        return Regex(regex).matches(target)
    }
}