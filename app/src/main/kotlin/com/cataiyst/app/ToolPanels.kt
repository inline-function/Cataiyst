package com.cataiyst.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Output
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cataiyst.plugin.BuiltIns
import com.cataiyst.plugin.PanelEntry
import com.cataiyst.plugin.ViewSpec
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- shared tool chrome

/** One surface for every tool block: the drawer is a stack of these, not a settings list. */
@Composable
internal fun ToolCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(Ui.l),
            verticalArrangement = Arrangement.spacedBy(Ui.m),
            content = content,
        )
    }
}

/** A small rounded square that names a state without becoming a second accent colour. */
@Composable
internal fun StatusPill(text: String, color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------- the drawer itself

@Composable
internal fun ToolDrawer(
    page: String,
    entries: List<PanelEntry>,
    workspace: Workspace,
    manifests: Map<String, com.cataiyst.plugin.PluginManifest>,
    terminal: TerminalHost,
    repo: RepoHost,
    tasks: TaskHost,
    lsp: LspHost?,
    onSetPage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.92f)
            .widthIn(max = 420.dp),
        color = scheme.surfaceContainer,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
        shadowElevation = 12.dp,
    ) {
        // Terminal input and the commit message both live at the bottom: the drawer lifts with the
        // keyboard instead of letting it cover the thing being typed into.
        Column(Modifier.fillMaxSize().imePadding()) {
            DrawerHandle(onDismiss)
            // The tool strip is the top bar: it is the one element that grows with plugins, so it
            // owns the edge. The page title sits underneath it as context, not as navigation.
            Row(
                Modifier.fillMaxWidth().padding(end = Ui.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PageTabs(entries, page, onSetPage, Modifier.weight(1f))
                DrawerClose(onDismiss)
            }
            DrawerHeader(
                title = entries.firstOrNull { it.id == page }?.title ?: "工具",
                subtitle = drawerSubtitle(page, workspace, repo),
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                val known = entries.firstOrNull { it.id == page }
                if (known == null) {
                    // A saved panel id may name a page this build no longer registers (Output used
                    // to be one). Land on the first tab instead of showing a dead end.
                    LaunchedEffect(entries) {
                        entries.firstOrNull()?.let { onSetPage(it.id) }
                    }
                }
                AnimatedContent(
                    targetState = known?.id ?: entries.firstOrNull()?.id.orEmpty(),
                    transitionSpec = {
                        val from = entries.indexOfFirst { it.id == initialState }
                        val to = entries.indexOfFirst { it.id == targetState }
                        if (to >= from) {
                            (slideInHorizontally { it / 5 } + fadeIn()) togetherWith
                                (slideOutHorizontally { -it / 5 } + fadeOut())
                        } else {
                            (slideInHorizontally { -it / 5 } + fadeIn()) togetherWith
                                (slideOutHorizontally { it / 5 } + fadeOut())
                        }
                    },
                    label = "toolPage",
                ) { shown ->
                    val entry = entries.firstOrNull { it.id == shown }
                    val view = entry?.view ?: ViewSpec.Unknown(shown)
                    when (view) {
                        is ViewSpec.Native -> when (view.id) {
                            BuiltIns.TERMINAL -> RuntimeGate {
                                TerminalPage(terminal, workspace)
                            }
                            BuiltIns.REPO -> RuntimeGate {
                                RepoPage(repo)
                            }
                            BuiltIns.TASKS -> RuntimeGate {
                                TasksPage(tasks, lsp)
                            }
                            BuiltIns.OUTPUT -> OutputPage(workspace)
                            BuiltIns.DIAGNOSTICS -> PlaceholderPage("诊断", "语言服务的错误与警告会出现在这里。")
                            BuiltIns.BUILD -> PlaceholderPage("编译", "构建任务与结果会出现在这里。")
                            BuiltIns.RUN -> PlaceholderPage("运行", "程序输出会出现在这里。")
                            BuiltIns.ASSISTANT -> PlaceholderPage("助手", "助手会话会出现在这里。")
                            BuiltIns.OUTLINE -> PlaceholderPage("大纲", "当前文件的结构会出现在这里。")
                            else -> UnavailablePage(entry?.title ?: view.id, "这个内置页还没有接上。")
                        }
                        else -> PluginPanelPage(entry, workspace, manifests)
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerHandle(onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var dragged by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth().padding(top = Ui.s, bottom = Ui.xs), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(scheme.onSurfaceVariant.copy(alpha = 0.5f))
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragged > 64.dp.toPx()) onDismiss()
                            dragged = 0f
                        },
                        onDragCancel = { dragged = 0f },
                    ) { _, amount -> dragged = (dragged + amount).coerceAtLeast(0f) }
                },
        )
    }
}

@Composable
private fun DrawerHeader(title: String, subtitle: String) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = Ui.s, bottom = Ui.m),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onSurface,
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DrawerClose(onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onDismiss,
        modifier = Modifier.size(40.dp),
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Close, contentDescription = "关闭工具页", modifier = Modifier.size(18.dp))
        }
    }
}

private fun drawerSubtitle(page: String, workspace: Workspace, repo: RepoHost): String = when {
    page == BuiltIns.TERMINAL -> "~/" + workspace.root.name
    page == BuiltIns.TASKS -> "运行与检查"
    page == BuiltIns.REPO -> {
        val snapshot = repo.snapshot
        when {
            snapshot == null -> "读取仓库…"
            !snapshot.isRepo -> "不是 git 仓库"
            snapshot.branch.isBlank() -> "尚无提交"
            else -> "⎇ " + snapshot.branch
        }
    }
    else -> "插件面板"
}

@Composable
private fun PageTabs(
    entries: List<PanelEntry>,
    page: String,
    onSetPage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val strip = rememberLazyListState()
    // Plugins contribute panels too, so the strip scrolls instead of squeezing every tab into an
    // equal slice. A selected tab is scrolled into view the same way the old drawer did it.
    LaunchedEffect(page) {
        val index = entries.indexOfFirst { it.id == page }
        if (index >= 0) strip.animateScrollToItem(index)
    }
    LazyRow(
        state = strip,
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Ui.l, end = Ui.s),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(entries, key = { it.id }) { candidate ->
            val active = candidate.id == page
            val background by animateColorAsState(
                if (active) scheme.primaryContainer else scheme.surfaceContainerHigh,
                motionFast(),
                label = "panelChip",
            )
            val content by animateColorAsState(
                if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                motionFast(),
                label = "panelChipContent",
            )
            // A plain clickable box, not Surface(onClick): M3's clickable surface enforces a
            // 48dp minimum size. The card is a fixed 40dp plate around the 24dp glyph, so the
            // glyph keeps comfortable breathing room instead of hugging the card edge.
            val chipShape = RoundedCornerShape(12.dp)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(chipShape)
                    .background(background)
                    .clickable { onSetPage(candidate.id) }
                    .padding(horizontal = Ui.s, vertical = Ui.s),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    panelIcon(candidate.id),
                    contentDescription = candidate.title,
                    tint = content,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** The glyph for a panel. Built-ins get a meaning of their own; a plugin gets the extension mark. */
private fun panelIcon(id: String): ImageVector {
    val key = id.substringAfterLast('/')
    return when (key) {
        BuiltIns.TERMINAL -> Icons.Outlined.Terminal
        BuiltIns.REPO -> Icons.Outlined.Commit
        BuiltIns.TASKS -> Icons.Outlined.PlayArrow
        BuiltIns.OUTPUT -> Icons.Outlined.Output
        BuiltIns.DIAGNOSTICS -> Icons.Outlined.MonitorHeart
        BuiltIns.BUILD -> Icons.Outlined.Build
        BuiltIns.RUN -> Icons.Outlined.PlayArrow
        BuiltIns.ASSISTANT -> Icons.Outlined.SmartToy
        BuiltIns.OUTLINE -> Icons.Outlined.List
        else -> Icons.Outlined.Extension
    }
}

// ---------------------------------------------------------------- runtime gate

/**
 * The terminal and git pages both need the bundled prefix. Rather than each page owning a spinner
 * and a copy of the failure text, one gate extracts, reports progress and hands over the body.
 */
@Composable
internal fun RuntimeGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val state = RuntimeEnv.state
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) { RuntimeEnv.ensure(context) }
    if (LinuxRootfs.isReady(context)) {
        content()
        return
    }
    Box(Modifier.fillMaxSize().padding(Ui.l), contentAlignment = Alignment.Center) {
        ToolCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.m)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        LoadingIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        when (state) {
                            is RuntimeEnv.State.Failed -> "运行环境没准备好"
                            else -> "正在准备运行环境"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        when (val shown = state) {
                            is RuntimeEnv.State.Working -> "首次启动，正在解开内置 Termux · 已解出 ${shown.count} 项"
                            is RuntimeEnv.State.Failed -> shown.message
                            else -> "内置 Termux 正在展开，只需这一次"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state is RuntimeEnv.State.Failed) {
                Row(horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
                    TextButton(onClick = { attempt++ }) { Text("重试") }
                }
            } else {
                Text(
                    "解包完成后会自动进入，不会重复解压。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- placeholders

/** A panel that exists so the strip is complete; its content lands later. */
@Composable
private fun PlaceholderPage(title: String, hint: String) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().padding(Ui.l), contentAlignment = Alignment.Center) {
        ToolCard {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Text("占位页", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
    }
}

// ---------------------------------------------------------------- fallback

@Composable
private fun UnavailablePage(title: String, reason: String) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().padding(Ui.l), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(Ui.s)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(reason, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}
