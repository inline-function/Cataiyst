package com.cataiyst.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.editor.JetBrainsMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PROJECT_COMMAND = ".cataiyst/run"

/**
 * The drawer terminal: a real shell in the bundled Termux prefix, started in the project root.
 *
 * It is line-oriented because this build has no PTY, so the page is honest about being a console
 * rather than pretending to be a screen emulator: one prompt line, one answer, history kept per
 * project, and the transcript owned by [TerminalHost] so closing the drawer does not kill it.
 */
@Composable
internal fun TerminalPage(host: TerminalHost, workspace: Workspace) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val clipboard = rememberClipboardPort()
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val lines = remember(host.transcript) {
        if (host.transcript.isBlank()) emptyList() else host.transcript.lines()
    }

    LaunchedEffect(host) { host.start() }

    val atBottom by remember {
        derivedStateOf {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            info.totalItemsCount == 0 || (last != null && last.index >= info.totalItemsCount - 1)
        }
    }
    LaunchedEffect(host.transcript) {
        if (atBottom && lines.isNotEmpty()) list.animateScrollToItem(lines.lastIndex)
    }

    fun submit() {
        val text = input
        if (text.isBlank()) return
        host.send(text)
        input = ""
    }

    val mono = remember { TextStyle(fontFamily = JetBrainsMono, fontSize = 12.sp, lineHeight = 18.sp) }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = Ui.l, vertical = Ui.s),
        verticalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        SessionStrip(
            started = host.started,
            root = workspace.root.name,
            onRestart = { host.restart() },
            onClear = { host.clear() },
        )

        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            color = scheme.surfaceContainerLowest,
            shape = RoundedCornerShape(24.dp),
        ) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = Ui.l, end = Ui.s, top = Ui.s, bottom = Ui.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (host.started) scheme.primary else scheme.tertiary),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "bash · 工作区",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        RoundIcon(
                            icon = Icons.Outlined.ContentCopy,
                            description = "复制全部输出",
                            enabled = host.transcript.isNotBlank(),
                        ) { clipboard.write(host.transcript) }
                    }
                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                    if (lines.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Ui.s),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = scheme.surfaceContainerHigh,
                                    contentColor = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.Terminal,
                                            contentDescription = null,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Text(
                                    "已连接到项目根目录",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface,
                                )
                                Text(
                                    "pwd · ls · git status",
                                    style = mono,
                                    color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = list,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                start = Ui.l,
                                end = Ui.l,
                                top = Ui.m,
                                bottom = Ui.xl,
                            ),
                        ) {
                            itemsIndexed(lines) { _, line ->
                                TerminalLine(line, mono)
                            }
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !atBottom && lines.size > 2,
                    enter = fadeIn() + scaleIn(initialScale = 0.85f),
                    exit = fadeOut() + scaleOut(targetScale = 0.85f),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = Ui.m),
                ) {
                    Surface(
                        onClick = { scope.launch { list.animateScrollToItem(lines.lastIndex) } },
                        shape = CircleShape,
                        color = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                        shadowElevation = 4.dp,
                    ) {
                        Row(
                            Modifier.padding(horizontal = Ui.m, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("最新", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        if (host.history.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Ui.xs)) {
                items(host.history.take(6), key = { it }) { command ->
                    CommandChip(command) { input = command }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(Ui.xs), verticalAlignment = Alignment.CenterVertically) {
            CommandChip("项目命令") {
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { workspace.readText(PROJECT_COMMAND) }
                    val first = saved.orEmpty().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                    if (first.isNotBlank()) input = first
                }
            }
            Text(
                "行模式 · 无 TTY",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerHigh,
        ) {
            Row(
                Modifier.padding(start = Ui.l, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$",
                    style = mono.copy(color = scheme.primary, fontWeight = FontWeight.Bold),
                )
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f).padding(horizontal = Ui.s),
                    textStyle = mono.copy(color = scheme.onSurface),
                    singleLine = true,
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                )
                FilledIconButton(
                    onClick = { submit() },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(Icons.Default.Send, contentDescription = "发送", modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun SessionStrip(started: Boolean, root: String, onRestart: () -> Unit, onClear: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val pulse = rememberInfiniteTransition(label = "shellPulse")
    val alpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "shellPulseAlpha",
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.padding(start = Ui.m, end = Ui.xs, top = Ui.xs, bottom = Ui.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui.s),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        (if (started) scheme.primary else scheme.tertiary)
                            .copy(alpha = if (started) alpha else 1f),
                    ),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    if (started) "已连接" else "未启动",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurface,
                )
                Text(
                    "~/$root",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMono,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RoundIcon(Icons.Outlined.Refresh, "重开终端", enabled = true, onClick = onRestart)
            RoundIcon(Icons.Outlined.DeleteSweep, "清空屏幕", enabled = true, onClick = onClear)
        }
    }
}

@Composable
private fun RoundIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(32.dp),
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        contentColor = if (enabled) scheme.onSurfaceVariant else scheme.onSurfaceVariant.copy(alpha = 0.4f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun CommandChip(label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurfaceVariant,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = JetBrainsMono,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Ui.m, vertical = 6.dp),
        )
    }
}

@Composable
private fun TerminalLine(line: String, style: TextStyle) {
    val scheme = MaterialTheme.colorScheme
    val annotated: AnnotatedString = when {
        line.startsWith("$ ") -> buildAnnotatedString {
            withStyle(SpanStyle(color = scheme.primary, fontWeight = FontWeight.Bold)) { append("$ ") }
            withStyle(SpanStyle(color = scheme.onSurface)) { append(line.substring(2)) }
        }
        else -> AnnotatedString(line)
    }
    Text(
        text = annotated,
        style = style,
        color = if (line.startsWith("$ ")) scheme.onSurface else scheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
    )
}
