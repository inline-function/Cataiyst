package com.cataiyst.editor.markdown

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.cataiyst.editor.highlight.Activation
import com.cataiyst.editor.highlight.BufferSpan
import com.cataiyst.editor.highlight.Chip
import com.cataiyst.editor.highlight.Icon
import com.cataiyst.editor.highlight.InlineGlyph
import com.cataiyst.editor.highlight.SpanSource
import com.cataiyst.editor.highlight.Squiggle
import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.model.EditorDocument
import com.cataiyst.editor.state.EditSource
import com.cataiyst.editor.state.EditorController

/** The two meanings this source attaches to text, and the only ids it expects back. */
const val ToggleCheckboxId = "markdown.toggleCheckbox"
const val SelectMentionId = "markdown.selectMention"

/**
 * How much room an inline shape asks for, in cells.
 *
 * Two, because the row is roughly three cells tall once the plate's inset is paid for, and a shape
 * one cell wide is a dot rather than a glyph. The cost of asking is a wider row: the line moves
 * right by whatever the shape stands on.
 */
private const val GlyphCells = 2

/**
 * What an activation from the markdown source does.
 *
 * The span names what a run means and hands the kernel no code to call, so the tap has to land
 * somewhere the app owns. The plugin host will move this decision — a run from a source that is no
 * longer in scope should not be able to act — and until it exists this is the whole of the policy,
 * which is why an id it does not recognise does nothing rather than throwing.
 */
@Composable
fun rememberMarkdownActivations(controller: EditorController): (String, DocumentRange) -> Unit =
    remember(controller) {
        { id, range ->
            when (id) {
                ToggleCheckboxId -> toggleCheckbox(controller, range)
                SelectMentionId -> {
                    controller.setCaret(range.start)
                    controller.setCaret(range.end, extend = true)
                }
            }
        }
    }

/** Flips the box the tap landed on, through the document rather than around it. */
private fun toggleCheckbox(controller: EditorController, range: DocumentRange) {
    val box = controller.document.slice(range)
    val flipped = when {
        box.contains(' ') -> box.replace(' ', 'x')
        box.contains('x') -> box.replace('x', ' ')
        else -> box.replace('X', ' ')
    }
    if (flipped != box) controller.replace(range, flipped, EditSource.User)
}

/**
 * Markdown styling for the editor, one line at a time.
 *
 * Deliberately narrower than the viewer's markdown pass: this styles the source, it does not
 * render it. `**word**` keeps its four stars in the buffer and only the word between them goes
 * bold, which is what a code editor does and the only behaviour a kernel that owns its own offsets
 * can support — a hidden marker is a visual position with nothing in the buffer behind it, and the
 * offset mapping exists precisely to stop those two from drifting apart.
 *
 * Line-local by construction, so the bold of a heading and the tint of a code span are decided
 * without a parse; what needs block context — a fenced code block, a table — is left unstyled
 * rather than guessed at.
 */
@Composable
fun markdownSpanSource(document: EditorDocument): SpanSource {
    val scheme = MaterialTheme.colorScheme
    val todo = MaterialTheme.colorScheme.tertiary
    return remember(scheme, todo, document) {
        val roles = Roles(
            heading = scheme.primary,
            headings = listOf(
                scheme.primary,
                scheme.secondary,
                scheme.tertiary,
                scheme.primary.copy(alpha = 0.86f),
                scheme.secondary.copy(alpha = 0.86f),
                scheme.onSurfaceVariant,
            ),
            marker = scheme.onSurfaceVariant,
            code = scheme.tertiary,
            // Grayer than the tinted run: inline code is prose furniture, and the reader should
            // tell it from a coloured diagnostic at a glance. Outline-tinted so it reads as a
            // plate against the editor's own background in both themes.
            codeBackground = scheme.outlineVariant.copy(alpha = 0.35f),
            link = scheme.secondary,
            diagnostic = scheme.error,
            todo = todo,
            idleBox = scheme.outlineVariant.copy(alpha = 0.45f),
            doneBox = scheme.primary.copy(alpha = 0.20f),
            card = scheme.secondaryContainer,
            cardText = scheme.onSecondaryContainer,
            onBlock = scheme.surface,
            // A fenced block is a plate, not a warning. Keep it faint enough that the code stays
            // the thing being read.
            fenceBackground = scheme.outlineVariant.copy(alpha = 0.22f),
        )
        MarkdownSpanSource(roles, document)
    }
}

/**
 * The stateful half: a fenced block is a block, so membership is computed from the whole document
 * once per revision. The old version toggled a boolean as lines were requested, which made the
 * answer depend on cache and scroll order — exactly how ordinary prose ended up with a fence
 * background.
 */
private class MarkdownSpanSource(
    private val r: Roles,
    private val document: EditorDocument,
) : SpanSource {
    private var fenceRevision = -1L
    private var inFence = BooleanArray(0)

    override fun lineScale(line: Int, text: String): Float = headingScale(text)

    override fun spansFor(line: Int, lineStart: Int, text: String): List<BufferSpan> {
        val spans = mutableListOf<BufferSpan>()
        if (text.trimStart().startsWith("```")) {
            // The fence marker is text, not a block interior. Colour it as punctuation so the
            // boundary is visible without pretending it is code.
            spans += BufferSpan(lineStart, lineStart + text.length, SpanStyle(color = r.marker))
            return spans
        }
        if (isInsideFence(line)) {
            // The whole row is the block: a background over the full line, every line of it.
            spans += BufferSpan(
                start = lineStart,
                end = lineStart + text.length,
                style = SpanStyle(background = r.fenceBackground),
            )
            return spans
        }
        spansOf(lineStart, text, r, spans)
        return spans
    }

    /** True only for lines strictly between an opening and a closing fence. */
    private fun isInsideFence(line: Int): Boolean {
        if (fenceRevision != document.revision) {
            fenceRevision = document.revision
            val inside = BooleanArray(document.lineCount)
            var fenced = false
            for (index in 0 until document.lineCount) {
                val trimmed = document.lineText(index).trimStart()
                if (trimmed.startsWith("```")) {
                    fenced = !fenced
                    continue
                }
                inside[index] = fenced
            }
            inFence = inside
        }
        return inFence.getOrElse(line) { false }
    }
}

/** The size a heading's level asks for; 1f for everything that is not one. */
private fun headingScale(text: String): Float = when (headingLevel(text)) {
    1 -> 2.0f
    2 -> 1.6f
    3 -> 1.35f
    4 -> 1.18f
    5 -> 1.10f
    6 -> 1.05f
    else -> 1f
}

/**
 * A heading's level, allowing up to three leading spaces like CommonMark. `#tag` is not a heading,
 * and neither is a fourth space (that is indented code).
 */
private fun headingLevel(text: String): Int {
    var start = 0
    while (start < text.length && start < 3 && text[start] == ' ') start++
    var level = 0
    while (start + level < text.length && text[start + level] == '#') level++
    if (level !in 1..6) return 0
    val space = start + level
    return if (space < text.length && text[space] == ' ') level else 0
}

private fun headingWeight(level: Int): FontWeight = when (level) {
    1, 2 -> FontWeight.Bold
    3 -> FontWeight.SemiBold
    else -> FontWeight.Medium
}

/** Which role each construct borrows. The colors themselves stay a decision of the theme. */
private class Roles(
    val heading: Color,
    /** One colour per heading level, h1 first. */
    val headings: List<Color>,
    val marker: Color,
    val code: Color,
    val codeBackground: Color,
    val link: Color,
    val diagnostic: Color,
    val todo: Color,
    val idleBox: Color,
    val doneBox: Color,
    val card: Color,
    val cardText: Color,
    val onBlock: Color,
    val fenceBackground: Color,
)

private fun spansOf(lineStart: Int, text: String, r: Roles, spans: MutableList<BufferSpan>) {
    fun add(from: Int, to: Int, style: SpanStyle = SpanStyle(), mark: Squiggle? = null) {
        if (to > from) spans += BufferSpan(lineStart + from, lineStart + to, style, mark)
    }

    val level = headingLevel(text)
    if (level > 0) {
        val start = text.indexOf('#')
        val colour = r.headings.getOrElse(level - 1) { r.heading }
        add(0, start, SpanStyle(color = colour.copy(alpha = 0.55f)))
        add(
            start + level + 1,
            text.length,
            SpanStyle(color = colour, fontWeight = headingWeight(level)),
        )
    } else {
        val trimmed = text.trimStart()
        val indent = text.length - trimmed.length
        when {
            trimmed.startsWith(">") -> add(indent, indent + 1, SpanStyle(color = r.marker))
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") ->
                add(indent, indent + 1, SpanStyle(color = r.marker))
            trimmed.firstOrNull()?.isDigit() == true && trimmed.contains(". ") ->
                add(indent, indent + trimmed.indexOf(". ") + 1, SpanStyle(color = r.marker))
            trimmed.startsWith("|") -> {
                for (position in text.indices) {
                    if (text[position] == '|') add(position, position + 1, SpanStyle(color = r.marker))
                }
                if (trimmed.contains("---")) {
                    add(indent, text.length, SpanStyle(color = r.marker.copy(alpha = 0.7f)))
                }
            }
            trimmed.length >= 3 &&
                (trimmed.all { it == '-' } || trimmed.all { it == '*' } || trimmed.all { it == '_' }) ->
                add(indent, text.length, SpanStyle(color = r.marker.copy(alpha = 0.6f)))
        }
    }

    var index = 0
    while (index < text.length) {
        val char = text[index]

        val marker = when {
            text.startsWith("**", index) -> "**"
            text.startsWith("~~", index) -> "~~"
            char == '*' || char == '_' || char == '`' -> char.toString()
            else -> null
        }
        if (marker != null) {
            val closed = closedRun(text, index, marker)
            if (closed != null) {
                val (end, next) = closed
                val style = when (marker) {
                    "**" -> SpanStyle(fontWeight = FontWeight.Bold)
                    "~~" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    "*", "_" -> SpanStyle(fontStyle = FontStyle.Italic)
                    else -> SpanStyle(color = r.code, background = r.codeBackground)
                }
                // Only what sits between the markers is styled; the markers themselves are text
                // like any other, which is what keeps them visible and the buffer honest.
                val content = index + marker.length
                val literal = if (marker == "`") colorOf(text.substring(content, end)) else null
                if (literal != null) {
                    // A colour keeps its characters and loses the code tint. This is not a mark: the
                    // engine paints a background behind a run already, so the only thing the kernel
                    // has to add is a block of a colour the theme never heard of, and it is the
                    // label that has to be chosen against it.
                    add(content, end, SpanStyle(color = readableOn(literal, r), background = literal))
                } else {
                    add(content, end, style)
                }
                index = next
                continue
            }
        }

        val box = if (char == '[') taskBox(text, index) else null
        if (box != null) {
            // The three layers over one run: a plate behind `[ ]`, which is only a paint, and a pad
            // over it, which is the only thing that says where a tap counts. The box's own state
            // stays buffer text, so a folded-up reader and a grep agree about what is ticked.
            val done = box != ' '
            spans += BufferSpan(
                start = lineStart + index,
                end = lineStart + index + 3,
                style = SpanStyle(color = if (done) r.heading else r.marker),
                mark = Chip(if (done) r.doneBox else r.idleBox),
                activation = Activation(ToggleCheckboxId),
            )
            index += 3
            continue
        }

        val glyph = if (char == ':') glyphOf(text, index) else null
        if (glyph != null) {
            val (kind, name, next) = glyph
            // The shortcode stays spelled out in the row and the shape is drawn in the cells it
            // claims in front of it. Rendering `:bug:` as only a bug would be the viewer's job; here
            // the text has to stay what a grep finds, and the shape is a second answer to the same
            // run.
            add(index, next, SpanStyle(color = tintOf(kind, r)))
            spans += BufferSpan(
                start = lineStart + index,
                end = lineStart + next,
                mark = Icon(kind, tintOf(kind, r), GlyphCells),
            )
            if (name == "todo") {
                add(index, next, mark = Squiggle(r.todo))
            }
            index = next
            continue
        }

        if (char == '@') {
            val wordEnd = mentionEnd(text, index)
            if (wordEnd > index + 1) {
                // Three layers over one run, and each of them is allowed to disagree about where it
                // ends: the plate is a paint, the shape in front of it is a second mark that owns
                // the cells the plate then starts at, and the pad is what a tap counts as.
                spans += BufferSpan(
                    start = lineStart + index,
                    end = lineStart + wordEnd,
                    style = SpanStyle(color = r.cardText),
                    mark = Chip(r.card),
                    activation = Activation(SelectMentionId),
                )
                spans += BufferSpan(
                    start = lineStart + index,
                    end = lineStart + wordEnd,
                    mark = Icon(InlineGlyph.Mention, r.cardText, GlyphCells),
                )
                index = wordEnd
                continue
            }
        }

        if (char == '!' && text.getOrNull(index + 1) == '[') {
            val labelEnd = text.indexOf(']', index + 2)
            val targetEnd = if (text.getOrNull(labelEnd + 1) == '(') text.indexOf(')', labelEnd + 2) else -1
            if (labelEnd > index + 1 && targetEnd > labelEnd) {
                add(index, index + 2, SpanStyle(color = r.marker))
                add(
                    index + 2,
                    labelEnd,
                    SpanStyle(color = r.link, fontStyle = FontStyle.Italic),
                )
                add(labelEnd, targetEnd + 1, SpanStyle(color = r.marker.copy(alpha = 0.7f)))
                index = targetEnd + 1
                continue
            }
        }

        if (char == '[') {
            val labelEnd = text.indexOf(']', index + 1)
            val targetEnd = if (text.getOrNull(labelEnd + 1) == '(') text.indexOf(')', labelEnd + 2) else -1
            if (labelEnd > index && targetEnd > labelEnd) {
                add(index + 1, labelEnd, SpanStyle(color = r.link, textDecoration = TextDecoration.Underline))
                val target = text.substring(labelEnd + 2, targetEnd)
                if (!target.startsWith("http://") && !target.startsWith("https://")) {
                    // A reference that is neither of the two URL schemes cannot be followed, which
                    // is the one thing in a document worth waving at.
                    add(index, targetEnd + 1, mark = Squiggle(r.diagnostic))
                }
                index = targetEnd + 1
                continue
            }
        }

        val todo = when {
            text.startsWith("TODO", index) -> 4
            text.startsWith("待改", index) || text.startsWith("待补", index) -> 2
            else -> 0
        }
        if (todo > 0) {
            add(index, index + todo, SpanStyle(color = r.todo), Squiggle(r.todo))
            index += todo
            continue
        }

        index++
    }
}

/**
 * The character inside a task box opened at [index], or null when this is not one.
 *
 * Requiring a list marker in front of it is what stops `[ ]` in prose — a citation, an optional
 * argument in a signature — from being offered as a checkbox that ticks nothing.
 */
private fun taskBox(text: String, index: Int): Char? {
    val box = when {
        text.startsWith("[ ]", index) -> ' '
        text.startsWith("[x]", index) -> 'x'
        text.startsWith("[X]", index) -> 'X'
        else -> return null
    }
    val head = text.substring(0, index).trimEnd()
    return box.takeIf { head.endsWith("-") || head.endsWith("*") || head.endsWith("+") }
}

/**
 * The content end and the index after the closing [marker] of the run opened at [index], or null
 * when the marker never closes.
 *
 * An unclosed marker is left as plain text: `a * b * c` is a multiplication, not emphasis, and a
 * run that pairs across unrelated asterisks would style half the line.
 */
private fun closedRun(text: String, index: Int, marker: String): Pair<Int, Int>? {
    val start = index + marker.length
    val end = text.indexOf(marker, start)
    return if (end > start) end to (end + marker.length) else null
}

/**
 * The colour a code span names, or null when it does not name one.
 *
 * Only the two forms a stylesheet would accept are read, and the `#` is required: a bare `FF5C8A`
 * is as likely to be an order id, and painting a block behind that is worse than painting nothing.
 */
private fun colorOf(literal: String): Color? {
    val hex = literal.removePrefix("#").lowercase()
    val expanded = when (hex.length) {
        3 -> hex.map { "$it$it" }.joinToString("")
        6 -> hex
        else -> return null
    }
    if (!literal.startsWith("#") || expanded.any { !it.isDigit() && it !in 'a'..'f' }) return null
    val value = expanded.toLongOrNull(16) ?: return null
    return Color(
        red = ((value shr 16) and 0xFF).toInt() / 255f,
        green = ((value shr 8) and 0xFF).toInt() / 255f,
        blue = (value and 0xFF).toInt() / 255f,
    )
}

/** Which label survives being painted over a block of its own colour. */
private fun readableOn(block: Color, r: Roles): Color {
    val luminance = 0.2126f * block.red + 0.7152f * block.green + 0.0722f * block.blue
    return if (luminance > 0.45f) r.onBlock else Color.White
}

/**
 * The shape a shortcode names, the name itself, and the index after its closing colon, or null.
 *
 * The name is kept because one shortcode means something beyond its shape: a pending item wants the
 * wave as well, and that is a second mark over the same run rather than a different shape.
 */
private fun glyphOf(text: String, index: Int): Triple<InlineGlyph, String, Int>? {
    var end = index + 1
    while (end < text.length && end - index <= 12) {
        val char = text[end]
        if (char == ':') break
        if (!char.isLetterOrDigit() && char != '-' && char != '_') return null
        end++
    }
    if (end >= text.length || text[end] != ':') return null
    val name = text.substring(index + 1, end)
    val kind = when (name) {
        "bug", "fail" -> InlineGlyph.Bug
        "warn", "danger", "todo" -> InlineGlyph.Warning
        "check", "done" -> InlineGlyph.Check
        else -> return null
    }
    return Triple(kind, name, end + 1)
}

/** Whichever role already means what this shape is waving about. */
private fun tintOf(kind: InlineGlyph, r: Roles): Color = when (kind) {
    InlineGlyph.Bug -> r.diagnostic
    InlineGlyph.Warning -> r.todo
    InlineGlyph.Check -> r.heading
    InlineGlyph.Mention -> r.link
}

/** The index after a mention's name, or the opening character when there is no name. */
private fun mentionEnd(text: String, index: Int): Int {
    var end = index + 1
    while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '-' || text[end] == '_')) end++
    return end
}
