package com.cataiyst.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.editor.EditorStyle
import com.cataiyst.editor.completion.CompletionEntry

/**
 * The list that floats under the caret's row.
 *
 * Drawn by the surface rather than handed to `Popup`, for the same reason as the selection
 * toolbar: the anchor is a document position, and the surface is the only thing that knows where
 * that is on screen.
 *
 * The shape is two lines per entry — the token, then why it is on the list — which is what makes
 * a short label readable: `fun` on its own says nothing, `fun · 函数声明` says enough to pick.
 *
 * Every measure here is in dp, not derived from the text: the panel is the same box whether the
 * source returns one entry or forty, and the same box whatever the font size, so it stops moving
 * under the eye while the user is reading it.
 */
@Composable
internal fun CompletionPopup(
    entries: List<CompletionEntry>,
    onPick: (CompletionEntry) -> Unit,
    style: EditorStyle,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(style.popupBackground)
            .fillMaxWidth()
            .heightIn(max = RowHeight * MaxRows + PanelPad * 2)
            .verticalScroll(rememberScrollState())
            .padding(vertical = PanelPad),
    ) {
        entries.forEach { entry ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(RowHeight)
                    .clickable { onPick(entry) }
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = entry.label,
                    style = style.textStyle.copy(
                        color = style.popupContentColor,
                        lineHeight = LabelLine,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(top = LabelTop),
                )
                BasicText(
                    text = entry.detail,
                    style = style.textStyle.copy(
                        color = style.popupContentColor.copy(alpha = 0.62f),
                        fontSize = style.fontSize * 0.82f,
                        lineHeight = DetailLine,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(bottom = DetailBottom),
                )
            }
        }
    }
}

private val RowHeight: Dp = 46.dp

/** The panel's own breathing room, which the height cap has to pay for as well as the rows. */
private val PanelPad = 3.dp

/**
 * The two lines of an entry are anchored to opposite ends of its row: the token to the top, the
 * reason for it to the bottom, each behind its own margin. Stacking them instead lets whatever
 * slack the line heights leave fall in one place, and it always lands at the bottom, which is how
 * the pair ends up sitting high in a row that is tall enough to hold it.
 */
private val LabelTop = 8.dp
private val LabelLine = 18.sp
private val DetailLine = 14.sp
private val DetailBottom = 6.dp

/** A list taller than this is a ranking problem for the source, not a scrolling problem here. */
private const val MaxRows = 3
