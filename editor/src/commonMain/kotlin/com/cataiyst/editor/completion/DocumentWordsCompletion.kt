package com.cataiyst.editor.completion

import com.cataiyst.editor.model.EditorDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Suggestions from the file in front of the reader.
 *
 * The word list is rebuilt only when the document's revision moves, so typing does not rescan
 * the buffer on every keystroke; the scan itself is linear and capped. Ranking is deliberately
 * plain: exact-case prefix first, then shorter names, then alphabetical. A language model has no
 * vote here, and neither does a server.
 *
 * This lives in commonMain because both shells read the same words out of the same buffer:
 * Android's LSP layer wraps it, and the web shell uses it alone.
 */
class DocumentWordsCompletion(private val document: EditorDocument) : CompletionSource {

    private var wordsRevision = -1L
    private var words: List<String> = emptyList()

    override suspend fun completions(context: CompletionContext): List<CompletionEntry> {
        val prefix = context.prefix
        if (prefix.length < 3) return emptyList()
        if (wordsRevision != document.revision) {
            val revision = document.revision
            val text = document.text()
            // A keystroke changes the revision, and scanning a long document on the main thread
            // is exactly the frame the reader is waiting for. Default, not IO: wasm has no IO.
            words = withContext(Dispatchers.Default) { DocumentWords.of(text) }
            wordsRevision = revision
        }
        val lower = prefix.lowercase()
        return words.asSequence()
            .filter { it != prefix && it.lowercase().startsWith(lower) }
            .sortedWith(
                compareByDescending<String> { it.startsWith(prefix) }
                    .thenBy { it.length }
                    .thenBy { it },
            )
            .take(20)
            .map { CompletionEntry(it, "本文件") }
            .toList()
    }
}
