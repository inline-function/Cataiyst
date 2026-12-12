package com.cataiyst.editor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.state.EditorController
import kotlinx.coroutines.launch

/** Where a long press asked for a menu, and what was under it. */
data class EditorMenuRequest(
    val position: Offset,
    val offset: Int,
    val line: Int,
    val column: Int,
    val selection: DocumentRange?,
)

/**
 * One button in a floating editor menu.
 *
 * The icon is a slot rather than a drawable because the kernel draws its own glyphs: an editor
 * menu holds four shapes, and taking on an icon library to own four shapes nobody else uses would
 * make the engine depend on a package for something smaller than the dependency.
 */
class EditorAction(
    val id: String,
    val label: String,
    val onClick: () -> Unit,
    val icon: @Composable (Modifier, Color) -> Unit,
)

/**
 * The four operations a selection offers: take all of it, put it on the clipboard, move it there,
 * or put something back.
 *
 * These live in the engine rather than the app because they are operations on the document and the
 * selection, which only the engine holds. The clipboard is the one outside thing they touch, and it
 * is reached through a Local, so the app still decides what the device's clipboard is.
 */
@Composable
fun rememberSelectionActions(controller: EditorController): List<EditorAction> {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    return remember(controller, clipboard, scope) {
        listOf(
            EditorAction("selectAll", "全选", { controller.selectAll() }) { modifier, tint -> SelectAllGlyph(tint, modifier) },
            EditorAction("copy", "复制", {
                val text = controller.selectedText()
                scope.launch { clipboard.setText(AnnotatedString(text)) }
            }) { modifier, tint -> CopyGlyph(tint, modifier) },
            EditorAction("cut", "剪切", {
                val text = controller.selectedText()
                scope.launch {
                    clipboard.setText(AnnotatedString(text))
                    controller.deleteBackward()
                }
            }) { modifier, tint -> CutGlyph(tint, modifier) },
            EditorAction("paste", "粘贴", {
                scope.launch { controller.type(clipboard.getText()?.text.orEmpty()) }
            }) { modifier, tint -> PasteGlyph(tint, modifier) },
        )
    }
}

/**
 * Every glyph is authored on a 24 unit grid so the shapes stay legible at any icon size: [u] is
 * one unit in pixels, and the stroke is a fixed fraction of the glyph rather than a fixed dp.
 */
@Composable
private fun SelectAllGlyph(tint: Color, modifier: Modifier = Modifier) {
    Glyph(modifier) { u, line ->
        val bracket = Path().apply {
            corner(u, 3f, 3f, 1f, 1f)
            corner(u, 21f, 3f, -1f, 1f)
            corner(u, 3f, 21f, 1f, -1f)
            corner(u, 21f, 21f, -1f, -1f)
        }
        drawPath(bracket, tint, style = Stroke(width = line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawRect(tint, Offset(9f * u, 9f * u), Size(6f * u, 6f * u))
    }
}

@Composable
private fun CopyGlyph(tint: Color, modifier: Modifier = Modifier) {
    Glyph(modifier) { u, line ->
        val behind = Path().apply {
            moveTo(4f * u, 15f * u)
            lineTo(4f * u, 4f * u)
            lineTo(15f * u, 4f * u)
        }
        val sheet = Path().apply { addRect(Rect(8f * u, 8f * u, 20f * u, 20f * u)) }
        drawPath(behind, tint, style = Stroke(width = line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(sheet, tint, style = Stroke(width = line, join = StrokeJoin.Round))
    }
}

@Composable
private fun CutGlyph(tint: Color, modifier: Modifier = Modifier) {
    Glyph(modifier) { u, line ->
        val ring = Stroke(width = line)
        drawCircle(tint, 2.7f * u, Offset(6f * u, 7f * u), style = ring)
        drawCircle(tint, 2.7f * u, Offset(6f * u, 17f * u), style = ring)
        val blades = Path().apply {
            moveTo(8.4f * u, 8.5f * u)
            lineTo(20f * u, 16.6f * u)
            moveTo(8.4f * u, 15.5f * u)
            lineTo(20f * u, 7.4f * u)
        }
        drawPath(blades, tint, style = Stroke(width = line, cap = StrokeCap.Round))
    }
}

@Composable
private fun PasteGlyph(tint: Color, modifier: Modifier = Modifier) {
    Glyph(modifier) { u, line ->
        val board = Path().apply {
            moveTo(9f * u, 4f * u)
            lineTo(5f * u, 4f * u)
            lineTo(5f * u, 21f * u)
            lineTo(20f * u, 21f * u)
            lineTo(20f * u, 4f * u)
            lineTo(16f * u, 4f * u)
        }
        val clip = Path().apply { addRect(Rect(9f * u, 2f * u, 16f * u, 6f * u)) }
        drawPath(board, tint, style = Stroke(width = line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(clip, tint, style = Stroke(width = line, join = StrokeJoin.Round))
    }
}

/** An L from (x, y) toward (dx, dy), four units along each arm, in grid units. */
private fun Path.corner(u: Float, x: Float, y: Float, dx: Float, dy: Float) {
    moveTo(x * u, y * u)
    lineTo(x * u, (y + 4f * dy) * u)
    moveTo(x * u, y * u)
    lineTo((x + 4f * dx) * u, y * u)
}

@Composable
private fun Glyph(modifier: Modifier, content: DrawScope.(Float, Float) -> Unit) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        content(u, 1.8f * u)
    }
}
