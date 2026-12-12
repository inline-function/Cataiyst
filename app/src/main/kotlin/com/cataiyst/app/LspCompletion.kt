package com.cataiyst.app

import com.cataiyst.editor.completion.CompletionContext
import com.cataiyst.editor.completion.CompletionEntry
import com.cataiyst.editor.completion.CompletionSource

/**
 * Completion from the project's language server, with the buffer's own words as the floor.
 *
 * The server knows the standard library and the packages the project imports; the word list knows
 * only what is already in the file, but it answers while the server is still starting and in
 * projects that have no language server at all. The editor asks on every caret move — the request
 * that a keystroke supersedes is dropped, and the server side debounces what reaches it.
 */
internal class LspCompletion(
    private val lsp: LspHost,
    private val path: String,
    private val fallback: CompletionSource,
) : CompletionSource {

    /** `os.` has no word run before the caret, and that is exactly when a server is useful. */
    override fun acceptsEmptyPrefix(): Boolean = true

    override suspend fun completions(context: CompletionContext): List<CompletionEntry> {
        val attribute = context.prefix.isEmpty() &&
            context.column > 0 &&
            context.lineText[context.column - 1] == '.'
        // An empty prefix is only a request after a dot, and one character is not yet a word: a
        // server round trip for every first keystroke spends the frame on an answer nobody reads.
        if (context.prefix.isEmpty() && !attribute) return emptyList()
        if (context.prefix.length < 2 && !attribute) return emptyList()
        if (lsp.supports(path)) {
            val fromServer = lsp.complete(path, context.line, context.column)
            if (fromServer.isNotEmpty()) return fromServer
        }
        return fallback.completions(context)
    }
}