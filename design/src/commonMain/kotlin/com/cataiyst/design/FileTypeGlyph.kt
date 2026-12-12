package com.cataiyst.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp

/**
 * The file row's icon: the same folded sheet every file shares, with the kind marked
 * inside it. At 14dp a brand mark is a smudge, so the mark is words where words help
 * (the extension, uppercase) and a small drawn sign where they do not (image peaks,
 * a play triangle, a note). Colour carries the category; the dirty state still wins.
 */
@Composable
fun FileTypeGlyph(
    path: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val measurer = rememberTextMeasurer()
    val kind = fileIconKindFor(path)
    val badge = fileIconBadgeFor(path)
    Canvas(modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val thick = w * 0.09f
        val left = w * 0.2f
        val right = w * 0.8f
        val fold = w * 0.56f
        val shoulder = h * 0.24f

        drawLine(tint, Offset(left, 0f), Offset(fold, 0f), strokeWidth = thick)
        drawLine(tint, Offset(fold, 0f), Offset(right, shoulder), strokeWidth = thick)
        drawLine(tint, Offset(right, shoulder), Offset(right, h), strokeWidth = thick)
        drawLine(tint, Offset(right, h), Offset(left, h), strokeWidth = thick)
        drawLine(tint, Offset(left, h), Offset(left, 0f), strokeWidth = thick)
        drawLine(tint, Offset(fold, 0f), Offset(fold, shoulder), strokeWidth = thick)
        drawLine(tint, Offset(fold, shoulder), Offset(right, shoulder), strokeWidth = thick)

        val innerLeft = left + w * 0.1f
        val innerRight = right - w * 0.1f
        val innerW = innerRight - innerLeft
        when (kind) {
            FileIconKind.Plain -> drawLine(
                tint,
                Offset(left + w * 0.18f, h * 0.6f),
                Offset(right - w * 0.1f, h * 0.6f),
                strokeWidth = thick,
            )
            FileIconKind.Image -> {
                val base = h * 0.68f
                val peak1 = Offset(innerLeft + innerW * 0.08f, base)
                val peak2 = Offset(innerLeft + innerW * 0.52f, h * 0.42f)
                val peak3 = Offset(innerLeft + innerW * 0.94f, base)
                drawLine(tint, peak1, peak2, strokeWidth = thick, cap = StrokeCap.Round)
                drawLine(tint, peak2, peak3, strokeWidth = thick, cap = StrokeCap.Round)
                drawLine(tint, Offset(innerLeft, base), Offset(innerRight, base), strokeWidth = thick, cap = StrokeCap.Round)
            }
            FileIconKind.Video -> {
                val cx = (innerLeft + innerRight) / 2f
                val cy = h * 0.56f
                val r = minOf(innerW, h * 0.42f) * 0.5f
                drawPath(
                    Path().apply {
                        moveTo(cx - r * 0.7f, cy - r)
                        lineTo(cx - r * 0.7f, cy + r)
                        lineTo(cx + r, cy)
                        close()
                    },
                    tint,
                )
            }
            FileIconKind.Audio -> {
                val stemX = innerLeft + innerW * 0.62f
                val noteY = h * 0.66f
                val headW = innerW * 0.3f
                val headH = headW * 0.75f
                drawLine(tint, Offset(stemX, h * 0.3f), Offset(stemX, noteY), strokeWidth = thick, cap = StrokeCap.Round)
                drawOval(
                    tint,
                    topLeft = Offset(stemX - headW, noteY - headH / 2f),
                    size = androidx.compose.ui.geometry.Size(headW, headH),
                )
                drawLine(tint, Offset(stemX, h * 0.3f), Offset(stemX - headW * 0.9f, h * 0.42f), strokeWidth = thick, cap = StrokeCap.Round)
            }
            else -> {
                val style = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = TextUnit(badge.length.coerceAtLeast(1).let {
                        when (it) {
                            1 -> 6.5f
                            2 -> 5.5f
                            3 -> 4.5f
                            else -> 3.8f
                        }
                    }, TextUnitType.Sp),
                    color = tint,
                )
                val measured = measurer.measure(badge, style)
                drawText(
                    measured,
                    topLeft = Offset(
                        innerLeft + (innerW - measured.size.width) / 2f,
                        h * 0.56f - measured.size.height / 2f,
                    ),
                )
            }
        }
    }
}
