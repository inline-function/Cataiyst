package com.cataiyst.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.cataiyst.editor.model.DocumentRange
import org.commonmark.node.BlockQuote
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListBlock
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.SourceSpan
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser

/**
 * The parse half of markdown.
 *
 * Parsing is bought and rendering is not: commonmark gives the tree and, more importantly, the
 * source spans, and every pixel of the reader is this module's decision. The seam is worth paying
 * for because the two halves answer different questions — one asks what the document *means*, the
 * other asks what it should look like on a phone held in one hand.
 *
 * The AST is flattened to rows rather than kept as a tree. A reader scrolls rows, a tap lands on a
 * row, and the kernel's editor has the same shape: one line, one thing to point at. The nesting that
 * matters survives as [MdRow.level].
 */

/** What a row is, which is also what the reader has to say about it when it is tapped. */
internal enum class MdKind { Heading, Paragraph, Bullet, Ordered, Quote, Code, Divider, Raw, Table, Image }

/** A GFM table cell's horizontal alignment, mirroring commonmark's `:---` markers. */
internal enum class MdAlign { Start, Center, End }

internal data class MdTableRow(val cells: List<AnnotatedString>, val header: Boolean)

/** A table is one row of the reader, not a row per source line: its columns belong together. */
internal data class MdTable(val rows: List<MdTableRow>, val alignments: List<MdAlign>)

/** An image destination plus the alt text the reader falls back to when it cannot load. */
internal data class MdImage(val destination: String, val alt: String)

internal data class MdRow(
    val kind: MdKind,
    /** List or quote nesting depth from zero — not the `#` count, which is [ordinal]. */
    val level: Int,
    /** A heading's level, or an ordered item's number; zero for everything else. */
    val ordinal: Int,
    val range: DocumentRange,
    val startLine: Int,
    val endLine: Int,
    val text: AnnotatedString,
    /** A fenced block's info string, empty otherwise. */
    val info: String = "",
    /** Null unless this is a list item whose paragraph opens with a task box. */
    val checked: Boolean? = null,
    /** Set when the row is a table; [text] is then empty. */
    val table: MdTable? = null,
    /** Set when the row is a block-level image. */
    val image: MdImage? = null,
)

/**
 * A parsed document, cached by the caller on the buffer's revision.
 *
 * [rowAtLine] is the reason the source lines are kept at all: the reader and the editor are two
 * drawings of one buffer, and switching between them has to be able to say which row the caret is
 * sitting on.
 */
internal class MarkdownAst(val rows: List<MdRow>) {

    fun rowAtLine(line: Int): MdRow? = rows
        .filter { line in it.startLine..it.endLine }
        // Nested rows cover the same lines as their parent, so the narrowest answer is the right one.
        .minByOrNull { it.endLine - it.startLine }
}

/**
 * The palette the reader paints with, as styles rather than colors alone: a heading is bold *and* a
 * role, and the two have to travel together or the theme stops being the only place appearance is
 * decided. Size is deliberately absent — the reader takes that from `MaterialTheme.typography`.
 */
internal class MdPalette(
    val heading: SpanStyle,
    val body: SpanStyle,
    val code: SpanStyle,
    val link: SpanStyle,
    val raw: SpanStyle,
)

private val sharedParser: Parser = Parser.builder()
    .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
    .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
    .build()

/**
 * The document as rows.
 *
 * Every construct that needs block context — a fence, a list's nesting, where one paragraph ends —
 * comes out of here rather than out of a per-line guess, which is what the editor's span source
 * still does. The two will converge: that source should become a projection of this tree.
 */
internal fun parseMarkdown(text: String, palette: MdPalette): MarkdownAst {
    val rows = mutableListOf<MdRow>()
    var block: Node? = sharedParser.parse(text).firstChild
    while (block != null) {
        when (block) {
            is ListBlock -> listRows(block, 0, text, rows, palette)
            else -> blockRows(block, 0, text, rows, palette)
        }
        block = block.next
    }
    return MarkdownAst(rows)
}

private fun blockRows(node: Node, level: Int, text: String, rows: MutableList<MdRow>, p: MdPalette) {
    val (start, end) = linesOf(node)
    val range = rangeOf(node)
    when (node) {
        is Heading -> rows += MdRow(
            kind = MdKind.Heading,
            level = level,
            ordinal = node.level,
            range = range,
            startLine = start,
            endLine = end,
            text = inlineOf(node, p.body.merge(p.heading), p),
        )
        is Paragraph -> rows += paragraphRows(node, level, p)
        is BlockQuote -> node.children().forEach { child ->
            when (child) {
                is Paragraph -> rows += paragraphRows(child, level, p).map { it.asQuote() }
                else -> blockRows(child, level + 1, text, rows, p)
            }
        }
        is TableBlock -> rows += tableRow(node, level, p)
        is FencedCodeBlock -> rows += MdRow(
            kind = MdKind.Code,
            level = level,
            ordinal = 0,
            range = range,
            startLine = start,
            endLine = end,
            text = AnnotatedString(node.literal.trimEnd('\n')),
            info = node.info.orEmpty(),
        )
        is IndentedCodeBlock -> rows += MdRow(
            kind = MdKind.Code, level = level, ordinal = 0, range = range,
            startLine = start, endLine = end,
            text = AnnotatedString(node.literal.trimEnd('\n')),
        )
        is HtmlBlock -> rows += MdRow(
            kind = MdKind.Raw, level = level, ordinal = 0, range = range,
            startLine = start, endLine = end,
            text = AnnotatedString(node.literal.trimEnd('\n')),
        )
        is ThematicBreak -> rows += MdRow(
            kind = MdKind.Divider, level = level, ordinal = 0, range = range,
            startLine = start, endLine = end, text = AnnotatedString(""),
        )
        else -> rows += MdRow(
            kind = MdKind.Raw, level = level, ordinal = 0, range = range,
            startLine = start, endLine = end,
            text = AnnotatedString(sourceOf(text, range)),
        )
    }
}

/**
 * A list becomes one row per item, with the item's own paragraphs flattened into it.
 *
 * A loose list — items separated by blank lines — would otherwise give the marker nothing to belong
 * to, and the reader would lose the bullet. The first paragraph carries the marker; the rest read as
 * continuation, which is what their lack of one says.
 */
private fun listRows(block: ListBlock, level: Int, text: String, rows: MutableList<MdRow>, p: MdPalette) {
    val ordered = block as? OrderedList
    var number = ordered?.startNumber ?: 0
    var item = block.firstChild
    while (item != null) {
        if (item is ListItem) {
            val parts = item.children().filterIsInstance<Paragraph>()
            // The row the marker belongs to is the item's first paragraph, so its lines and range
            // stop there rather than covering the whole item.
            val head = parts.firstOrNull() ?: item
            val (start, end) = linesOf(head)
            val box = taskBox(head)
            rows += MdRow(
                kind = if (ordered != null) MdKind.Ordered else MdKind.Bullet,
                level = level,
                ordinal = number,
                range = rangeOf(head),
                startLine = start,
                endLine = end,
                text = inlineOf(head, p.body, p, skipChars = box?.second ?: 0),
                checked = box?.first,
            )
            parts.drop(1).forEach { rows += paragraphRow(it, level + 1, p) }
            item.children().filterIsInstance<ListBlock>().forEach { listRows(it, level + 1, text, rows, p) }
            if (parts.isEmpty()) item.children().forEach { blockRows(it, level + 1, text, rows, p) }
            number++
        }
        item = item.next
    }
}

private fun paragraphRow(node: Paragraph, level: Int, p: MdPalette): MdRow {
    val (start, end) = linesOf(node)
    return MdRow(
        kind = MdKind.Paragraph, level = level, ordinal = 0, range = rangeOf(node),
        startLine = start, endLine = end, text = inlineOf(node, p.body, p),
    )
}

/**
 * A paragraph as one or more rows, splitting at images.
 *
 * The reader cannot put a bitmap inside an [AnnotatedString], so an image in the middle of a
 * sentence becomes its own row and the prose on either side keeps its original order. An image-only
 * paragraph therefore produces one [MdKind.Image] row and no empty text row.
 */
private fun paragraphRows(node: Paragraph, level: Int, p: MdPalette): List<MdRow> {
    val (start, end) = linesOf(node)
    val range = rangeOf(node)
    val rows = mutableListOf<MdRow>()
    val pending = mutableListOf<Node>()

    fun flushText() {
        if (pending.isEmpty()) return
        val text = inlineOfNodes(pending, p.body, p)
        pending.clear()
        if (text.isNotEmpty()) {
            rows += MdRow(
                kind = MdKind.Paragraph, level = level, ordinal = 0, range = range,
                startLine = start, endLine = end, text = text,
            )
        }
    }

    node.children().forEach { child ->
        if (child is Image) {
            flushText()
            rows += MdRow(
                kind = MdKind.Image, level = level, ordinal = 0, range = range,
                startLine = start, endLine = end, text = AnnotatedString(""),
                image = MdImage(child.destination, imageAlt(child)),
            )
        } else {
            pending += child
        }
    }
    flushText()
    return rows.ifEmpty { listOf(paragraphRow(node, level, p)) }
}

/** The alt text of an image node, which is also what a failed load shows. */
private fun imageAlt(node: Image): String =
    node.children().filterIsInstance<Text>().joinToString("") { it.literal }

/** A GFM table flattened to rows, with the header marked so the renderer can shade it. */
private fun tableRow(node: TableBlock, level: Int, p: MdPalette): MdRow {
    val (start, end) = linesOf(node)
    val entries = mutableListOf<MdTableRow>()
    val alignments = mutableListOf<MdAlign>()

    node.children().forEach { section ->
        val header = section is TableHead
        section.children().filterIsInstance<TableRow>().forEach { row ->
            val cells = row.children().filterIsInstance<TableCell>()
            if (alignments.isEmpty()) {
                cells.forEach { cell ->
                    alignments += when (cell.alignment) {
                        TableCell.Alignment.CENTER -> MdAlign.Center
                        TableCell.Alignment.RIGHT -> MdAlign.End
                        else -> MdAlign.Start
                    }
                }
            }
            entries += MdTableRow(cells.map { inlineOf(it, p.body, p) }, header)
        }
    }

    return MdRow(
        kind = MdKind.Table, level = level, ordinal = 0, range = rangeOf(node),
        startLine = start, endLine = end, text = AnnotatedString(""),
        table = MdTable(entries, alignments),
    )
}

/** Re-labels a paragraph written inside a quote, which is only known once the parent is reached. */
private fun MdRow.asQuote(): MdRow = copy(kind = MdKind.Quote)

/**
 * The task box a list item may open with, and how many characters of its first run it covers.
 *
 * Core commonmark does not know GitHub's `- [ ]`, so the box is still literal text in the tree. The
 * reader takes it out and draws a state instead; the editor deliberately leaves it in, because there
 * it is text a grep can find.
 */
private fun taskBox(node: Node): Pair<Boolean, Int>? {
    val literal = (node.firstChild as? Text)?.literal ?: return null
    val state = when {
        literal.startsWith("[ ] ") -> false
        literal.startsWith("[x] ") || literal.startsWith("[X] ") -> true
        else -> return null
    }
    return state to 4
}

/**
 * The inline children of [node] as one styled string.
 *
 * Markers are dropped rather than hidden: this is the reader, and a reader has no buffer to keep
 * honest. The editor is where `**word**` keeps its four stars, and that asymmetry is the whole
 * difference between the two views of one file.
 */
private fun inlineOf(node: Node, base: SpanStyle, p: MdPalette, skipChars: Int = 0): AnnotatedString =
    buildAnnotatedString { InlineWriter(this, p, skipChars).write(node, base) }

/** Several sibling inlines as one styled string, used when a paragraph is split around an image. */
private fun inlineOfNodes(nodes: List<Node>, base: SpanStyle, p: MdPalette): AnnotatedString =
    buildAnnotatedString {
        val writer = InlineWriter(this, p, 0)
        nodes.forEach { writer.write(it, base) }
    }

/**
 * Writes a block's inlines into the builder it was given.
 *
 * [skip] is the task box's four characters, counted off the first run of text rather than cut out of
 * the literal, so the box disappears from the rendering without anything after it losing a style.
 */
private class InlineWriter(
    private val target: AnnotatedString.Builder,
    private val p: MdPalette,
    private var skip: Int,
    private var last: Char = ' ',
) {

    fun write(node: Node, style: SpanStyle) {
        when (node) {
            is Text -> emit(node.literal, style)
            is Code -> emit(node.literal, style.merge(p.code).merge(MdShapes.code))
            is Emphasis -> each(node) { write(it, style.copy(fontStyle = FontStyle.Italic)) }
            is StrongEmphasis -> each(node) { write(it, style.copy(fontWeight = FontWeight.Bold)) }
            is Strikethrough -> each(node) {
                write(it, style.copy(textDecoration = TextDecoration.LineThrough))
            }
            is Link -> {
                val link = style.merge(p.link).merge(MdShapes.link)
                each(node) { write(it, link) }
                // A destination is only worth showing when the label says nothing: the reader cannot
                // follow it yet, and a bare URL after every link is noise about a click that does not
                // exist.
                if (node.firstChild == null) emit(node.destination, link)
            }
            is Image -> emit(
                node.children().filterIsInstance<Text>().firstOrNull()?.literal.orEmpty(),
                style.copy(fontStyle = FontStyle.Italic),
            )
            is SoftLineBreak -> softBreak(style)
            is HardLineBreak -> emit("\n", style)
            is HtmlInline -> emit(node.literal, style.merge(p.raw).merge(MdShapes.raw))
            else -> each(node) { write(it, style) }
        }
    }

    private fun emit(literal: String, style: SpanStyle) {
        val dropped = if (skip > 0) minOf(skip, literal.length) else 0
        skip -= dropped
        val kept = if (dropped > 0) literal.substring(dropped) else literal
        if (kept.isEmpty()) return
        last = kept.last()
        target.withStyle(style) { append(kept) }
    }

    /**
     * A source line break inside a paragraph.
     *
     * A space only when the text before it ended in ASCII word characters: Chinese paragraphs wrap
     * without spaces, and one inserted per soft break would cut a gap through the middle of a
     * sentence.
     */
    private fun softBreak(style: SpanStyle) {
        if (last.isLetterOrDigit() && last.code < 0x80) emit(" ", style)
    }

    private inline fun each(node: Node, block: (Node) -> Unit) {
        var child = node.firstChild
        while (child != null) {
            block(child)
            child = child.next
        }
    }
}

/** What a construct is, independent of the theme: the shape a code span or a link has to have. */
private object MdShapes {
    val code = SpanStyle(fontFamily = FontFamily.Monospace)
    val link = SpanStyle(textDecoration = TextDecoration.Underline)
    val raw = SpanStyle(fontStyle = FontStyle.Italic)
}

/**
 * The source lines a block covers.
 *
 * A span is one line — the parser records them per line, and `getLength()` counts characters, not
 * lines — so the outermost line indices are the whole answer and nothing has to be measured.
 */
private fun linesOf(node: Node): Pair<Int, Int> {
    val spans = node.allSpans()
    if (spans.isEmpty()) return 0 to 0
    val from = spans.minOf { it.lineIndex }
    return from to spans.maxOf { it.lineIndex }
}

private fun rangeOf(node: Node): DocumentRange {
    val spans = node.allSpans()
    if (spans.isEmpty()) return DocumentRange(0, 0)
    val start = spans.minOf { it.inputIndex }
    val end = spans.maxOf { it.inputIndex + it.length }
    return DocumentRange(start, maxOf(start, end))
}

/** This node's spans plus its descendants', because a block's own spans can miss its children. */
private fun Node.allSpans(): List<SourceSpan> = buildList {
    addAll(sourceSpans)
    children().forEach { addAll(it.allSpans()) }
}

private fun Node.children(): List<Node> = buildList {
    var child = firstChild
    while (child != null) {
        add(child)
        child = child.next
    }
}

/** The buffer behind a range, for the constructs the reader does not know how to draw. */
private fun sourceOf(text: String, range: DocumentRange): String =
    text.substring(range.start.coerceIn(0, text.length), range.end.coerceIn(range.start, text.length))

/** Rows for a buffer's text, rebuilt only when the text moved. */
@Composable
internal fun rememberMarkdownAst(text: String, palette: MdPalette): MarkdownAst =
    remember(text, palette) { parseMarkdown(text, palette) }

/** The palette the reader paints with, from the same roles the rest of the page uses. */
@Composable
internal fun rememberMdPalette(): MdPalette {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) {
        MdPalette(
            heading = SpanStyle(color = scheme.onSurface, fontWeight = FontWeight.Bold),
            body = SpanStyle(color = scheme.onSurface),
            code = SpanStyle(color = scheme.tertiary, background = scheme.tertiary.copy(alpha = 0.14f)),
            link = SpanStyle(color = scheme.secondary),
            raw = SpanStyle(color = scheme.onSurfaceVariant),
        )
    }
}
