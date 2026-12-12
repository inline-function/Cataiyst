package com.cataiyst.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Find and replace, as one plate that rides above the keyboard.
 *
 * It sits at the bottom of the viewport, not under the toolbar: the keyboard is the thing the
 * reader is about to type on, so the bar belongs at the same edge the keyboard rises from. The
 * caller supplies the bottom inset (imePadding) and the plate simply stays where the keyboard
 * leaves it.
 *
 * The second row belongs to the same plate: two separate plates would let the text underneath
 * show through the gap between them while the reader is mid-replace.
 */
@Composable
internal fun FindBar(
    query: String,
    onQuery: (String) -> Unit,
    replacement: String,
    onReplacement: (String) -> Unit,
    matchCount: Int,
    currentIndex: Int,
    caseSensitive: Boolean,
    onCaseSensitive: (Boolean) -> Unit,
    regex: Boolean,
    onRegex: (Boolean) -> Unit,
    regexInvalid: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onReplaceOne: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    LaunchedEffect(Unit) {
        // The editor leaves the composition on the same frame the bar arrives (the surface stops
        // accepting input), so this field is the only candidate for the keyboard.
        kotlinx.coroutines.delay(80)
        focusManager.clearFocus(force = true)
        focus.requestFocus()
        keyboard?.show()
    }

    Surface(
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(Ui.l),
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            // Swallow taps that miss both fields so they never reach the text underneath. It must
            // not request focus: doing that on every tap is what used to pull focus back to the
            // query field when the reader tapped the replacement field.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.padding(start = Ui.m, end = Ui.s, top = Ui.s, bottom = Ui.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(Ui.s))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            "在当前文件里查找",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 28.dp)
                            .focusRequester(focus),
                    )
                }
                Spacer(Modifier.width(Ui.s))
                MatchCount(
                    text = when {
                        regexInvalid -> "正则无效"
                        matchCount == 0 -> "0/0"
                        else -> "${currentIndex + 1}/$matchCount"
                    },
                    bad = regexInvalid || matchCount == 0,
                )
                NavIcon(Icons.Default.KeyboardArrowUp, "上一个", enabled = matchCount > 0, onClick = onPrev)
                NavIcon(Icons.Default.KeyboardArrowDown, "下一个", enabled = matchCount > 0, onClick = onNext)
                NavIcon(Icons.Default.Close, "关闭查找", onClick = onClose)
            }

            Row(
                Modifier.padding(top = Ui.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ui.xs),
            ) {
                Icon(
                    Icons.Outlined.FindReplace,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(Ui.xs))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (replacement.isEmpty()) {
                        Text(
                            "替换为",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = replacement,
                        onValueChange = onReplacement,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 28.dp),
                    )
                }
                Spacer(Modifier.width(Ui.s))
                // Two flags, not a menu: case and regex are the only two questions the match
                // list can answer differently, and a hidden menu would hide why a hit is missing.
                FlagSegment("Aa", on = caseSensitive) { onCaseSensitive(!caseSensitive) }
                FlagSegment(".*", on = regex) { onRegex(!regex) }
                NavIcon(Icons.Default.Check, "替换这一处", enabled = matchCount > 0, onClick = onReplaceOne)
                NavIcon(Icons.Default.DoneAll, "全部替换", enabled = matchCount > 0, onClick = onReplaceAll)
            }
        }
    }
}

/** The hit counter: a chip that goes quiet at zero and red when the pattern does not parse. */
@Composable
private fun MatchCount(text: String, bad: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (bad) scheme.errorContainer else scheme.secondaryContainer,
        motionFast(),
        label = "matchCountBg",
    )
    val content by animateColorAsState(
        if (bad) scheme.onErrorContainer else scheme.onSecondaryContainer,
        motionFast(),
        label = "matchCountFg",
    )
    Surface(
        color = container,
        contentColor = content,
        shape = CircleShape,
        modifier = Modifier.height(24.dp),
    ) {
        Box(Modifier.padding(horizontal = Ui.s), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun NavIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(32.dp).semantics { contentDescription = description },
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) scheme.onSurfaceVariant else scheme.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.size(17.dp),
        )
    }
}

/**
 * A toggle inside the plate. On/off is the container plus a one-frame scale pop, so the state is
 * legible without a second icon set.
 */
@Composable
private fun FlagSegment(label: String, on: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (on) scheme.primaryContainer else Color.Transparent,
        motionFast(),
        label = "flagBg",
    )
    val content by animateColorAsState(
        if (on) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        motionFast(),
        label = "flagFg",
    )
    val border by animateColorAsState(
        if (on) Color.Transparent else scheme.outlineVariant,
        motionFast(),
        label = "flagBorder",
    )
    val scale by animateFloatAsState(if (on) 1.04f else 1f, motionSpatial(), label = "flagScale")
    // A plain box, not a Material Surface: the interactive Surface grows to its 48dp touch target
    // and turns a one-word flag into a circle the size of a key.
    Box(
        Modifier
            .height(28.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(container)
            .border(1.dp, border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = Ui.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
        )
    }
}
