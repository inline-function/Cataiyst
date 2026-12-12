package com.cataiyst.app

import com.cataiyst.app.core.Exclusions
import com.cataiyst.app.core.PlatformKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** One occurrence, in the terms a person recognises: which file, which line, which words. */
internal data class SearchHit(
    val path: String,
    val line: Int,
    val column: Int,
    val text: String,
    /** Absolute buffer offset, so opening the hit can put the caret on it without re-reading. */
    val offset: Int,
)

internal object ProjectSearch {

    private const val MAX_BYTES = 512L * 1024
    private const val LIMIT = 200

    /**
     * Walks the workspace and greps it.
     *
     * The exclusion set is the shared one — the same rules the watcher and the local server's directory
     * listing use — plus whatever the project put in `.cataiyst/exclude`. A search that ignores
     * build output is the difference between a usable list and a thousand lines of `.gradle`.
     */
    suspend fun run(root: File, query: String): List<SearchHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val rules = exclusionsFor(root)
        val hits = ArrayList<SearchHit>()

        fun walk(dir: File, prefix: String) {
            if (hits.size >= LIMIT) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (hits.size >= LIMIT) return
                val relative = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                if (Exclusions.isExcluded(relative, rules)) continue
                if (child.isDirectory) {
                    walk(child, relative)
                    continue
                }
                if (child.length() > MAX_BYTES) continue
                val text = runCatching { child.readText() }.getOrNull() ?: continue
                scanInto(relative, text, query, hits)
            }
        }

        walk(root, "")
        // A cancelled search (the query changed) stops here rather than publishing half a list.
        ensureActive()
        hits
    }

    /** Scans one text — the current file's buffer — with the same hit shape the walk produces. */
    fun scanText(path: String, text: String, query: String): List<SearchHit> {
        if (query.isBlank()) return emptyList()
        val hits = ArrayList<SearchHit>()
        scanInto(path, text, query, hits)
        return hits
    }

    private fun scanInto(path: String, text: String, query: String, out: MutableList<SearchHit>) {
        var lineStart = 0
        var lineNumber = 1
        while (lineStart <= text.length && out.size < LIMIT) {
            val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
            val line = text.substring(lineStart, lineEnd)
            var from = 0
            while (from <= line.length - query.length) {
                val at = line.indexOf(query, from, ignoreCase = true)
                if (at < 0) break
                out += SearchHit(
                    path = path,
                    line = lineNumber,
                    column = at + 1,
                    text = line.trim(),
                    offset = lineStart + at,
                )
                if (out.size >= LIMIT) return
                from = at + query.length.coerceAtLeast(1)
            }
            lineStart = lineEnd + 1
            lineNumber++
        }
    }

    /**
 * Every openable path, sorted. This is what quick-open filters over: the list is small enough
 * for a phone workspace that reading it once when the sheet opens beats re-walking per keystroke.
 */
suspend fun files(root: File): List<String> = withContext(Dispatchers.IO) {
    val rules = exclusionsFor(root)
    val out = ArrayList<String>()
    fun walk(dir: File, prefix: String) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val relative = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
            if (Exclusions.isExcluded(relative, rules)) continue
            if (child.isDirectory) walk(child, relative) else out += relative
        }
    }
    walk(root, "")
    out.sorted()
}

/** The shared defaults plus the project's own lines; a missing file simply adds nothing. */
    fun exclusionsFor(root: File): Set<String> {
        val custom = File(root, ".cataiyst/exclude")
        val lines = runCatching { custom.readLines() }.getOrNull().orEmpty()
        return Exclusions.merge(lines, PlatformKind.Android)
    }
}