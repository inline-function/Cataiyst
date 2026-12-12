package com.cataiyst.app.core
/**
 * One line of `git status --porcelain=v1`.
 *
 * [x] is the index column, [y] the working tree. Both are kept because the repo page shows two
 * lists, and "staged and then edited again" is two facts about one path, not one.
 */
data class GitEntry(
    val x: Char,
    val y: Char,
    val path: String,
    val originalPath: String? = null,
) {
    val untracked: Boolean get() = x == '?' && y == '?'
    val staged: Boolean get() = x != ' ' && x != '?'
    val modifiedInWorktree: Boolean get() = y != ' ' && y != '?'
    val code: String get() = "$x$y".trim().ifEmpty { "??" }
}

object GitStatus {

    /**
     * Parses the porcelain output.
     *
     * Quoted paths are unquoted because git quotes anything with a space or a non-ASCII byte; a
     * path shown as `"caf\303\251.kt"` is not the path the file has, and handing it to `git add`
     * verbatim would fail. Renames keep both sides.
     */
    fun parse(porcelain: String): List<GitEntry> = porcelain.lineSequence()
        .mapNotNull { raw ->
            if (raw.length < 4) return@mapNotNull null
            val x = raw[0]
            val y = raw[1]
            val rest = raw.substring(3)
            val arrow = rest.indexOf(" -> ")
            if (arrow >= 0) {
                val original = unquote(rest.substring(0, arrow))
                val path = unquote(rest.substring(arrow + 4))
                GitEntry(x, y, path, original)
            } else {
                GitEntry(x, y, unquote(rest))
            }
        }
        .toList()

    private fun unquote(value: String): String {
        val trimmed = value.trim()
        if (trimmed.length >= 2 && trimmed.startsWith('"') && trimmed.endsWith('"')) {
            return unescape(trimmed.substring(1, trimmed.length - 1))
        }
        return trimmed
    }

    /**
     * Git's C-style escapes: `\"`, `\\`, `\t`, `\n`, and octal *bytes* for anything else.
     *
     * The bytes are collected and decoded as UTF-8 at the end rather than turned into chars one by
     * one: git escapes non-ASCII names byte-wise, so a two-byte `\303\251` is one `é`, and appending
     * each byte as a char would produce two characters nobody's filesystem has.
     */
    private fun unescape(value: String): String {
        val bytes = ArrayList<Byte>(value.length)
        fun literal(text: String) { text.encodeToByteArray().forEach { bytes += it } }

        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char != '\\' || index == value.length - 1) {
                literal(char.toString())
                index++
                continue
            }
            val next = value[index + 1]
            when (next) {
                '"' -> { literal("\""); index += 2 }
                '\\' -> { literal("\\"); index += 2 }
                't' -> { literal("\t"); index += 2 }
                'n' -> { literal("\n"); index += 2 }
                'r' -> { literal("\r"); index += 2 }
                in '0'..'7' -> {
                    var end = index + 1
                    val digits = StringBuilder()
                    while (end < value.length && digits.length < 3 && value[end] in '0'..'7') {
                        digits.append(value[end])
                        end++
                    }
                    bytes += digits.toString().toInt(8).toByte()
                    index = end
                }
                else -> { literal(next.toString()); index += 2 }
            }
        }
        return bytes.toByteArray().decodeToString()
    }
}