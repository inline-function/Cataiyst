package com.cataiyst.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * What a file looks like when nobody is typing into it.
 *
 * Two drawings of one buffer, chosen by type rather than by the caller: markdown gets the block
 * reader, everything else gets its lines. The enum is the registry — adding a language means adding
 * a case here and one in the reader, and not hunting for `endsWith` calls through the page.
 */
internal enum class FileView { Markdown, Plain }

internal fun viewOf(path: String): FileView =
    if (path.endsWith(".md") || path.endsWith(".markdown")) FileView.Markdown else FileView.Plain

/** The read-only half of a file tab, for whichever view the path asked for. */
@Composable
internal fun ReaderSurface(
    view: FileView,
    text: String,
    modifier: Modifier = Modifier,
    imageContext: MarkdownImageContext? = null,
    readerState: LazyListState = rememberLazyListState(),
) {
    when (view) {
        FileView.Markdown -> MarkdownReader(text, modifier, imageContext, readerState)
        FileView.Plain -> PlainReader(text, modifier, readerState)
    }
}

/**
 * The rendered document, as one scrollable column of blocks.
 *
 * Its own LazyColumn rather than the editor's row engine, because a block is not a line: a paragraph
 * wraps to three rows on a phone, and a fence scrolls sideways on its own. The two views stay in step
 * through [MarkdownAst.rowAtLine], which is why every row still carries the source lines behind it.
 */
@Composable
private fun MarkdownReader(
    text: String,
    modifier: Modifier = Modifier,
    imageContext: MarkdownImageContext? = null,
    state: LazyListState = rememberLazyListState(),
) {
    val palette = rememberMdPalette()
    val rows = rememberMarkdownAst(text, palette).rows
    LazyColumn(
        state = state,
        modifier = modifier.padding(horizontal = Ui.l),
        contentPadding = PaddingValues(vertical = Ui.s),
        verticalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        items(rows) { row -> BlockRow(row, palette, imageContext) }
    }
}

@Composable
internal fun MarkdownBlocks(text: String, modifier: Modifier = Modifier) {
    val palette = rememberMdPalette()
    val rows = rememberMarkdownAst(text, palette).rows
    // A Column, not a LazyColumn: these blocks live inside a chat bubble, and a bubble that owns
    // its own vertical scroller fights the timeline that contains it.
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Ui.xs)) {
        rows.forEach { row -> BlockRow(row, palette) }
    }
}

/** One block. Everything here is decided from [MdRow] alone — the tree is not in scope any more. */
@Composable
internal fun BlockRow(
    row: MdRow,
    p: MdPalette,
    imageContext: MarkdownImageContext? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    // Nesting is paid for in indentation rather than in a box per level: on a phone a list two deep
    // would run out of text column long before it ran out of levels.
    val indent = Ui.m * row.level

    when (row.kind) {
        MdKind.Heading -> Text(
            row.text,
            style = when (row.ordinal) {
                1 -> type.titleLarge
                2 -> type.titleMedium
                else -> type.titleSmall
            },
            modifier = Modifier.padding(start = indent, top = if (row.ordinal <= 1) Ui.m else 0.dp),
        )

        MdKind.Paragraph -> Text(
            row.text,
            style = type.bodyMedium,
            modifier = Modifier.padding(start = indent),
        )

        MdKind.Quote -> Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(start = indent),
            horizontalArrangement = Arrangement.spacedBy(Ui.s),
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(scheme.outlineVariant, RoundedCornerShape(2.dp)),
            )
            Text(
                row.text,
                style = type.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }

        MdKind.Bullet, MdKind.Ordered -> Row(
            Modifier
                .fillMaxWidth()
                .padding(start = indent),
            horizontalArrangement = Arrangement.spacedBy(Ui.s),
        ) {
            // The marker column is fixed so a wrapped item's second line comes back under its text
            // rather than under the bullet.
            Box(Modifier.size(Ui.chip), contentAlignment = Alignment.TopCenter) {
                when {
                    row.checked != null -> TaskBoxGlyph(row.checked, Modifier.padding(top = Ui.xs))
                    row.kind == MdKind.Ordered -> Text(
                        "${row.ordinal}.",
                        style = type.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )

                    // A drawn dot, not `·`: at this size the middot reads as a period that escaped
                    // the sentence, and its vertical position depends on whichever font answers.
                    else -> Box(
                        Modifier
                            .padding(top = 7.dp)
                            .size(5.dp)
                            .background(scheme.primary, CircleShape),
                    )
                }
            }
            Text(row.text, style = type.bodyMedium, modifier = Modifier.weight(1f))
        }

        MdKind.Code -> Surface(
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            shape = RoundedCornerShape(Ui.m),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = Ui.s)) {
                if (row.info.isNotBlank()) {
                    Text(
                        row.info,
                        style = type.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Ui.m),
                    )
                }
                // No wrapping: a code block that wraps is a block whose shape was lost, and a
                // horizontal flick costs the reader nothing that scrolling vertically did not.
                Text(
                    row.text,
                    style = type.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .fillMaxWidth()
                        .padding(horizontal = Ui.m, vertical = Ui.xs),
                )
            }
        }

        MdKind.Divider -> HorizontalDivider(
            thickness = 1.dp,
            color = scheme.outlineVariant,
            modifier = Modifier.padding(start = indent, top = Ui.s, bottom = Ui.s),
        )

        MdKind.Table -> row.table?.let { MarkdownTable(it, indent) }

        MdKind.Image -> row.image?.let { MarkdownImageRow(it, indent, imageContext) }

        MdKind.Raw -> Text(
            row.text,
            style = type.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = indent),
        )
    }
}

/** A GFM table with content-sized, horizontally scrollable columns. */
@Composable
private fun MarkdownTable(table: MdTable, indent: Dp) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography.bodySmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val columns = table.rows.maxOfOrNull { it.cells.size } ?: return
    val widths = remember(table, type, density) {
        List(columns) { column ->
            val widest = table.rows.maxOfOrNull { row ->
                row.cells.getOrNull(column)?.let { cell ->
                    measurer.measure(cell, type).size.width
                } ?: 0
            } ?: 0
            with(density) {
                maxOf(widest.toDp() + Ui.m * 2, MinTableColumn)
            }
        }
    }

    Column(
        Modifier
            .padding(start = indent)
            .horizontalScroll(rememberScrollState())
            .border(0.5.dp, scheme.outlineVariant, RoundedCornerShape(Ui.s)),
    ) {
        table.rows.forEach { row ->
            Row(
                Modifier.background(
                    if (row.header) scheme.surfaceContainerHigh else Color.Transparent,
                ),
            ) {
                row.cells.forEachIndexed { index, cell ->
                    Text(
                        cell,
                        style = type,
                        color = if (row.header) scheme.onSurface else scheme.onSurfaceVariant,
                        textAlign = table.alignments.getOrNull(index).toTextAlign(),
                        modifier = Modifier
                            .width(widths.getOrElse(index) { MinTableColumn })
                            .border(0.5.dp, scheme.outlineVariant)
                            .padding(horizontal = Ui.s, vertical = Ui.xs),
                    )
                }
            }
        }
    }
}

private fun MdAlign?.toTextAlign(): TextAlign = when (this) {
    MdAlign.Center -> TextAlign.Center
    MdAlign.End -> TextAlign.End
    else -> TextAlign.Start
}

/** An image row, with the alt text as both the loading label and the failure fallback. */
@Composable
private fun MarkdownImageRow(image: MdImage, indent: Dp, context: MarkdownImageContext?) {
    val scheme = MaterialTheme.colorScheme
    val state = rememberMarkdownImage(image.destination, context)
    val label = image.alt.ifBlank { image.destination }
    when (state) {
        is MarkdownImageState.Loaded -> Image(
            bitmap = state.bitmap.asImageBitmap(),
            contentDescription = label,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .padding(start = indent)
                .fillMaxWidth()
                .heightIn(max = MaxImageHeight)
                .clip(RoundedCornerShape(Ui.m)),
        )

        MarkdownImageState.Loading -> Text(
            "图片加载中… $label",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = indent),
        )

        MarkdownImageState.Failed -> Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = indent),
        )
    }
}

private val MinTableColumn = 88.dp
private val MaxImageHeight = 420.dp

/** The buffer's own lines, in the editor's face but without a caret in it. */
@Composable
private fun PlainReader(
    text: String,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
) {
    val type = MaterialTheme.typography
    val lines = text.lines()
    LazyColumn(
        state = state,
        modifier = modifier.padding(horizontal = Ui.l),
        contentPadding = PaddingValues(vertical = Ui.s),
    ) {
        items(lines) { line ->
            Text(line, style = type.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}

/**
 * The mode switch, in the corner of a file tab.
 *
 * Two segments, one filled: the pair is the state, so showing only the way back would leave the
 * reader unable to say which of the two it is looking at. Both are always named — 阅读 is the
 * default and the less obvious of the two, and a control that hides it hides the mode instead.
 */
@Composable
internal fun ViewToggle(reading: Boolean, onReading: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurfaceVariant,
        shape = CircleShape,
        tonalElevation = 0.dp,
        modifier = modifier.height(Ui.chip),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ModeSegment("阅读", selected = reading, onClick = { onReading(true) }) { ReadGlyph() }
            ModeSegment("编辑", selected = !reading, onClick = { onReading(false) }) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(Ui.glyph))
            }
        }
    }
}

@Composable
private fun ModeSegment(label: String, selected: Boolean, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (selected) scheme.secondaryContainer else Color.Transparent,
        tween(160),
        label = "modeBackground",
    )
    val content by animateColorAsState(
        if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        tween(160),
        label = "modeContent",
    )
    Surface(
        color = background,
        contentColor = content,
        shape = CircleShape,
        onClick = onClick,
        // Full height: the pill is the selected state, and a pill shorter than its capsule looks
        // like a mistake rather than a choice.
        modifier = Modifier.fillMaxHeight(),
    ) {
        Row(
            Modifier.padding(horizontal = Ui.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui.xs),
        ) {
            glyph()
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
