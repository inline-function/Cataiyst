package com.cataiyst.web

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.design.Ui
import com.cataiyst.design.FolderGlyph
import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.search.FindMatches
import com.cataiyst.editor.search.FindQuery
import com.cataiyst.editor.search.FindReplace
import com.cataiyst.editor.state.EditorController

/**
 * The find/replace strip, wired to the same [EditorController] the surface edits.
 *
 * It reuses the kernel's own match list ([FindMatches]) and substitution
 * ([FindReplace.replaceAll] / [replaceOne]) instead of searching the text again: the
 * highlight the surface draws and the hit this bar jumps to have to be the same hit,
 * or "next" lands somewhere the reader cannot see marked.
 */
@Composable
internal fun FindBar(
    controller: EditorController,
    onClose: () -> Unit,
    onJump: (DocumentRange) -> Unit,
    onMatches: (List<DocumentRange>, Int) -> Unit = { _, _ -> },
) {
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var regex by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("") }

    val findQuery = FindQuery(query, caseSensitive = caseSensitive, regex = regex)
    val matches = remember(controller.document.revision, findQuery) {
        FindMatches.of(controller.document.text(), findQuery)
    }
    // The highlight the surface draws and the hit this bar jumps to have to be the same hit,
    // so the match list is published as soon as it is computed.
    LaunchedEffect(matches, cursor) { onMatches(matches, cursor) }
    val scheme = MaterialTheme.colorScheme

    fun jumpTo(index: Int) {
        if (matches.isEmpty()) return
        val normalized = ((index % matches.size) + matches.size) % matches.size
        cursor = normalized
        onJump(matches[normalized])
    }

    Column(
        Modifier.fillMaxWidth().padding(Ui.s).clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainerHigh).padding(Ui.s),
        verticalArrangement = Arrangement.spacedBy(Ui.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
            Field(query, "查找", Modifier.weight(1f)) { query = it; cursor = 0 }
            Text(scriptAwareAnnotatedString(if (query.isEmpty()) "" else if (matches.isEmpty()) "无结果" else "${cursor + 1}/${matches.size}"),
                color = scheme.onSurfaceVariant,
                fontSize = 12.sp,
            )
            IconNav(WebIcon.ArrowUp, "上一个", enabled = matches.isNotEmpty()) { jumpTo(cursor - 1) }
            IconNav(WebIcon.ArrowDown, "下一个", enabled = matches.isNotEmpty()) { jumpTo(cursor + 1) }
            IconNav(WebIcon.Close, "关闭查找") { onClose() }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
            Field(replacement, "替换为", Modifier.weight(1f)) { replacement = it }
            IconNav(WebIcon.Check, "替换这一处", enabled = matches.isNotEmpty()) {
                val current = matches.getOrNull(cursor) ?: return@IconNav
                val ok = FindReplace.replaceOne(controller, current, replacement)
                status = if (ok) "已替换 1 处" else "该处已不匹配"
            }
            IconNav(WebIcon.DoneAll, "全部替换", enabled = matches.isNotEmpty()) {
                val count = FindReplace.replaceAll(controller, findQuery, replacement)
                status = if (count == 0) "没有可替换的匹配" else "已替换 $count 处"
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
            Toggle("Aa", caseSensitive) { caseSensitive = !caseSensitive }
            Toggle(".*", regex) { regex = !regex }
            if (status.isNotEmpty()) {
                Text(scriptAwareAnnotatedString(status), fontSize = 12.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = Ui.s))
            }
        }
    }
}

@Composable
private fun IconNav(icon: WebIcon, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        WebIconGlyph(
            icon,
            glyphSize = 17.dp,
            tint = if (enabled) scheme.onSurfaceVariant else scheme.onSurfaceVariant.copy(alpha = 0.35f),
        )
    }
}

@Composable
private fun Field(value: String, placeholder: String, modifier: Modifier, onChange: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.height(32.dp).clip(RoundedCornerShape(8.dp)).background(scheme.surface)
            .padding(horizontal = Ui.s),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(scriptAwareAnnotatedString(placeholder), color = scheme.onSurfaceVariant, fontSize = 13.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = scheme.onSurface, fontSize = 13.sp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Toggle(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // A flag does not just recolour: it lifts a little (1.04) as the finger lands and the border
    // follows the container in, so the state change reads as one motion.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val container by animateColorAsState(
        if (selected) scheme.primaryContainer else scheme.surface,
        tween(140), label = "toggleContainer",
    )
    val content by animateColorAsState(
        if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        tween(140), label = "toggleContent",
    )
    val border by animateColorAsState(
        if (selected) scheme.primary else scheme.outlineVariant,
        tween(140), label = "toggleBorder",
    )
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 1.04f else 1f, motionSpatial(), label = "toggleScale",
    )
    Box(
        Modifier.size(28.dp).clip(RoundedCornerShape(4.dp))
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(container)
            .border(1.dp, border, RoundedCornerShape(4.dp))
            .clickable(interaction, indication = null) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(scriptAwareAnnotatedString(label),
            fontSize = 12.sp,
            color = content,
        )
    }
}
