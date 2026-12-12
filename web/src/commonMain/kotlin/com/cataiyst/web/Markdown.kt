package com.cataiyst.web

/**
 * The block grammar the web reader draws.
 *
 * The Android reader parses with commonmark, which is a JVM library and has no wasm artifact;
 * this is the subset a file page actually shows, written in common Kotlin so the same code runs
 * in the browser and in tests. It is deliberately block-first: a block that is not understood
 * falls back to a paragraph, which is always an honest rendering of text.
 */
internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class ListItem(
        val level: Int,
        val ordered: Boolean,
        val number: Int,
        val checked: Boolean?,
        val text: String,
    ) : MdBlock
    data class Code(val info: String, val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
    data object Blank : MdBlock
}

/** The blocks of [source], in order, with list nesting from leading indentation. */
internal fun parseMarkdown(source: String): List<MdBlock> {
    val out = ArrayList<MdBlock>()
    val lines = source.replace("\r\n", "\n").split('\n')
    var index = 0
    val paragraph = StringBuilder()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            out += MdBlock.Paragraph(paragraph.toString().trim())
            paragraph.clear()
        }
    }

    while (index < lines.size) {
        val raw = lines[index]
        val line = raw.trimEnd()
        val trimmed = line.trimStart()

        // Fenced code: everything up to the closing fence is literal, including blank lines.
        if (trimmed.startsWith("```")) {
            flushParagraph()
            val info = trimmed.removePrefix("```").trim()
            val body = StringBuilder()
            index++
            while (index < lines.size && !lines[index].trimStart().startsWith("```")) {
                body.appendLine(lines[index])
                index++
            }
            if (index < lines.size) index++ // closing fence
            out += MdBlock.Code(info, body.toString().trimEnd('\n'))
            continue
        }

        if (trimmed.isEmpty()) {
            flushParagraph()
            out += MdBlock.Blank
            index++
            continue
        }

        // Setext-ish rules and horizontal rules.
        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            flushParagraph()
            out += MdBlock.Divider
            index++
            continue
        }

        // ATX headings.
        val hashes = trimmed.takeWhile { it == '#' }
        if (hashes.isNotEmpty() && trimmed.getOrNull(hashes.length) == ' ') {
            flushParagraph()
            out += MdBlock.Heading(hashes.length.coerceAtMost(6), trimmed.drop(hashes.length + 1).trim())
            index++
            continue
        }

        // GFM tables: a header row followed by a |---|---| separator.
        if (trimmed.contains('|') && index + 1 < lines.size && isTableSeparator(lines[index + 1])) {
            flushParagraph()
            val header = splitTableRow(trimmed)
            index += 2
            val rows = ArrayList<List<String>>()
            while (index < lines.size && lines[index].trimStart().contains('|')) {
                rows += splitTableRow(lines[index].trim())
                index++
            }
            out += MdBlock.Table(header, rows)
            continue
        }

        // Quotes.
        if (trimmed.startsWith(">")) {
            flushParagraph()
            out += MdBlock.Quote(trimmed.removePrefix(">").trimStart())
            index++
            continue
        }

        // Lists: "- ", "* ", "+ ", "1. " and their indented children.
        val indent = line.length - trimmed.length
        val bullet = Regex("^[-*+]\\s+(.*)$").find(trimmed)
        val ordered = Regex("^(\\d+)[.)]\\s+(.*)$").find(trimmed)
        if (bullet != null || ordered != null) {
            flushParagraph()
            val text = (bullet?.groupValues?.get(1) ?: ordered!!.groupValues[2])
            val number = ordered?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val checked = when {
                text.startsWith("[ ] ") -> false
                text.startsWith("[x] ") || text.startsWith("[X] ") -> true
                else -> null
            }
            val body = if (checked != null) text.substring(4) else text
            out += MdBlock.ListItem(
                level = (indent / 2).coerceIn(0, 3),
                ordered = ordered != null,
                number = number,
                checked = checked,
                text = body,
            )
            index++
            continue
        }

        paragraph.append(line).append(' ')
        index++
    }
    flushParagraph()
    return out
}

private fun isTableSeparator(line: String): Boolean =
    line.trim().trim('|').split('|').all { cell ->
        val value = cell.trim()
        value.isNotEmpty() && value.all { it == '-' || it == ':' }
    }

private fun splitTableRow(line: String): List<String> =
    line.trim().trim('|').split('|').map { it.trim() }
