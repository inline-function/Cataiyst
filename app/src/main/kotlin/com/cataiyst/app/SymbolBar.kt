package com.cataiyst.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

/** What the control row says on its face, and what tapping it does. */
private enum class ControlKey(
    val label: String,
    val insert: String? = null,
    val icon: ImageVector? = null,
    /** Which way this key moves the caret; null for the keys that type. */
    val move: CaretMove? = null,
    /** A sticky modifier whose shortcut panel this key opens. */
    val modifier: String? = null,
    /** Relative width in the control row. Arrows are narrower so nine keys fit one screen. */
    val weight: Float = 1f,
    val escape: Boolean = false,
) {
    Tab("Tab", insert = "\t"),
    Ctrl("Ctrl", modifier = "ctrl"),
    Alt("Alt", modifier = "alt"),
    Shift("Shift", modifier = "shift"),
    Esc("Esc", escape = true),
    Up("", icon = Icons.Default.KeyboardArrowUp, move = CaretMove.Up, weight = 0.7f),
    Down("", icon = Icons.Default.KeyboardArrowDown, move = CaretMove.Down, weight = 0.7f),
    Left("", icon = Icons.Default.KeyboardArrowLeft, move = CaretMove.Left, weight = 0.7f),
    Right("", icon = Icons.Default.KeyboardArrowRight, move = CaretMove.Right, weight = 0.7f),
}

/** Which way a control key asks the caret to go. */
internal enum class CaretMove { Up, Down, Left, Right }

/**
 * The symbol bar under the editor: markdown's punctuation, one tap from the caret.
 *
 * Small on purpose — it is furniture for the thumb, not a second keyboard. The control row, when
 * switched on, sits above the symbols and never shares their row. imePadding keeps the bar out of
 * the keyboard's way: the surface above it is what types, and the bar must not slide under the keys.
 */
@Composable
internal fun SymbolBar(
    onInsert: (String) -> Unit,
    onMove: (CaretMove) -> Unit = {},
    shortcuts: List<ShortcutBinding> = emptyList(),
    onRunShortcut: (ShortcutBinding) -> Unit = {},
    activeModifiers: Set<String> = emptySet(),
    onToggleModifier: (String) -> Unit = {},
    onEscape: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var anchor by remember { mutableStateOf<Rect?>(null) }
    Column(modifier.fillMaxWidth().imePadding().animateContentSize(tween(180))) {
        AnimatedVisibility(
            visible = EditorSettings.symbolControls,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(100)),
        ) {
            Surface(
                color = scheme.surfaceContainerLow,
                contentColor = scheme.onSurfaceVariant,
                shape = RoundedCornerShape(Ui.s),
                modifier = Modifier.fillMaxWidth().padding(bottom = Ui.xs),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { anchor = it.boundsInWindow() }
                        .padding(horizontal = Ui.s, vertical = Ui.xs),
                    horizontalArrangement = Arrangement.spacedBy(Ui.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ControlKey.entries.forEach { key ->
                        ControlCell(
                            key = key,
                            active = key.modifier != null && key.modifier in activeModifiers,
                            modifier = Modifier.weight(key.weight),
                            onInsert = onInsert,
                            onMove = onMove,
                            onModifier = onToggleModifier,
                            onEscape = onEscape,
                        )
                    }
                }
            }
        }
        Surface(
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            shape = RoundedCornerShape(Ui.s),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (EditorSettings.symbolBarFull) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Ui.xs),
                    verticalArrangement = Arrangement.spacedBy(Ui.xs),
                    modifier = Modifier.padding(Ui.s),
                ) {
                    MarkdownSymbols.forEach { symbol -> SymbolCell(symbol, onInsert) }
                }
            } else {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(Ui.s),
                    horizontalArrangement = Arrangement.spacedBy(Ui.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MarkdownSymbols.forEach { symbol -> SymbolCell(symbol, onInsert) }
                }
            }
        }
    }

    if (
        EditorSettings.symbolControls &&
        EditorSettings.shortcutOverlay &&
        activeModifiers.isNotEmpty()
    ) {
        val matches = shortcuts.filter { binding ->
            binding.enabled &&
                ("ctrl" !in activeModifiers || binding.chord.ctrl) &&
                ("alt" !in activeModifiers || binding.chord.alt) &&
                ("shift" !in activeModifiers || binding.chord.shift)
        }
        val panelWidth = (LocalConfiguration.current.screenWidthDp.dp - 24.dp).coerceAtLeast(240.dp)
        Popup(
            popupPositionProvider = AboveControlRow(anchor),
            onDismissRequest = { activeModifiers.forEach(onToggleModifier) },
            // Not focusable: the IME must keep its connection to the editor so the next typed
            // character can become the second half of the chord.
            properties = PopupProperties(
                focusable = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
        ) {
            Surface(
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
                shape = RoundedCornerShape(Ui.m),
                tonalElevation = 3.dp,
            ) {
                Column(
                    Modifier
                        .width(panelWidth)
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        activeModifiers.sorted().joinToString("+") { it.replaceFirstChar(Char::uppercase) } +
                            " 快捷键",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                    )
                    if (matches.isEmpty()) {
                        Text(
                            "当前没有可用快捷键。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    } else {
                        matches.chunked(2).forEach { pair ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Ui.xs),
                            ) {
                                pair.forEach { binding ->
                                    ShortcutCard(
                                        binding = binding,
                                        onClick = {
                                            onRunShortcut(binding)
                                            activeModifiers.forEach(onToggleModifier)
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutCard(
    binding: ShortcutBinding,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    // Not a clickable Surface: Material's interactive Surface enforces a 48dp minimum touch
    // target, which is why the cards looked almost twice as tall as their one line of text.
    Row(
        modifier
            .clip(RoundedCornerShape(Ui.s))
            .background(scheme.surfaceContainer)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(Ui.s))
            .clickable(onClick = onClick)
            .padding(horizontal = Ui.s, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            binding.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            binding.chord.id,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = Ui.xs)
                .weight(0.8f),
        )
    }
}

/** Places the shortcut panel's bottom edge just above the control row. */
private class AboveControlRow(private val anchor: Rect?) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val top = anchor?.top ?: anchorBounds.top.toFloat()
        // The panel is the width of the screen minus its margins, so centre it in the window rather
        // than aligning it with the control row's left edge. Otherwise the left margin is zero and
        // only the right side has breathing room.
        val x = ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0)
        val y = (top - popupContentSize.height - 8).roundToInt().coerceAtLeast(8)
        return IntOffset(x, y)
    }
}

@Composable
private fun ControlCell(
    key: ControlKey,
    active: Boolean,
    modifier: Modifier,
    onInsert: (String) -> Unit,
    onMove: (CaretMove) -> Unit,
    onModifier: (String) -> Unit,
    onEscape: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (active) scheme.primaryContainer else scheme.surfaceContainerHighest,
        tween(140),
        label = "keyBackground",
    )
    val borderColor by animateColorAsState(
        if (active) scheme.primary else Color.Transparent,
        tween(140),
        label = "keyBorder",
    )
    Surface(
        onClick = {
            when {
                key.escape -> onEscape()
                key.modifier != null -> onModifier(key.modifier)
                key.move != null -> onMove(key.move)
                key.insert != null -> onInsert(key.insert)
            }
        },
        color = background,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(Ui.xs),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.height(30.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (key.icon != null) {
                Icon(key.icon, contentDescription = key.label.ifEmpty { null }, modifier = Modifier.size(14.dp))
            } else {
                Text(
                    key.label,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SymbolCell(symbol: String, onInsert: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = { onInsert(symbol) },
        color = scheme.surfaceContainerHighest,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(Ui.xs),
        modifier = Modifier.size(width = 34.dp, height = 30.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                symbol,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

/** Markdown and code punctuation, single cells only — a writer composes `**` from two taps. */
private val MarkdownSymbols: List<String> = listOf(
    "#", "*", "_", "`", "~", "[", "]", "(", ")", "{", "}", "<", ">", "-", "+", "=", "|",
    "\\", "/", ":", ";", ",", ".", "!", "?", "@", "&", "'", "\"", "$", "%", "^",
)
