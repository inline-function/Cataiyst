package com.cataiyst.web

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.design.AccentBar
import com.cataiyst.design.CataiystColorScheme
import com.cataiyst.design.FolderGlyph
import com.cataiyst.design.ReadGlyph
import com.cataiyst.design.RunningColor
import com.cataiyst.design.SuccessColor
import com.cataiyst.design.ThinkingDots
import com.cataiyst.design.ToneBar
import com.cataiyst.design.Ui
import com.cataiyst.design.WarningColor
import com.cataiyst.design.diffAddedColor
import com.cataiyst.editor.action.EditorAction
import com.cataiyst.editor.action.EditorActionHost
import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.state.EditorController
import kotlinx.coroutines.launch

/**
 * The browser shell. The checklist's rules are the layout: a 40px circular top bar with
 * icon-only buttons, a right drawer whose tabs keep the Android order, and one loud accent
 * per pane (AccentBar / ToneBar) instead of coloured blocks.
 *
 * Dark is the default scheme, per the checklist; the toggle is the only theme control.
 */
@Composable
fun App() {
    var dark by remember { mutableStateOf(true) }
    MaterialTheme(colorScheme = CataiystColorScheme(dark), typography = interfaceTypography()) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Navigation(dark = dark, onToggleTheme = { dark = !dark })
        }
    }
}

private sealed interface Screen {
    data object Home : Screen
    data class Project(val id: String) : Screen
    data object Settings : Screen
    data object Plugins : Screen
}

@Composable
private fun Navigation(dark: Boolean, onToggleTheme: () -> Unit) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    // One client for the whole shell. No base URL/token configured => sample project, so the
    // page is openable on a machine with no phone attached.
    val client = remember { createLocalApi(baseUrl = "http://127.0.0.1:8737", token = "") }
    var projects by remember { mutableStateOf(sampleProjects) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        client.projects()?.takeIf { it.isNotEmpty() }?.let { projects = it }
    }
    when (val current = screen) {
        Screen.Home -> HomePage(
            projects = projects,
            onOpen = { screen = Screen.Project(it.id) },
            onOpenSettings = { screen = Screen.Settings },
            onOpenPlugins = { screen = Screen.Plugins },
        )
        is Screen.Project -> ProjectShell(
            client = client,
            projectId = current.id,
            projects = projects,
            dark = dark,
            onToggleTheme = onToggleTheme,
            onBack = { screen = Screen.Home },
        )
        Screen.Settings -> StubPage("设置", onBack = { screen = Screen.Home })
        Screen.Plugins -> StubPage("插件", onBack = { screen = Screen.Home })
    }
}

private val panelTitles = listOf("诊断", "编译", "运行", "助手", "终端", "仓库", "大纲")

@Composable
private fun ProjectShell(client: LocalApi, projectId: String, projects: List<ProjectEntry>, dark: Boolean, onToggleTheme: () -> Unit, onBack: () -> Unit) {
    var filePanelOpen by remember { mutableStateOf(true) }
    var rightPanelOpen by remember { mutableStateOf(true) }
    var selectedPanel by remember { mutableStateOf(0) }
    var openPath by remember { mutableStateOf("Main.kt") }
    var readMode by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var findVisible by remember { mutableStateOf(false) }
    var lastCommand by remember { mutableStateOf<String?>(null) }
    var jump by remember { mutableStateOf<DocumentRange?>(null) }

    // One controller per path for the whole shell: the editor surface and the find strip read
    // and write the same buffer, so a replacement in the strip is what the surface draws.
    val controllers = remember { mutableStateMapOf<String, EditorController>() }

    // Files come from /v1/files when the service answers, else the sample project. Content is
    // fetched lazily per open via /v1/file; the sample keeps its bundled text.
    var files by remember(projectId) { mutableStateOf(sampleFiles) }
    var git by remember(projectId) { mutableStateOf<GitSnapshot?>(null) }
    var fromServer by remember(projectId) { mutableStateOf(false) }
    var terminalLines by remember(projectId) { mutableStateOf(listOf("本地服务终端（/v1/exec）")) }
    var execRunning by remember(projectId) { mutableStateOf(false) }
    var uiTabs by remember(projectId) { mutableStateOf<List<UiTab>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(projectId) {
        uiTabs = client.uiState(projectId)?.tabs.orEmpty()
        val remote = client.files(projectId)
        if (remote != null) {
            files = remote
            fromServer = true
            git = client.gitStatus(projectId)
            if (openPath !in remote.map { node: FileNode -> node.path }) {
                openPath = remote.firstOrNull { node: FileNode -> !node.isDir }?.path ?: ""
            }
        }
    }
    val entry = files.firstOrNull { it.path == openPath && !it.isDir }
    val controller = entry?.let { controllers.getOrPut(it.path) { EditorController(it.content) } }
    androidx.compose.runtime.LaunchedEffect(entry?.path) {
        val current = entry ?: return@LaunchedEffect
        if (fromServer && current.content.isEmpty()) {
            val text = client.text(projectId, current.path)
            if (text != null) {
                files = files.map { if (it.path == current.path) it.copy(content = text) else it }
                controllers[current.path] = EditorController(text)
            }
        }
    }
    // Auto-save, mirroring the Android shell: stop typing 900ms, then write the buffer back.
    // A failed write only surfaces in the notice row; the dirty mark (controller.isDirty) stays.
    androidx.compose.runtime.LaunchedEffect(entry?.path, controllers[openPath]?.document?.revision) {
        val current = entry ?: return@LaunchedEffect
        val ctrl = controllers[current.path] ?: return@LaunchedEffect
        if (!fromServer || !ctrl.document.isDirty) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        val ok = client.writeText(projectId, current.path, ctrl.document.text())
        if (ok) ctrl.document.markSaved() else lastCommand = "保存失败：${current.path}"
    }
    val isMarkdown = openPath.endsWith(".md", ignoreCase = true)
    val shownReadMode = isMarkdown && readMode
    val project = projects.firstOrNull { it.id == projectId }

    Column(Modifier.fillMaxSize()) {
        // Top bar: 40px circular buttons, 2px gaps, no labels (checklist §7).
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = Ui.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { filePanelOpen = !filePanelOpen }, modifier = Modifier.size(40.dp)) {
                WebIconGlyph(WebIcon.Menu, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(scriptAwareAnnotatedString(project?.name ?: projectId),
                modifier = Modifier.weight(1f).padding(horizontal = Ui.s),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            TopBarGlyph(onClick = { lastCommand = "撤销" }) { WebIconGlyph(WebIcon.Undo) }
            TopBarGlyph(onClick = { lastCommand = "重做" }) { WebIconGlyph(WebIcon.Redo) }
            TopBarGlyph(onClick = { locked = !locked; if (isMarkdown) readMode = locked }) {
                if (locked) ReadGlyph() else WebIconGlyph(WebIcon.Edit)
            }
            TopBarGlyph(onClick = { lastCommand = "运行"; selectedPanel = 2; rightPanelOpen = true }) {
                WebIconGlyph(WebIcon.Play, tint = MaterialTheme.colorScheme.primary)
            }
            TopBarGlyph(onClick = { rightPanelOpen = !rightPanelOpen }) { WebIconGlyph(WebIcon.Panel) }
        }

        Row(Modifier.fillMaxSize()) {
            if (filePanelOpen) {
                FileTreePanel(
                    files = files,
                    openPath = openPath,
                    onBack = onBack,
                    dirtyPaths = controllers.filterValues { it.document.isDirty }.keys,
                    onJumpToLine = { line ->
                        val ctrl = controllers[openPath]
                        if (ctrl != null) {
                            val doc = ctrl.document
                            ctrl.setCaret(doc.startOf((line - 1).coerceIn(0, doc.lineCount - 1)))
                        }
                    },
                    onOpen = {
                        openPath = it
                        readMode = it.endsWith(".md", ignoreCase = true)
                        locked = readMode
                    },
                )
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Column(Modifier.fillMaxSize()) {
                    TabStrip(
                        tabs = files.filter { !it.isDir && it.path == openPath }.map { it.path } +
                            controllers.keys.filter { it != openPath }.toList(),
                        active = openPath,
                        dirty = { path -> controllers[path]?.document?.isDirty == true },
                        onSelect = { path ->
                            openPath = path
                            readMode = path.endsWith(".md", ignoreCase = true)
                            locked = readMode
                        },
                        onClose = { path ->
                            controllers.remove(path)
                            if (path == openPath) openPath = controllers.keys.firstOrNull() ?: ""
                        },
                    )
                    if (entry == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(scriptAwareAnnotatedString("从左侧选择文件"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            if (shownReadMode) {
                                MarkdownReader(entry.content)
                            } else {
                                EditorPane(
                                    controller = controller!!,
                                    path = entry.path,
                                    locked = locked,
                                    jump = jump,
                                    isMarkdown = false,
                                    reading = false,
                                    onReadingChange = {},
                                    hostRef = { lastCommand = it },
                                    onFind = { findVisible = true },
                                )
                            }
                            // The mode capsule belongs to the file page, not to the editor pane:
                            // it stays in the corner while the reader is showing, as on Android.
                            if (isMarkdown && shownReadMode) {
                                ModeCapsule(
                                    read = true,
                                    onRead = {},
                                    onEdit = { readMode = false; locked = false },
                                    modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = Ui.l, vertical = Ui.s),
                                )
                            }
                        }
                    }
                    if (findVisible && !shownReadMode && controller != null) {
                        FindBar(
                            controller = controller,
                            onClose = { findVisible = false },
                            onJump = { jump = it },
                        )
                    }
                }
            }
            if (rightPanelOpen) {
                RightDrawer(
                    selected = selectedPanel,
                    onSelect = { selectedPanel = it },
                    onClose = { rightPanelOpen = false },
                    lastCommand = lastCommand,
                    git = git,
                    uiTabs = uiTabs,
                    terminalLines = terminalLines,
                    execRunning = execRunning,
                    currentText = controller?.document?.text().orEmpty(),
                    onRunExec = { command: String ->
                        execRunning = true
                        terminalLines = terminalLines + "$ $command"
                        kotlinx.coroutines.MainScope().launch {
                            val result = client.exec(projectId, command)
                            execRunning = false
                            terminalLines = if (result == null) {
                                terminalLines + "（服务无响应或未允许 exec）"
                            } else {
                                terminalLines + result.output.lines().filter { it.isNotEmpty() } +
                                    "（退出码 ${result.exit ?: "?"}，${result.ms}ms）"
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TopBarGlyph(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun ModeCapsule(read: Boolean, onRead: () -> Unit, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = androidx.compose.foundation.shape.CircleShape,
        tonalElevation = 0.dp,
        modifier = modifier.height(Ui.chip),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ModeSegment("阅读", selected = read, onClick = onRead) { ReadGlyph() }
            ModeSegment("编辑", selected = !read, onClick = onEdit) {
                WebIconGlyph(WebIcon.Lock, glyphSize = Ui.glyph)
            }
        }
    }
}

@Composable
private fun ModeSegment(label: String, selected: Boolean, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val background by androidx.compose.animation.animateColorAsState(
        if (selected) scheme.secondaryContainer else Color.Transparent,
        androidx.compose.animation.core.tween(160),
        label = "modeBackground",
    )
    val content by androidx.compose.animation.animateColorAsState(
        if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        androidx.compose.animation.core.tween(160),
        label = "modeContent",
    )
    Surface(
        color = background,
        contentColor = content,
        shape = androidx.compose.foundation.shape.CircleShape,
        onClick = onClick,
        modifier = Modifier.fillMaxHeight(),
    ) {
        Row(
            Modifier.padding(horizontal = Ui.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui.xs),
        ) {
            glyph()
            Text(scriptAwareAnnotatedString(label), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun EditorPane(
    controller: EditorController,
    path: String,
    locked: Boolean,
    jump: DocumentRange?,
    isMarkdown: Boolean,
    reading: Boolean,
    onReadingChange: (Boolean) -> Unit,
    hostRef: (String) -> Unit,
    onFind: () -> Unit,
) {
    val host = remember(controller) { EditorActionHost(controller, LocalClipboard) }
    var revision by remember(controller) { mutableStateOf(0) }
    androidx.compose.runtime.DisposableEffect(controller) {
        val listener: (com.cataiyst.editor.state.EditorEvent) -> Unit = { revision++ }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }

    // A find hit is a caret move, not a separate selection model: the surface follows the caret.
    androidx.compose.runtime.LaunchedEffect(jump) {
        jump?.let { controller.setCaret(it.start); controller.setCaret(it.end, extend = true) }
    }

    val style = com.cataiyst.design.editorStyle(fontFamily = editorFontFamily())
    val scheme = MaterialTheme.colorScheme

    Box(Modifier.fillMaxSize().background(style.background)) {
        Column(Modifier.fillMaxSize()) {
        CodeEditor(controller = controller, readOnly = locked, revision = revision, path = path)
        if (!locked) {
            SymbolBarRow(host = host, controller = controller, onAction = hostRef)
        }
        Row(
            Modifier.fillMaxWidth().padding(Ui.s),
            horizontalArrangement = Arrangement.spacedBy(Ui.s),
        ) {
            TextButton(onClick = { host.perform(EditorAction.Undo); hostRef("撤销") }) { Text(scriptAwareAnnotatedString("撤销")) }
            TextButton(onClick = { host.perform(EditorAction.Redo); hostRef("重做") }) { Text(scriptAwareAnnotatedString("重做")) }
            TextButton(onClick = onFind) { Text(scriptAwareAnnotatedString("查找")) }
            Box(Modifier.weight(1f)) {}
            Text(scriptAwareAnnotatedString("Ln ${controller.caretLine + 1}, Col ${controller.caretColumn + 1}${if (locked) " · 已锁定" else ""}"),
                color = scheme.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
        }
        // The mode switch floats in the file page's corner, as on Android: the top bar's pen/eye
        // only locks input, and this capsule is the thing that swaps reader and editor.
        if (isMarkdown) {
            ModeCapsule(
                read = reading,
                onRead = { onReadingChange(true) },
                onEdit = { onReadingChange(false) },
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(horizontal = Ui.l, vertical = Ui.s),
            )
        }
    }
}

@Composable
private fun SymbolBarRow(host: EditorActionHost, controller: EditorController, onAction: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(Ui.xs),
        horizontalArrangement = Arrangement.spacedBy(Ui.xs),
    ) {
        listOf("#", "*", "_", "`", "~", "[", "]", "(", ")", "{", "}", "<", ">", "-", "+", "=", "|", "\\", "/", ":", ";", ",", ".", "!", "?", "@", "&", "'", "\"", "$", "%", "^").forEach { token ->
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { controller.type(token); onAction("插入 $token") },
                contentAlignment = Alignment.Center,
            ) { Text(scriptAwareAnnotatedString(token), fontSize = 14.sp) }
        }
        Box(
            Modifier.height(32.dp).padding(horizontal = Ui.s).clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surface)
                .clickable { host.perform(EditorAction.Indent); onAction("缩进") },
            contentAlignment = Alignment.Center,
        ) { Text(scriptAwareAnnotatedString("缩进"), fontSize = 12.sp) }
    }
}

@Composable
private fun RightDrawer(
    selected: Int, onSelect: (Int) -> Unit, onClose: () -> Unit, lastCommand: String?,
    git: GitSnapshot? = null, uiTabs: List<UiTab> = emptyList(),
    terminalLines: List<String> = emptyList(), execRunning: Boolean = false,
    currentText: String = "", onRunExec: (String) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.width(320.dp).fillMaxHeight(),
        color = scheme.surfaceContainer,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(0.dp),
        shadowElevation = 12.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            // The grab handle: on the phone it drags the drawer away; here it still closes it.
            Box(Modifier.fillMaxWidth().padding(top = Ui.s, bottom = Ui.xs), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(36.dp, 4.dp).clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.5f))
                        .clickable { onClose() },
                )
            }
            // The tool strip is the top bar: it owns the edge, and the page title sits underneath
            // it as context, not as navigation.
            Row(
                Modifier.fillMaxWidth().padding(end = Ui.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).padding(start = Ui.l, end = Ui.s),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    panelTitles.forEachIndexed { index, title ->
                        val active = index == selected
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (active) scheme.primaryContainer else scheme.surfaceContainerHigh)
                                .clickable { onSelect(index) },
                            contentAlignment = Alignment.Center,
                        ) {
                            WebIconGlyph(
                                panelIcon(index),
                                glyphSize = 24.dp,
                                tint = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Surface(
                    onClick = onClose,
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        WebIconGlyph(WebIcon.Close, glyphSize = 18.dp)
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = Ui.s, bottom = Ui.m),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(scriptAwareAnnotatedString(panelTitles[selected]), style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
                Text(scriptAwareAnnotatedString(drawerSubtitle(selected, git)),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Ui.l)) {
            when (selected) {
                0 -> PanelDiagnostics(uiTabs)
                1 -> PanelBuild(running = execRunning, onRunExec = onRunExec)
                2 -> PanelRun(lastCommand, running = execRunning, onRunExec = onRunExec)
                3 -> PanelAssistant()
                4 -> PanelTerminal(terminalLines, execRunning)
                5 -> PanelRepo(git)
                else -> PanelOutline(currentText)
            }
            }
        }
    }
}

private fun drawerSubtitle(index: Int, git: GitSnapshot?): String = when (index) {
    4 -> "本地服务的 guest"
    5 -> when {
        git == null -> "读取仓库…"
        git.branch.isBlank() -> "尚无提交"
        else -> "⎇ " + git.branch
    }
    else -> "插件面板"
}

/** One surface for every tool block: the drawer is a stack of these, not a settings list. */
@Composable
private fun ToolCard(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(Ui.l),
            verticalArrangement = Arrangement.spacedBy(Ui.m),
            content = { content() },
        )
    }
}

/** A panel that exists so the strip is complete; its content lands later. Same words as Android. */
@Composable
private fun PlaceholderPage(title: String, hint: String) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(Ui.m), contentAlignment = Alignment.Center) {
        ToolCard {
            Text(scriptAwareAnnotatedString(title), style = MaterialTheme.typography.titleMedium)
            Text(scriptAwareAnnotatedString(hint), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Text(scriptAwareAnnotatedString("占位页"), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun PanelRow(title: String, body: String, tone: @Composable () -> Color) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = Ui.xs),
        horizontalArrangement = Arrangement.spacedBy(Ui.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccentBar(tone())
        Column {
            Text(scriptAwareAnnotatedString(title), style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
            if (body.isNotEmpty()) Text(scriptAwareAnnotatedString(body), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PanelDiagnostics(tabs: List<UiTab> = emptyList()) {
    if (tabs.isEmpty()) {
        PlaceholderPage("诊断", "语言服务的错误与警告会出现在这里。")
    } else {
        ToolCard {
            Text(scriptAwareAnnotatedString("打开的标签页"), style = MaterialTheme.typography.titleMedium)
            Text(scriptAwareAnnotatedString("来自 /v1/ui/state，共 ${tabs.size} 个。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            tabs.forEach { tab -> PanelRow(tab.label, "${tab.kind} · ${tab.target}") { RunningColor() } }
        }
    }
}

@Composable
private fun PanelBuild(running: Boolean = false, onRunExec: (String) -> Unit = {}) {
    ToolCard {
        Text(scriptAwareAnnotatedString("编译"), style = MaterialTheme.typography.titleMedium)
        PanelRow("构建", if (running) "执行中…" else "通过 /v1/exec 在项目目录运行构建命令。") { RunningColor() }
        Button(
            onClick = { onRunExec("./gradlew :app:assembleDebug") },
            enabled = !running,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Text(scriptAwareAnnotatedString(if (running) "构建中…" else "运行构建"), color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Row(Modifier.padding(vertical = Ui.s), horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
            ToneBar(SuccessColor()); Text(scriptAwareAnnotatedString("输出会流式回到终端页。"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PanelRun(lastCommand: String?, running: Boolean = false, onRunExec: (String) -> Unit = {}) {
    ToolCard {
        Text(scriptAwareAnnotatedString("运行"), style = MaterialTheme.typography.titleMedium)
        PanelRow("输出", if (running) "执行中…" else (lastCommand ?: "程序输出会出现在这里。")) { RunningColor() }
        Button(
            onClick = { onRunExec("echo hello from web") },
            enabled = !running,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Text(scriptAwareAnnotatedString(if (running) "运行中…" else "在本地服务执行 echo"), color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun PanelAssistant() {
    PlaceholderPage("助手", "助手会话会出现在这里。")
}

@Composable
private fun PanelTerminal(lines: List<String> = emptyList(), running: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    ToolCard {
        Text(scriptAwareAnnotatedString("终端"), style = MaterialTheme.typography.titleMedium)
        Column(Modifier.background(scheme.surfaceContainerLowest).padding(Ui.m)) {
            if (lines.isEmpty()) {
                Text(scriptAwareAnnotatedString("\$ cataiyst --version"), fontSize = 12.sp, color = scheme.onSurface)
                Text(scriptAwareAnnotatedString("0.1-demo (web)"), fontSize = 12.sp, color = scheme.onSurfaceVariant)
            } else {
                lines.forEach { line -> Text(scriptAwareAnnotatedString(line), fontSize = 12.sp, color = scheme.onSurface) }
            }
            if (running) Text(scriptAwareAnnotatedString("执行中…"), fontSize = 12.sp, color = SuccessColor())
        }
    }
}

@Composable
private fun PanelRepo(git: GitSnapshot? = null) {
    if (git == null) {
        PlaceholderPage("仓库", "版本控制的状态会出现在这里。")
        return
    }
    ToolCard {
        Text(scriptAwareAnnotatedString("仓库"), style = MaterialTheme.typography.titleMedium)
        PanelRow(
            git.branch.ifBlank { "尚无提交" },
            if (git.clean) "工作区干净。" else "有未提交变更。",
        ) { diffAddedColor() }
        git.entries.take(30).forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
                ToneBar(if (e.staged) SuccessColor() else WarningColor())
                Text(scriptAwareAnnotatedString("${e.code} ${e.path}"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PanelOutline(text: String = "") {
    val headings = text.lines().filter { it.startsWith("#") }.map { it.trim() }.filter { it.isNotEmpty() }
    val symbols = text.lines().map { it.trim() }
        .filter { it.startsWith("fun ") || it.startsWith("class ") || it.startsWith("object ") || it.startsWith("val ") }
    if (headings.isEmpty() && symbols.isEmpty()) {
        PlaceholderPage("大纲", "当前文件的结构会出现在这里。")
        return
    }
    ToolCard {
        Text(scriptAwareAnnotatedString("大纲"), style = MaterialTheme.typography.titleMedium)
        headings.forEach { Text(scriptAwareAnnotatedString(it), fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        symbols.forEach { Text(scriptAwareAnnotatedString(it.take(60)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** The browser clipboard; wasm's DOM access goes through the same port the Android shell uses. */
private object LocalClipboard : com.cataiyst.editor.action.ClipboardPort {
    private var stored: String? = null
    override fun read(): String? = stored
    override fun write(text: String) { stored = text }
}

/** The glyph for a panel, matching Android's `panelIcon`: one meaning per built-in. */
private fun panelIcon(index: Int): WebIcon = when (index) {
    0 -> WebIcon.Heart      // 诊断
    1 -> WebIcon.Build      // 编译
    2 -> WebIcon.Play       // 运行
    3 -> WebIcon.Robot      // 助手
    4 -> WebIcon.Terminal   // 终端
    5 -> WebIcon.Commit     // 仓库
    else -> WebIcon.List    // 大纲
}

/**
 * The tab strip, as Android draws it: one row per open tab on surfaceContainerLow, the selected
 * tab on surfaceContainerHigh with primary content, a document glyph, the (dirty-marked) label
 * and a close target.
 */
@Composable
private fun TabStrip(
    tabs: List<String>,
    active: String,
    dirty: (String) -> Boolean,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
) {
    if (tabs.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(scheme.surfaceContainerLow)
            .horizontalScroll(rememberScrollState()),
    ) {
        tabs.forEach { path ->
            val selected = path == active
            val content = if (selected) scheme.primary else scheme.onSurfaceVariant
            Row(
                Modifier.background(if (selected) scheme.surfaceContainerHigh else Color.Transparent)
                    .clip(RoundedCornerShape(topEnd = Ui.m, bottomEnd = Ui.m))
                    .clickable { onSelect(path) }
                    .padding(start = Ui.m, end = Ui.s, top = Ui.s, bottom = Ui.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ui.xs),
            ) {
                WebIconGlyph(WebIcon.Document, glyphSize = 14.dp, tint = content)
                Text(scriptAwareAnnotatedString(if (dirty(path)) "*${path.substringAfterLast('/')}" else path.substringAfterLast('/')),
                    style = MaterialTheme.typography.labelLarge,
                    color = content,
                    maxLines = 1,
                )
                Box(
                    Modifier.size(15.dp).clip(CircleShape).clickable { onClose(path) },
                    contentAlignment = Alignment.Center,
                ) {
                    WebIconGlyph(
                        WebIcon.Close,
                        glyphSize = 15.dp,
                        tint = if (selected) content else scheme.onSurfaceVariant.copy(alpha = 0.55f),
                    )
                }
            }
        }
    }
}
