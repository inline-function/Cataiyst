package com.cataiyst.web

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.design.Ui
import com.cataiyst.design.TaskBoxGlyph

/**
 * The Markdown reader, block by block, following the Android reader's rules (checklist §9):
 * 16dp side margin with 8dp vertical, heading levels mapped to the title styles, a 3dp quote
 * rule, a 28dp marker column so wrapped list items return under their text, code blocks on
 * surfaceContainerHigh with rounded 12dp corners and no wrapping, and tables with a 0.5dp
 * outline. Inline emphasis, code, links and strikethrough are styled per run.
 */
@Composable
internal fun MarkdownReader(source: String) {
    val blocks = parseMarkdown(source)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = Ui.l, vertical = Ui.s),
        verticalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        blocks.forEach { block -> MdBlockView(block) }
    }
}

@Composable
private fun MdBlockView(block: MdBlock) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    when (block) {
        is MdBlock.Heading -> Text(
            inline(block.text),
            style = when (block.level) {
                1 -> type.titleLarge
                2 -> type.titleMedium
                else -> type.titleSmall
            },
            modifier = Modifier.padding(top = if (block.level <= 2) Ui.m else 0.dp),
        )

        is MdBlock.Paragraph -> Text(inline(block.text), style = type.bodyMedium)

        is MdBlock.Quote -> Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(Ui.s),
        ) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(scheme.outlineVariant, RoundedCornerShape(2.dp)))
            Text(
                inline(block.text),
                style = type.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }

        is MdBlock.ListItem -> Row(
            Modifier.fillMaxWidth().padding(start = Ui.m * block.level),
            horizontalArrangement = Arrangement.spacedBy(Ui.s),
        ) {
            // The marker column is fixed so a wrapped item's second line comes back under its
            // text rather than under the bullet.
            Box(Modifier.size(Ui.chip), contentAlignment = Alignment.TopCenter) {
                when {
                    block.checked != null -> TaskBoxGlyph(block.checked, Modifier.padding(top = Ui.xs))
                    block.ordered -> Text(scriptAwareAnnotatedString("${block.number}."),
                        style = type.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    // A drawn dot, not a middot: its vertical position would depend on the font.
                    else -> Box(
                        Modifier.padding(top = 7.dp).size(5.dp).background(scheme.primary, CircleShape),
                    )
                }
            }
            Text(inline(block.text), style = type.bodyMedium, modifier = Modifier.weight(1f))
        }

        is MdBlock.Code -> Surface(
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            shape = RoundedCornerShape(Ui.m),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = Ui.s)) {
                if (block.info.isNotBlank()) {
                    Text(scriptAwareAnnotatedString(block.info),
                        style = type.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Ui.m),
                    )
                }
                // No wrapping: a code block that wraps is a block whose shape was lost.
                Text(scriptAwareAnnotatedString(block.text),
                    style = type.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 18.sp,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                        .padding(horizontal = Ui.m, vertical = Ui.xs),
                )
            }
        }

        is MdBlock.Table -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.s))
                .background(scheme.surfaceContainerHigh),
        ) {
            TableRow(block.header, header = true)
            block.rows.forEach { cells -> TableRow(cells, header = false) }
        }

        MdBlock.Divider -> HorizontalDivider(
            Modifier.padding(vertical = Ui.s),
            thickness = 1.dp,
            color = scheme.outlineVariant,
        )

        MdBlock.Blank -> Box(Modifier.height(2.dp))
    }
}

@Composable
private fun TableRow(cells: List<String>, header: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(if (header) scheme.surfaceContainerHigh else Color.Transparent)
            .padding(horizontal = Ui.s, vertical = Ui.xs),
        horizontalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        cells.forEach { cell ->
            Text(
                inline(cell),
                style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                color = if (header) scheme.onSurface else scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Inline runs: bold, italic, strikethrough, inline code and links, styled with the colour roles
 * the checklist names. An unclosed marker is left as literal text rather than swallowing the line.
 */
@Composable
internal fun inline(text: String): AnnotatedString {
    val scheme = MaterialTheme.colorScheme
    val codeBackground = scheme.outlineVariant.copy(alpha = 0.35f)
    val cjkFont = cjkFontFamily()
    return buildAnnotatedString {
        var index = 0
        while (index < text.length) {
            val rest = text.substring(index)
            when {
                rest.startsWith("**") && rest.indexOf("**", 2) > 0 -> {
                    val end = rest.indexOf("**", 2)
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendScriptAware(rest.substring(2, end), cjkFont) }
                    index += end + 2
                }
                rest.startsWith("~~") && rest.indexOf("~~", 2) > 0 -> {
                    val end = rest.indexOf("~~", 2)
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendScriptAware(rest.substring(2, end), cjkFont) }
                    index += end + 2
                }
                rest.startsWith("`") && rest.indexOf("`", 1) > 0 -> {
                    val end = rest.indexOf("`", 1)
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            color = scheme.tertiary,
                            background = codeBackground,
                        ),
                    ) { appendScriptAware(rest.substring(1, end), cjkFont) }
                    index += end + 1
                }
                rest.startsWith("[") && rest.contains("](") && rest.indexOf(")", rest.indexOf("](")) > 0 -> {
                    val close = rest.indexOf("](")
                    val end = rest.indexOf(")", close)
                    withStyle(SpanStyle(color = scheme.secondary, textDecoration = TextDecoration.Underline)) {
                        appendScriptAware(rest.substring(1, close), cjkFont)
                    }
                    index += end + 1
                }
                rest.startsWith("*") && rest.indexOf("*", 1) > 0 -> {
                    val end = rest.indexOf("*", 1)
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendScriptAware(rest.substring(1, end), cjkFont) }
                    index += end + 1
                }
                else -> {
                    appendScriptAware(text.substring(index, index + 1), cjkFont)
                    index++
                }
            }
        }
    }
}
