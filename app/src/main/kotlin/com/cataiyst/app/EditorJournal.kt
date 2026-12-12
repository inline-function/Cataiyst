package com.cataiyst.app

import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.state.EditSource
import com.cataiyst.editor.state.EditorController
import com.cataiyst.editor.state.EditorHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The undo stack, on disk, per file.
 *
 * Separate from the project event log on purpose: typing is not a fact about the team, and a log
 * that replays every keystroke stops being readable as decisions. What this file holds is the
 * reader's own "did I mean that", and it dies the moment the text it was recorded against changes
 * underneath it — an undo that splices at a stale offset damages text nobody asked about.
 */
class EditorJournal(private val dir: File, private val path: String) {

    @Serializable
    private data class Header(val path: String, val hash: Int, val length: Int, val savedAt: Long)

    @Serializable
    private data class Record(val start: Int, val end: Int, val before: String, val after: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(dir, "${Integer.toHexString(path.hashCode())}.jsonl")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var writeJob: Job? = null

    /** Puts the saved entries back, but only if the buffer still holds the text they describe. */
    fun restore(controller: EditorController) {
        val text = controller.document.text()
        val entries = read(text) ?: return
        controller.restoreHistory(entries)
    }

    /** Debounced: a burst of typing is one write, and the file is small by construction. */
    fun save(text: String, entries: List<EditorHistory.Entry>) {
        writeJob?.cancel()
        writeJob = scope.launch {
            delay(WRITE_DELAY_MS)
            runCatching { writeNow(text, entries) }
        }
    }

    fun clear() {
        writeJob?.cancel()
        file.delete()
    }

    private fun read(text: String): List<EditorHistory.Entry>? {
        if (!file.isFile) return null
        val lines = runCatching { file.readLines() }.getOrNull().orEmpty()
        val header = lines.firstOrNull()
            ?.let { line -> runCatching { json.decodeFromString(Header.serializer(), line) }.getOrNull() }
            ?: return discard()
        if (header.path != path || header.hash != text.hashCode() || header.length != text.length) {
            return discard()
        }
        val entries = lines.drop(1)
            .mapNotNull { line -> runCatching { json.decodeFromString(Record.serializer(), line) }.getOrNull() }
            .filter { it.start >= 0 && it.end <= text.length && it.start <= it.end }
            .map {
                EditorHistory.Entry(
                    range = DocumentRange(it.start, it.end),
                    before = it.before,
                    after = it.after,
                    source = EditSource.User,
                )
            }
        return entries.ifEmpty { null }
    }

    /** The guard failed: the file describes a text that no longer exists, so it is not history. */
    private fun discard(): List<EditorHistory.Entry>? {
        file.delete()
        return null
    }

    private fun writeNow(text: String, entries: List<EditorHistory.Entry>) {
        val recent = entries.takeLast(MAX_ENTRIES)
        val body = buildString {
            append(json.encodeToString(Header.serializer(), Header(path, text.hashCode(), text.length, System.currentTimeMillis())))
            append('\n')
            recent.forEach { entry ->
                append(
                    json.encodeToString(
                        Record.serializer(),
                        Record(entry.range.start, entry.range.end, entry.before, entry.after),
                    ),
                )
                append('\n')
            }
        }
        if (body.length > MAX_BYTES) {
            file.delete()
            return
        }
        val temp = File(dir, file.name + ".tmp")
        temp.writeText(body)
        if (!temp.renameTo(file)) {
            file.delete()
            if (!temp.renameTo(file)) temp.delete()
        }
    }

    private companion object {
        const val WRITE_DELAY_MS = 500L
        const val MAX_ENTRIES = 200
        const val MAX_BYTES = 256 * 1024
    }
}