package com.cataiyst.editor.completion

import com.cataiyst.editor.model.DocumentRange

/**
 * One entry in the list that floats under the caret.
 *
 * [label] is the row's main title and [detail] its subtitle, because a bare token says nothing
 * about why it was offered. [insertText] is separate from the label for the case every language
 * service has: the list shows `readText(path)` and the buffer gets `readText(`.
 */
data class CompletionEntry(
    val label: String,
    val detail: String,
    val insertText: String = label,
)

/**
 * What the kernel knows about a caret without knowing a language: the identifier run immediately
 * before it, the buffer range that run occupies, and the line it sits on.
 *
 * The range travels with it because accepting an entry replaces exactly that run. Deriving it a
 * second time from [lineText] is how a popup ends up splicing at the wrong offset.
 */
data class CompletionContext(
    val prefix: String,
    val prefixRange: DocumentRange,
    val line: Int,
    val column: Int,
    val lineText: String,
)

/**
 * How a completion provider talks to the kernel.
 *
 * Suspending on purpose: an engine answers a completion after a round trip to the model, and a
 * synchronous signature would drag that latency into the keystroke path. The surface asks on every
 * caret move and shows whatever comes back while the ask is still current.
 */
interface CompletionSource {

    /**
     * Whether this provider answers a caret with no word run before it — a markdown anchor after
     * `(` has none, and a word list has nothing to say about it. Defaults to false: the kernel's
     * ordinary question is "complete the word under the caret", and a source that has no opinion
     * keeps that question.
     */
    fun acceptsEmptyPrefix(): Boolean = false

    /** Candidates for one caret position, in the order to show them. Empty means no popup. */
    suspend fun completions(context: CompletionContext): List<CompletionEntry>

    companion object {
        val None = object : CompletionSource {
            override suspend fun completions(context: CompletionContext): List<CompletionEntry> = emptyList()
        }
    }
}

/** A request and the answer it got, kept together so an accept cannot be answered at the wrong offset. */
class CompletionSession(val context: CompletionContext, val entries: List<CompletionEntry>)
