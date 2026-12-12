package com.cataiyst.app

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cataiyst.design.FileIconKind
import com.cataiyst.design.fileIconBadgeFor
import com.cataiyst.design.fileIconKindFor
import com.cataiyst.editor.EditorStyle

/**
 * One place for the numbers a screen is allowed to use. All of them sit on a 4dp grid,
 * and [gutter] is exactly avatar + gap so rows in a list all begin on the same vertical line.
 */
object Ui {
    val xs = com.cataiyst.design.Ui.xs
    val s = com.cataiyst.design.Ui.s
    val m = com.cataiyst.design.Ui.m
    val l = com.cataiyst.design.Ui.l
    val xl = com.cataiyst.design.Ui.xl

    val avatar = com.cataiyst.design.Ui.avatar
    val glyph = com.cataiyst.design.Ui.glyph
    val chip = com.cataiyst.design.Ui.chip

    /** 28 + 8: the column every non-user row is indented to. */
    val gutter = com.cataiyst.design.Ui.gutter
}

/**
 * The palette is fixed rather than taken from the wallpaper: one accent, held across the
 * whole app, is what makes a screen read as a product instead of as system settings.
 * This is still "no hardcoded colours" in the sense that matters — the hexes live here
 * and nowhere else, and every call site keeps naming roles.
 *
 * The accent is magenta and the error is orange-red on purpose. They sit on the same
 * wheel otherwise, and the one screen that shows both is the one that has to stay legible.
 */
@Composable
fun CataiystColorScheme(): ColorScheme = com.cataiyst.design.CataiystColorScheme()

/**
 * A status that lives in a 4dp bar rather than in a coloured block. One loud element per
 * screen stays readable; three full-bleed containers stop meaning anything.
 * Put it first inside `Row(Modifier.height(IntrinsicSize.Min))` so it spans the content.
 */
@Composable
fun AccentBar(color: Color, modifier: Modifier = Modifier) = com.cataiyst.design.AccentBar(color, modifier)

/**
 * The state stripe on a plugin card: blue while the plugin is live, [ColorScheme.error] once it is
 * off. Blue sits outside the rose accent on purpose — "this plugin is running" is a state, not
 * branding, and it must not read as the same thing as a selected tab.
 */
@Composable
fun pluginStateColor(enabled: Boolean): Color = com.cataiyst.design.pluginStateColor(enabled)

/**
 * Additions in a diff. Green sits outside the rose accent on purpose — like the plugin state stripe,
 * "+" is a fact about the change, not branding, and it must not read as the selected tint.
 */
@Composable
fun diffAddedColor(): Color = com.cataiyst.design.diffAddedColor()

/**
 * 操作 rows carry their verdict in a short bar rather than [AccentBar]'s full-height one:
 * the rows sit shoulder to shoulder with no gap, so a bar that spanned each row would
 * read as one continuous stripe and stop saying anything about the individual verdicts.
 */
@Composable
fun ToneBar(color: Color, modifier: Modifier = Modifier) = com.cataiyst.design.ToneBar(color, modifier)

/**
 * A project's marker on the home list: a filled folder in the accent, no outline.
 * `Icons.Folder` is not in material-icons-core, and at this size an outline reads as a smudge.
 */
@Composable
fun FolderGlyph(modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) =
    com.cataiyst.design.FolderGlyph(modifier, tint)

/**
 * The conversation's own affordance in the top bar. `Icons.Chat` is not in
 * material-icons-core, and an envelope would say "mail" on a screen about a group chat.
 */
@Composable
fun BubbleGlyph(modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) =
    com.cataiyst.design.BubbleGlyph(modifier, tint)

/**
 * The state of a task line, as a box rather than as the four characters that spell it in the buffer.
 * `[ ]` is what a grep finds; this is what a reader sees. The two are allowed to disagree because
 * only one of them is a file.
 */
@Composable
fun TaskBoxGlyph(checked: Boolean, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) =
    com.cataiyst.design.TaskBoxGlyph(checked, modifier, tint)

/**
 * The reading half of the mode switch. `Icons.Default.Visibility` is not in material-icons-core, and
 * an eye is the one shape everybody agrees means "this is shown to you, not typed by you" — a
 * document outline would say "a file", which the tab already said.
 */
@Composable
fun ReadGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    com.cataiyst.design.ReadGlyph(modifier, tint)

/**
 * Green, blue and amber have no Material 3 role to borrow: the palette gives a brand
 * accent, a tertiary and an error, and none of those means "this finished fine" or
 * "this is running". They are named here, once, for the same reason the accent is —
 * call sites keep naming a tone and never a hex.
 */
@Composable
fun SuccessColor(): Color = com.cataiyst.design.SuccessColor()

@Composable
fun RunningColor(): Color = com.cataiyst.design.RunningColor()

@Composable
fun WarningColor(): Color = com.cataiyst.design.WarningColor()

/**
 * The editor's palette, read off the same color roles the rest of the page uses. The kernel
 * takes its colors as arguments and ships no defaults, so this stays the only place they are
 * decided — the same rule that keeps every other hex in this file.
 */
@Composable
fun editorStyle(ligatures: Boolean = true): EditorStyle =
    com.cataiyst.design.editorStyle(ligatures, com.cataiyst.editor.JetBrainsMono)

/**
 * "别人在这台机器上跑了一条命令": the hollow triangle the log spells `▷`, filled just enough to
 * read at 16dp. It is not a play button — it marks the row as someone else's hand, which is the
 * one fact the project history has to keep straight after the grant list lets a package in.
 */
@Composable
fun ExecGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, glyphSize: Dp = Ui.glyph) =
    com.cataiyst.design.ExecGlyph(modifier, tint, glyphSize)

/** git-branch: two nodes on a trunk, one node reached by a limb leaving it. */
@Composable
fun BranchGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, glyphSize: Dp = Ui.glyph) =
    com.cataiyst.design.BranchGlyph(modifier, tint, glyphSize)

/** The requirement outline an attachment carries; `📎` arrives as full-colour emoji. */
@Composable
fun DocumentGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    com.cataiyst.design.DocumentGlyph(modifier, tint)

/**
 * The file row's icon: the same folded sheet every file shares, with the kind marked
 * inside it. At 14dp a brand mark is a smudge, so the mark is words where words help
 * (the extension, uppercase) and a small drawn sign where they don't (image peaks,
 * a play triangle, a note). Colour carries the category; the dirty state still wins.
 */
@Composable
fun FileTypeGlyph(
    path: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) = com.cataiyst.design.FileTypeGlyph(path, modifier, tint)

/**
 * A single call costs tens of seconds on a reasoning model. Breathing dots plus a
 * ticking clock is the difference between "it is working" and "it froze".
 */
@Composable
fun ThinkingDots(color: Color, modifier: Modifier = Modifier) =
    com.cataiyst.design.ThinkingDots(color, modifier)
