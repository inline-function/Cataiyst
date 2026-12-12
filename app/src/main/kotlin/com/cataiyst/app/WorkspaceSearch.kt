package com.cataiyst.app

import com.cataiyst.app.core.PathPattern

/**
 * The workspace search the local server may run: reading is already allowed, and this
 * only reads. Kept as a pure function over `path to text` pairs so the rules — glob, case
 * insensitivity, hit cap — are testable without a device or a model.
 */
internal object WorkspaceSearch {

    data class Hit(
        val path: String,
        val line: Int,
        val text: String,
        /** Lines around the hit, already trimmed, as (lineNumber, text). */
        val context: List<Pair<Int, String>> = emptyList(),
    ) {
        fun render(): String = buildString {
            append("$path:$line: $text")
            context.forEach { (number, line) -> append('\n').append("$path:$number-: $line") }
        }
    }

    const val MAX_HITS = 40

    /** What the worker sees: the hits, or an honest sentence about why there are none / too many. */
    fun render(hits: List<Hit>, pattern: String, maxHits: Int = MAX_HITS): String = buildString {
        if (hits.isEmpty()) {
            append("没有匹配「").append(pattern).append("」。")
            return@buildString
        }
        hits.forEachIndexed { index, hit ->
            if (index > 0) append('\n')
            append(hit.render())
        }
        if (hits.size >= maxHits) {
            append('\n').append("（已到 ").append(maxHits).append(" 条上限，结果可能不全：缩小 pattern 或加 glob）")
        }
    }

    fun find(
        files: List<Pair<String, String>>,
        pattern: String,
        glob: String? = null,
        maxHits: Int = MAX_HITS,
        context: Int = 0,
        /** Restrict to one directory (workspace-relative); null means the whole workspace. */
        prefix: String? = null,
    ): List<Hit> {
        val scope = prefix?.trim('/')?.takeIf { it.isNotEmpty() }
        if (pattern.isBlank()) return emptyList()
        val regex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
            ?: return emptyList()
        val matcher: ((String) -> Boolean)? = glob?.takeIf { it.isNotBlank() }?.let { spec ->
            val compiled = runCatching { PathPattern(spec) }.getOrNull() ?: return@let null
            { path: String -> compiled.matches(path) }
        }
        val hits = ArrayList<Hit>()
        val radius = context.coerceIn(0, 3)
        for ((path, text) in files) {
            if (scope != null && path != scope && !path.startsWith("$scope/")) continue
            if (matcher?.invoke(path) == false) continue
            val lines = text.lines()
            lines.forEachIndexed { index, line ->
                if (regex.containsMatchIn(line)) {
                    val around = (maxOf(0, index - radius)..minOf(lines.lastIndex, index + radius))
                        .filter { it != index }
                        .map { it + 1 to lines[it].trim().take(160) }
                    hits += Hit(path, index + 1, line.trim().take(160), around)
                    if (hits.size >= maxHits) return hits
                }
            }
        }
        return hits
    }
}