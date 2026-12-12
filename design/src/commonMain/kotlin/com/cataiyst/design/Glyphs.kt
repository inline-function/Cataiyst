package com.cataiyst.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A project's marker on the home list: a filled folder in the accent, no outline.
 * `Icons.Folder` is not in material-icons-core, and at this size an outline reads as a smudge.
 */
@Composable
fun FolderGlyph(modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    Canvas(modifier.size(38.dp, 30.dp)) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(h * 0.18f)
        drawRoundRect(tint, Offset(0f, 0f), Size(w * 0.48f, h * 0.42f), cornerRadius = r)
        drawRoundRect(tint, Offset(0f, h * 0.16f), Size(w, h * 0.84f), cornerRadius = r)
    }
}

/**
 * The conversation's own affordance in the top bar. `Icons.Chat` is not in
 * material-icons-core, and an envelope would say "mail" on a screen about a group chat.
 */
@Composable
fun BubbleGlyph(modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    Canvas(modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        drawRoundRect(tint, Offset(0f, h * 0.06f), Size(w, h * 0.72f), cornerRadius = CornerRadius(w * 0.24f))
        drawPath(
            Path().apply {
                moveTo(w * 0.2f, h * 0.7f)
                lineTo(w * 0.2f, h)
                lineTo(w * 0.46f, h * 0.7f)
                close()
            },
            tint,
        )
    }
}

/**
 * The state of a task line, as a box rather than as the four characters that spell it in the buffer.
 * `[ ]` is what a grep finds; this is what a reader sees. The two are allowed to disagree because
 * only one of them is a file.
 */
@Composable
fun TaskBoxGlyph(checked: Boolean, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier.size(Ui.glyph)) {
        val box = size.width
        val r = CornerRadius(box * 0.26f)
        val thick = box * 0.14f
        if (checked) {
            drawRoundRect(tint, Offset.Zero, Size(box, box), cornerRadius = r)
            // The tick is two strokes, not a font's check mark: at 15dp the checkmark a system font
            // substitutes is either invisible or the wrong weight, and it has no colour to inherit.
            drawLine(scheme.surface, Offset(box * 0.24f, box * 0.52f), Offset(box * 0.43f, box * 0.71f), strokeWidth = thick, cap = StrokeCap.Round)
            drawLine(scheme.surface, Offset(box * 0.43f, box * 0.71f), Offset(box * 0.78f, box * 0.29f), strokeWidth = thick, cap = StrokeCap.Round)
        } else {
            drawRoundRect(
                scheme.outlineVariant,
                Offset(thick / 2f, thick / 2f),
                Size(box - thick, box - thick),
                cornerRadius = r,
                style = Stroke(width = thick),
            )
        }
    }
}

/**
 * The reading half of the mode switch. `Icons.Default.Visibility` is not in material-icons-core, and
 * an eye is the one shape everybody agrees means "this is shown to you, not typed by you" — a
 * document outline would say "a file", which the tab already said.
 */
@Composable
fun ReadGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    Canvas(modifier.size(Ui.glyph)) {
        val w = size.width
        val h = size.height
        val thick = h * 0.13f
        drawPath(
            Path().apply {
                moveTo(0f, h * 0.5f)
                quadraticBezierTo(w * 0.5f, -h * 0.04f, w, h * 0.5f)
                quadraticBezierTo(w * 0.5f, h * 1.04f, 0f, h * 0.5f)
                close()
            },
            tint,
            style = Stroke(width = thick),
        )
        drawCircle(tint, radius = h * 0.21f, center = Offset(w * 0.5f, h * 0.5f))
    }
}

/**
 * "别人在这台机器上跑了一条命令": the hollow triangle the log spells, filled just enough to
 * read at 16dp. It is not a play button — it marks the row as someone else's hand, which is the
 * one fact the project history has to keep straight after the grant list lets a package in.
 */
@Composable
fun ExecGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, glyphSize: Dp = Ui.glyph) {
    Canvas(modifier.size(glyphSize)) {
        val w = size.width
        val h = size.height
        val thick = w * 0.11f
        val path = Path().apply {
            moveTo(w * 0.24f, h * 0.18f)
            lineTo(w * 0.80f, h * 0.50f)
            lineTo(w * 0.24f, h * 0.82f)
            close()
        }
        drawPath(path, tint, style = Stroke(width = thick, join = StrokeJoin.Round, cap = StrokeCap.Round))
    }
}

/** git-branch: two nodes on a trunk, one node reached by a limb leaving it. */
@Composable
fun BranchGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, glyphSize: Dp = Ui.glyph) {
    Canvas(modifier.size(glyphSize)) {
        val w = size.width
        val h = size.height
        val thick = w * 0.11f
        val node = w * 0.115f
        val trunk = w * 0.25f
        val top = h * 0.24f
        val bottom = h * 0.76f
        val branch = w * 0.74f

        drawLine(tint, Offset(trunk, top), Offset(trunk, bottom), strokeWidth = thick, cap = StrokeCap.Round)
        drawLine(tint, Offset(trunk, h * 0.52f), Offset(branch, top), strokeWidth = thick, cap = StrokeCap.Round)
        drawCircle(tint, node, Offset(trunk, top))
        drawCircle(tint, node, Offset(trunk, bottom))
        drawCircle(tint, node, Offset(branch, top))
    }
}

/** The requirement outline an attachment carries; paperclip arrives as full-colour emoji otherwise. */
@Composable
fun DocumentGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    Canvas(modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val thick = w * 0.09f
        val left = w * 0.2f
        val right = w * 0.8f
        val fold = w * 0.56f
        val shoulder = h * 0.24f

        // A sheet with a corner turned down, drawn as edges because a 14dp fill reads as a blob.
        drawLine(tint, Offset(left, 0f), Offset(fold, 0f), strokeWidth = thick)
        drawLine(tint, Offset(fold, 0f), Offset(right, shoulder), strokeWidth = thick)
        drawLine(tint, Offset(right, shoulder), Offset(right, h), strokeWidth = thick)
        drawLine(tint, Offset(right, h), Offset(left, h), strokeWidth = thick)
        drawLine(tint, Offset(left, h), Offset(left, 0f), strokeWidth = thick)
        drawLine(tint, Offset(fold, 0f), Offset(fold, shoulder), strokeWidth = thick)
        drawLine(tint, Offset(fold, shoulder), Offset(right, shoulder), strokeWidth = thick)
        drawLine(tint, Offset(left + w * 0.18f, h * 0.6f), Offset(right - w * 0.1f, h * 0.6f), strokeWidth = thick)
    }
}

/**
 * A single call costs tens of seconds on a reasoning model. Breathing dots plus a
 * ticking clock is the difference between "it is working" and "it froze".
 */
@Composable
fun ThinkingDots(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "thinking")
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (index in 0 until 3) {
            val alpha = transition.animateFloat(
                initialValue = 0.24f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(480, delayMillis = index * 150, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$index",
            )
            // The alpha is read in the draw layer, not during composition: doing it above put
            // the whole speaker row back through composition sixty times a second for a dot.
            Box(
                Modifier
                    .size(5.dp)
                    .graphicsLayer { this.alpha = alpha.value }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}
