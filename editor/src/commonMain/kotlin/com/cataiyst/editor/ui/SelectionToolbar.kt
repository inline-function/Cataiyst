package com.cataiyst.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cataiyst.editor.EditorStyle

/**
 * The row of icons that floats over a selection.
 *
 * It is drawn by the surface rather than handed to `Popup` because the anchor is a document
 * position: the surface already knows where the selection is on screen, and a popup would be given
 * a second coordinate system to agree with and would then be free to disagree with it.
 */
@Composable
internal fun SelectionToolbar(
    actions: List<EditorAction>,
    style: EditorStyle,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(style.popupBackground)
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEach { action ->
            IconButton(
                onClick = action.onClick,
                modifier = Modifier
                    .size(36.dp)
                    .semantics { contentDescription = action.label },
            ) {
                action.icon(Modifier.size(20.dp), style.popupContentColor)
            }
        }
    }
}
