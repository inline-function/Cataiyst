package com.cataiyst.editor.search

import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.state.EditSource
import com.cataiyst.editor.state.EditorController

/**
 * Substitution built on the same match list the find bar already shows.
 *
 * Replacement is literal even in regex mode: the pattern decides *what* is hit, the replacement
 * text is inserted as typed. Group references would need an escape rules story the find bar has
 * no room to explain, and a `$` typed into the field must not silently disappear.
 */
object FindReplace {

    /** The whole document with every hit replaced, or null when there is nothing to replace. */
    fun applyTo(text: String, query: FindQuery, replacement: String): String? {
        val matches = FindMatches.of(text, query)
        if (matches.isEmpty()) return null
        val out = StringBuilder(text.length + matches.size * (replacement.length + 1))
        var last = 0
        matches.forEach { match ->
            out.append(text, last, match.start)
            out.append(replacement)
            last = match.end
        }
        out.append(text, last, text.length)
        return out.toString()
    }

    /**
     * One splice for the whole file, so a single undo takes the batch back. The caret lands after
     * the first replacement, which is where the reader was looking when they pressed the button.
     */
    fun replaceAll(controller: EditorController, query: FindQuery, replacement: String): Int {
        val text = controller.document.text()
        val matches = FindMatches.of(text, query)
        val replaced = applyTo(text, query, replacement) ?: return 0
        val first = matches.first()
        controller.replace(
            DocumentRange(0, text.length),
            replaced,
            EditSource.User,
            caretAfter = false,
            group = false,
        )
        controller.setCaret((first.start + replacement.length).coerceIn(0, controller.document.length))
        return matches.size
    }

    /** One hit, as its own undo entry. Returns false when the range no longer matches the buffer. */
    fun replaceOne(controller: EditorController, match: DocumentRange, replacement: String): Boolean {
        val text = controller.document.text()
        if (match.end > text.length || match.start < 0) return false
        controller.replace(match, replacement, EditSource.User, caretAfter = true, group = false)
        return true
    }
}