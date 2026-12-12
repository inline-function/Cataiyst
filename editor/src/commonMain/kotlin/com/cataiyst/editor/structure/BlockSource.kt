package com.cataiyst.editor.structure

/**
 * A run of lines a fold can hide, and the line that owns it.
 *
 * [anchor] stays visible while folded — it is where the chip lives, and a reader still has to see
 * what it was they collapsed. [from] and [to] are the hidden lines, both ends included.
 */
class FoldRegion(val anchor: Int, val from: Int, val to: Int) {

    val hidden: Int get() = (to - from + 1).coerceAtLeast(0)

    operator fun contains(line: Int): Boolean = line in from..to

    /**
     * Whether a fold recorded earlier still means this region.
     *
     * Folding by line number is only honest while the end has not moved. An edit that pushed the
     * closing line down makes the old fold hide a different set of lines than the ones it was
     * opened on, and the reader has no way to notice: they see text that is not what they collapsed.
     */
    fun stillCovers(end: Int): Boolean = end == to
}

/** Which line owns which region. */
fun interface BlockSource {
    fun regionsOf(lineCount: Int, lineText: (Int) -> String): List<FoldRegion>

    companion object {
        val None = BlockSource { _, _ -> emptyList() }
    }
}

/**
 * The structure read that only reports what it is certain about.
 *
 * Two things qualify: a markdown heading, whose section runs to the next heading of the same level
 * or higher and is therefore not a matter of opinion; and a block whose opening line ends in `{`
 * and whose closing line is a lone `}` at the same indentation, which is what formatted code looks
 * like. Anything else — a brace in a string, a comment, an unformatted file — gets no chip.
 *
 * That conservatism is the whole point. A fold hides text the reader believes is still there, so a
 * wrong fold does not look wrong, it looks like the file is short. Missing a fold is a lost
 * convenience; inventing one is a lost line.
 *
 * Not a parser, and not meant to become one. The honest version of this is structure a caller
 * produced and put in the event log as a versioned artifact, so that the folds a reader sees are a
 * claim with an owner; a tree-sitter binding is off the table here, since there is no NDK.
 */
private val CertainBlocks = BlockSource { lineCount, lineText -> regionsIn(lineCount, lineText) }

/**
 * The read every caller should use.
 *
 * Handed out as one instance because the surface remembers a document's structure on the source's
 * identity: a fresh object per recomposition would throw the read away every frame.
 */
fun defaultBlockSource(): BlockSource = CertainBlocks

private fun regionsIn(lineCount: Int, lineText: (Int) -> String): List<FoldRegion> {
    val regions = mutableListOf<FoldRegion>()
    var index = 0
    var fenced = false
    while (index < lineCount) {
        val trimmed = lineText(index).trim()
        if (trimmed.startsWith("```")) {
            fenced = !fenced
            index++
            continue
        }
        if (!fenced && trimmed.isNotEmpty()) {
            val level = headingLevel(lineText(index))
            val region = when {
                level > 0 -> sectionAt(index, level, lineCount, lineText)
                trimmed.endsWith("{") -> bodyAt(index, lineCount, lineText)
                else -> null
            }
            region?.let(regions::add)
        }
        index++
    }
    return regions
}

/**
 * The number of leading `#`s of a heading line, or 0 when the line is not one.
 *
 * Indentation is part of the question: past three spaces a line is indented code, and `#` is also
 * how shell and YAML comments start. Reading either as a heading would open a fold over a snippet
 * the reader can plainly see is a snippet.
 */
private fun headingLevel(line: String): Int {
    var start = 0
    while (start < line.length && (line[start] == ' ' || line[start] == '\t')) {
        // A tab is an indent of its own width, never a heading's three spaces.
        if (line[start] == '\t') return 0
        start++
    }
    if (start > 3) return 0
    var level = 0
    while (start + level < line.length && line[start + level] == '#') level++
    val space = start + level
    return if (level in 1..6 && space < line.length && line[space] == ' ') level else 0
}

/** A heading owns everything down to the next heading of its level or higher, blank tail excluded. */
private fun sectionAt(anchor: Int, level: Int, lineCount: Int, lineText: (Int) -> String): FoldRegion? {
    var last = anchor
    var index = anchor + 1
    var fenced = false
    while (index < lineCount) {
        val raw = lineText(index)
        val trimmed = raw.trim()
        if (trimmed.startsWith("```")) {
            fenced = !fenced
            last = index
            index++
            continue
        }
        if (!fenced) {
            val next = headingLevel(raw)
            if (next in 1..level) break
        }
        if (trimmed.isNotEmpty()) last = index
        index++
    }
    return if (last > anchor) FoldRegion(anchor, anchor + 1, last) else null
}

/**
 * A block opened by a line ending in `{`, closed by the next lone `}` at the same indentation.
 *
 * The indentation test is what makes the answer cheap and safe: nested bodies close deeper, and a
 * file that does not follow that shape gets no chip rather than a guess. Requiring nothing but an
 * optional punctuation after the `}` is what stops `} else {` — a continuation of the block, not its
 * end — from being read as one.
 */
private fun bodyAt(anchor: Int, lineCount: Int, lineText: (Int) -> String): FoldRegion? {
    val indent = lineText(anchor).length - lineText(anchor).trimStart().length
    var index = anchor + 1
    var fenced = false
    while (index < lineCount) {
        val raw = lineText(index)
        val trimmed = raw.trim()
        if (trimmed.startsWith("```")) {
            fenced = !fenced
            index++
            continue
        }
        if (!fenced && trimmed.startsWith("}") && !trimmed.drop(1).contains('{')) {
            val closeIndent = raw.length - raw.trimStart().length
            when {
                // Deeper than the opening: a nested body, and the one being asked about continues.
                closeIndent > indent -> index++
                // Shallower: the block was never closed at its own level, so nothing is known.
                closeIndent < indent -> return null
                index == anchor + 1 -> return null
                else -> return FoldRegion(anchor, anchor + 1, index - 1)
            }
        } else {
            index++
        }
    }
    return null
}
