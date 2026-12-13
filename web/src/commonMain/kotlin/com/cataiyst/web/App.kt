package com.cataiyst.web

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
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
import com.cataiyst.editor.render.EditorSurface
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
    // The page switch uses the theme's spring rather than a fixed tween: the same boundary that
    // slides a tab slides a screen, one fifth of the width either way.
    val travel = motionSpatial<IntOffset>()
    val fade = motionEffects<Float>()
    val quickTravel = motionFast<IntOffset>()
    val quickFade = motionFastEffects<Float>()
    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            val direction = if (screenOrder(targetState) >= screenOrder(initialState)) 1 else -1
            (fadeIn(fade) + slideInHorizontally(travel) { direction * it / 5 }) togetherWith
                (fadeOut(quickFade) + slideOutHorizontally(quickTravel) { -direction * it / 5 })
        },
        label = "screen",
    ) { current ->
        when (current) {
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
}

/** Deeper screens are higher, so the travel direction follows the hierarchy like Android's nav. */
private fun screenOrder(screen: Screen): Int = when (screen) {
    Screen.Home -> 0
    is Screen.Project -> 1
    Screen.Settings, Screen.Plugins -> 2
}

/** A disk/buffer disagreement the autosave refused to resolve on its own. */
private data class ConflictState(val path: String, val disk: String, val mine: String)

private val panelTitles = listOf("诊断", "编译", "运行", "助手", "终端", "仓库", "大纲")

@Composable
private fun ProjectShell(client: LocalApi, projectId: String, projects: List<ProjectEntry>, dark: Boolean, onToggleTheme: () -> Unit, onBack: () -> Unit) {
    var filePanelOpen by remember { mutableStateOf(true) }
    var rightPanelOpen by remember { mutableStateOf(true) }
    var selectedPanel by remember { mutableStateOf(0) }
    var openPath by remember { mutableStateOf("Main.kt") }
    var lastCommand by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    // The tab the long-press menu is asking about, so a drag can be told from a reorganisation.
    var tabMenuFor by remember { mutableStateOf<String?>(null) }
    // The disk-side counterpart of every loaded buffer, so a save can tell "the file moved"
    // from "the reader typed"; a conflict surfaces in the strip rather than being overwritten.
    val savedTexts = remember { mutableStateMapOf<String, String>() }
    var conflictFor by remember { mutableStateOf<ConflictState?>(null) }
    var showDiskFor by remember { mutableStateOf<ConflictState?>(null) }
    var tabsRestored by remember { mutableStateOf(false) }

    // Per-file states, as Android's ProjectShell keeps them: the top bar's pen/eye is an input
    // lock that never swaps pages, and the markdown capsule is the only thing that swaps reader
    // and editor. Markdown opens reading, everything else opens editing.
    val inputLocks = remember { mutableStateMapOf<String, Boolean>() }
    val readModes = remember { mutableStateMapOf<String, Boolean>() }
    val openTabs = remember { mutableStateListOf<String>() }

    /** A command receipt goes to both owners: the run panel keeps the log, the toast keeps the eye. */
    fun tell(what: String?) {
        lastCommand = what
        if (what != null) {
            notice = what
        }
    }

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
                savedTexts[current.path] = text
            }
        }
    }
    // Auto-save, mirroring the Android shell: stop typing 900ms, then write the buffer back.
    // The write is a read-compare-write: if the disk moved since the last load or save, the
    // buffer does not silently win — the conflict strip asks, as the phone's does.
    androidx.compose.runtime.LaunchedEffect(entry?.path, controllers[openPath]?.document?.revision) {
        val current = entry ?: return@LaunchedEffect
        val ctrl = controllers[current.path] ?: return@LaunchedEffect
        if (!fromServer || !ctrl.document.isDirty) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        val text = ctrl.document.text()
        val disk = client.text(projectId, current.path)
        val baseline = savedTexts[current.path]
        if (disk != null && baseline != null && disk != baseline) {
            conflictFor = ConflictState(current.path, disk = disk, mine = text)
        } else {
            val ok = client.writeText(projectId, current.path, text)
            if (ok) {
                savedTexts[current.path] = text
                ctrl.document.markSaved()
            } else tell("保存失败：${current.path}")
        }
    }
    val isMarkdown = openPath.endsWith(".md", ignoreCase = true)
    // Absent means "the file's own default": markdown reads, everything else edits.
    val currentReading = readModes[openPath] ?: isMarkdown
    val currentLocked = inputLocks[openPath] == true
    val shownReadMode = isMarkdown && currentReading
    val project = projects.firstOrNull { it.id == projectId }

    // The undo verbs are file verbs, so they read the active editor's own history; a verb that
    // has nothing to do (or cannot, because the file is locked) greys to 35%, as on Android.
    val canUndo = controller?.canUndo == true
    val canRedo = controller?.canRedo == true
    val undoEnabled = canUndo && !currentLocked
    val redoEnabled = canRedo && !currentLocked

    // The strip owns an order a long press can change; opening a path appends it.
    androidx.compose.runtime.LaunchedEffect(openPath) {
        if (openPath.isNotEmpty() && openTabs.none { it == openPath }) openTabs.add(openPath)
    }

    // The working set outlives a refresh, as Android's OpenTabsSession outlives the screen:
    // paths only, never text, and a saved path that no longer exists is skipped, not resurrected.
    androidx.compose.runtime.LaunchedEffect(files) {
        if (tabsRestored) return@LaunchedEffect
        val saved = TabsStorage.load() ?: return@LaunchedEffect
        tabsRestored = true
        val known = files.map { node: FileNode -> node.path }.toSet()
        val restored = saved.paths.filter { it in known }
        if (restored.isNotEmpty()) {
            openTabs.clear()
            openTabs.addAll(restored)
            if (saved.active in known) openPath = saved.active
        }
    }
    androidx.compose.runtime.LaunchedEffect(openTabs.toList(), openPath) {
        TabsStorage.save(openTabs.toList(), openPath)
    }

    val menuTint by animateColorAsState(
        if (filePanelOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        tween(160), label = "menuTint",
    )
    val panelTint by animateColorAsState(
        if (rightPanelOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        tween(160), label = "panelTint",
    )

    // A notice is a receipt, not a panel: it names what ran and gets out of the way.
    val travel = motionSpatial<IntOffset>()
    val fade = motionEffects<Float>()
    val quickFade = motionFastEffects<Float>()
    androidx.compose.runtime.LaunchedEffect(notice) {
        if (notice != null) {
            delay(2800)
            notice = null
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        // Top bar: 40px circular buttons, 2px gaps, no labels (checklist §7).
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = Ui.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { filePanelOpen = !filePanelOpen }, modifier = Modifier.size(40.dp)) {
                WebIconGlyph(WebIcon.Menu, tint = menuTint)
            }
            Text(scriptAwareAnnotatedString(project?.name ?: projectId),
                modifier = Modifier.weight(1f).padding(horizontal = Ui.s),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            TopBarGlyph(onClick = { if (controller != null && !currentLocked) controller.undo() }, enabled = undoEnabled) {
                WebIconGlyph(WebIcon.Undo, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (undoEnabled) 1f else 0.35f))
            }
            TopBarGlyph(onClick = { if (controller != null && !currentLocked) controller.redo() }, enabled = redoEnabled) {
                WebIconGlyph(WebIcon.Redo, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (redoEnabled) 1f else 0.35f))
            }
            TopBarGlyph(onClick = {
                // The pen/eye never swaps pages: on a reader page it drops back to the editor,
                // on the editor page it only toggles the input lock.
                if (openPath.isEmpty()) return@TopBarGlyph
                if (currentReading) {
                    readModes[openPath] = false
                    inputLocks[openPath] = false
                } else {
                    inputLocks[openPath] = !currentLocked
                }
            }) {
                if (currentLocked || shownReadMode) ReadGlyph() else WebIconGlyph(WebIcon.Edit)
            }
            TopBarGlyph(onClick = { tell("运行"); selectedPanel = 2; rightPanelOpen = true }) {
                WebIconGlyph(WebIcon.Play, tint = MaterialTheme.colorScheme.onSurface)
            }
            TopBarGlyph(onClick = { rightPanelOpen = !rightPanelOpen }) { WebIconGlyph(WebIcon.Panel, tint = panelTint) }
        }

        Row(Modifier.fillMaxSize()) {
            // The left drawer docks rather than overlays on the desktop, but it still travels in
            // from the edge it came from on the phone, so opening is one motion, not a snap.
            AnimatedVisibility(
                visible = filePanelOpen,
                enter = slideInHorizontally(motionSpatial()) { -it } + fadeIn(motionEffects()),
                exit = slideOutHorizontally(motionFast()) { -it } + fadeOut(motionFastEffects()),
            ) {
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
                        inputLocks[it] = false
                    },
                    onCreateEntry = { parent, name, dir ->
                        val path = if (parent.isEmpty()) name else "$parent/$name"
                        kotlinx.coroutines.MainScope().launch {
                            val ok = if (fromServer) client.createEntry(projectId, path, dir) else true
                            if (ok) {
                                if (fromServer) client.files(projectId)?.let { files = it } else files = files + FileNode(path, dir)
                                tell("已新建${if (dir) "目录" else "文件"}：$path")
                            } else tell("新建失败：$path")
                        }
                    },
                    onRenameEntry = { path, name ->
                        val parent = path.substringBeforeLast('/', "")
                        val renamed = if (parent.isEmpty()) name else "$parent/$name"
                        kotlinx.coroutines.MainScope().launch {
                            val ok = if (fromServer) client.renameEntry(projectId, path, name) else true
                            if (ok) {
                                if (fromServer) client.files(projectId)?.let { files = it } else files = files.map { if (it.path == path) FileNode(renamed, it.isDir, it.content) else it }
                                tell("已重命名为：$renamed")
                            } else tell("重命名失败：$path")
                        }
                    },
                    onDeleteEntry = { path ->
                        kotlinx.coroutines.MainScope().launch {
                            val ok = if (fromServer) client.deleteEntry(projectId, path) else true
                            if (ok) {
                                if (fromServer) client.files(projectId)?.let { files = it } else files = files.filterNot { it.path == path || it.path.startsWith("$path/") }
                                tell("已删除：$path")
                            } else tell("删除失败：$path")
                        }
                    },
                )
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Column(Modifier.fillMaxSize()) {
                    TabStrip(
                        tabs = openTabs,
                        active = openPath,
                        dirty = { path -> controllers[path]?.document?.isDirty == true },
                        onSelect = { path -> openPath = path },
                        onClose = { path ->
                            openTabs.remove(path)
                            controllers.remove(path)
                            if (path == openPath) openPath = openTabs.firstOrNull() ?: ""
                        },
                        onLongPress = { path -> tabMenuFor = path },
                    )
                    // The body crossfades between files: a tab switch is a change of what the
                    // reader is looking at, and a hard cut reads as the page having dropped work.
                    AnimatedContent(
                        targetState = openPath,
                        transitionSpec = {
                            val from = openTabs.indexOf(initialState)
                            val to = openTabs.indexOf(targetState)
                            val direction = when {
                                from < 0 || to < 0 || from == to -> 0
                                to > from -> 1
                                else -> -1
                            }
                            (fadeIn(tween(160)) + slideInHorizontally(tween(210)) {
                                if (direction == 0) 0 else direction * it / 10
                            }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(tween(170)) {
                                if (direction == 0) 0 else -direction * it / 12
                            })
                        },
                        label = "fileBody",
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) { path ->
                        val shown = files.firstOrNull { it.path == path && !it.isDir }
                        if (shown == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(scriptAwareAnnotatedString("从左侧选择文件"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            Box(Modifier.fillMaxSize()) {
                                // The only page swap in the shell: the markdown capsule moves the
                                // reader in and out, and the travel mirrors where it is going.
                                AnimatedContent(
                                    targetState = isMarkdown && (readModes[path] ?: true),
                                    transitionSpec = {
                                        val towardReader = targetState
                                        (fadeIn(tween(160)) + slideInHorizontally(tween(220)) {
                                            if (towardReader) it / 10 else -it / 10
                                        }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(tween(180)) {
                                            if (towardReader) -it / 10 else it / 10
                                        })
                                    },
                                    label = "mdPage",
                                ) { reading ->
                                    if (reading) {
                                        MarkdownReader(shown.content)
                                    } else {
                                        EditorPane(
                                            controller = controllers.getOrPut(path) { EditorController(shown.content) },
                                            path = shown.path,
                                            inputLocked = inputLocks[path] == true,
                                            onReadingChange = { read ->
                                                readModes[path] = read
                                            },
                                            hostRef = ::tell,
                                            onSave = {
                                                val current = files.firstOrNull { it.path == path && !it.isDir }
                                                val ctrl = controllers[path]
                                                if (fromServer && current != null && ctrl != null) {
                                                    kotlinx.coroutines.MainScope().launch {
                                                        val ok = client.writeText(projectId, current.path, ctrl.document.text())
                                                        if (ok) {
                                                            ctrl.document.markSaved()
                                                            tell("已保存：${current.path}")
                                                        } else tell("保存失败：${current.path}")
                                                    }
                                                } else tell("已保存")
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                // The mode capsule belongs to the file page, not to either pane:
                                // it stays in the corner through the swap, as on Android.
                                if (path == openPath && openPath.endsWith(".md", ignoreCase = true)) {
                                    ModeCapsule(
                                        read = readModes[path] ?: true,
                                        onRead = { readModes[path] = true },
                                        onEdit = { readModes[path] = false; inputLocks[path] = false },
                                        modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = Ui.l, vertical = Ui.s),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = rightPanelOpen,
                enter = slideInHorizontally(motionSpatial()) { it } + fadeIn(motionEffects()),
                exit = slideOutHorizontally(motionFast()) { it } + fadeOut(motionFastEffects()),
            ) {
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

        // A command's receipt, where the eye already is: it lands, and leaves on its own.
        AnimatedVisibility(
            visible = notice != null,
            enter = fadeIn(fade) + scaleIn(motionSpatial(), initialScale = 0.88f) + slideInVertically(travel) { -it / 3 },
            exit = fadeOut(quickFade),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = Ui.xl, start = Ui.m, end = Ui.m),
        ) {
            val text = notice ?: return@AnimatedVisibility
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = RoundedCornerShape(Ui.m),
                shadowElevation = 4.dp,
            ) {
                Text(scriptAwareAnnotatedString(text),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = Ui.m, vertical = Ui.xs),
                )
            }
        }

        // The conflict strip: a file that moved on disk is never silently overwritten. It sits
        // bottom-left, away from the top edge's floating tools, with the same three answers
        // the Android file page gives.
        AnimatedVisibility(
            visible = conflictFor != null,
            enter = slideInVertically(motionSpatial()) { it / 2 } + fadeIn(motionEffects()),
            exit = fadeOut(motionFastEffects()),
            modifier = Modifier.align(Alignment.BottomStart).padding(Ui.m),
        ) {
            val conflict = conflictFor ?: return@AnimatedVisibility
            val deltaLines = conflict.disk.lines().size - conflict.mine.lines().size
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                shape = RoundedCornerShape(Ui.m),
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.padding(Ui.m)) {
                    Text(scriptAwareAnnotatedString(
                        "${conflict.path} 在磁盘上被外部修改（${if (deltaLines >= 0) "+" else ""}$deltaLines 行）。",
                    ), style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(Ui.xs)) {
                        TextButton(onClick = { showDiskFor = conflict }) { Text(scriptAwareAnnotatedString("看磁盘版")) }
                        TextButton(onClick = {
                            controllers[conflict.path] = EditorController(conflict.disk)
                            savedTexts[conflict.path] = conflict.disk
                            conflictFor = null
                            tell("已采用磁盘版本")
                        }) { Text(scriptAwareAnnotatedString("采用磁盘")) }
                        TextButton(onClick = {
                            kotlinx.coroutines.MainScope().launch {
                                val ok = client.writeText(projectId, conflict.path, conflict.mine)
                                if (ok) {
                                    savedTexts[conflict.path] = conflict.mine
                                    controllers[conflict.path]?.document?.markSaved()
                                    conflictFor = null
                                    tell("已保留我的修改")
                                } else tell("保存失败：${conflict.path}")
                            }
                        }) { Text(scriptAwareAnnotatedString("保留我的")) }
                    }
                }
            }
        }
    }

    // "What does the disk actually say" for a conflict, as a read-only peek before deciding.
    showDiskFor?.let { conflict ->
        AlertDialog(
            onDismissRequest = { showDiskFor = null },
            title = { Text(scriptAwareAnnotatedString("磁盘版本：${conflict.path}")) },
            text = {
                Text(scriptAwareAnnotatedString(conflict.disk),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 16,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            confirmButton = { TextButton(onClick = { showDiskFor = null }) { Text(scriptAwareAnnotatedString("关闭")) } },
        )
    }

    // The tab's own menu, as Android's AlertDialog draws it: the long press reorganises, the
    // tap switches. Closing here is the same close the strip's cross performs.
    tabMenuFor?.let { path ->
        val index = openTabs.indexOf(path)
        AlertDialog(
            onDismissRequest = { tabMenuFor = null },
            title = { Text(scriptAwareAnnotatedString(path.substringAfterLast('/'))) },
            text = {
                Text(scriptAwareAnnotatedString("标签页是并列的工作对象；抽屉里的面板是全局单例。要切换就点一下，长按才会到这里。"))
            },
            confirmButton = {
                TextButton(onClick = {
                    tabMenuFor = null
                    openTabs.remove(path)
                    controllers.remove(path)
                    if (path == openPath) openPath = openTabs.firstOrNull() ?: ""
                }) { Text(scriptAwareAnnotatedString("关闭此标签")) }
            },
            dismissButton = {
                Row {
                    if (index > 0) {
                        TextButton(onClick = {
                            tabMenuFor = null
                            openTabs.removeAt(index)
                            openTabs.add(index - 1, path)
                        }) { Text(scriptAwareAnnotatedString("左移")) }
                    }
                    if (index in 0 until openTabs.lastIndex) {
                        TextButton(onClick = {
                            tabMenuFor = null
                            openTabs.removeAt(index)
                            openTabs.add(index + 1, path)
                        }) { Text(scriptAwareAnnotatedString("右移")) }
                    }
                }
            },
        )
    }
}

@Composable
private fun TopBarGlyph(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .pressBounce(interaction)
            .clickable(interaction, indication = ripple(), enabled = enabled) { if (enabled) onClick() },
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
    inputLocked: Boolean,
    onReadingChange: (Boolean) -> Unit,
    hostRef: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = remember(controller) { EditorActionHost(controller, LocalClipboard) }
    var revision by remember(controller) { mutableStateOf(0) }
    var findOpen by remember(controller) { mutableStateOf(false) }
    var findMatches by remember(controller) { mutableStateOf(emptyList<DocumentRange>()) }
    var findCursor by remember(controller) { mutableStateOf(0) }
    androidx.compose.runtime.DisposableEffect(controller) {
        val listener: (com.cataiyst.editor.state.EditorEvent) -> Unit = { revision++ }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }

    val isMarkdown = path.endsWith(".md", ignoreCase = true) || path.endsWith(".markdown", ignoreCase = true)
    val scheme = MaterialTheme.colorScheme
    // The kernel's own markdown colouring for md sources; nothing for code, as Android's
    // LanguageRegistry is not wired here yet. Find hits paint over whichever base this is.
    val baseSpans: com.cataiyst.editor.highlight.SpanSource =
        if (isMarkdown) com.cataiyst.editor.markdown.markdownSpanSource(controller.document)
        else com.cataiyst.editor.highlight.SpanSource.None
    val spans = if (findOpen && findMatches.isNotEmpty()) {
        com.cataiyst.editor.highlight.CompositeSpanSource(
            listOf(
                baseSpans,
                com.cataiyst.editor.highlight.FindHighlightSource(
                    findMatches, findCursor,
                    scheme.primary.copy(alpha = 0.16f), scheme.primary.copy(alpha = 0.38f),
                ),
            ),
        )
    } else {
        baseSpans
    }
    // Markdown gets no completion (the popup was moving the caret while punctuation was typed);
    // code files keep the document-word source the Android shell uses without an LSP.
    val completion = remember(controller, isMarkdown) {
        if (isMarkdown) com.cataiyst.editor.completion.CompletionSource.None
        else com.cataiyst.editor.completion.DocumentWordsCompletion(controller.document)
    }
    val selectionActions = if (inputLocked) emptyList() else com.cataiyst.editor.ui.rememberSelectionActions(controller)
    val style = com.cataiyst.design.editorStyle(fontFamily = editorFontFamily())

    Box(modifier.fillMaxSize().background(style.background)) {
        Column(Modifier.fillMaxSize()) {
        EditorSurface(
            controller = controller,
            style = style,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            spanSource = spans,
            completionSource = completion,
            blockSource = com.cataiyst.editor.structure.defaultBlockSource(),
            selectionActions = selectionActions,
            onMenuRequest = { selectionActions },
            onAction = { action ->
                when (action) {
                    com.cataiyst.editor.action.EditorAction.Find -> { findOpen = true; true }
                    com.cataiyst.editor.action.EditorAction.Save -> { onSave(); true }
                    com.cataiyst.editor.action.EditorAction.Dismiss -> {
                        if (findOpen) { findOpen = false; true } else false
                    }
                    else -> host.perform(action)
                }
            },
            onShortcut = { event ->
                // KeyMap owns the navigation keys; the command chords live here, as Android's
                // ShortcutRegistry does, only smaller: the web shell has no configurable set.
                val ctrl = event.isCtrlPressed || event.isMetaPressed
                if (!ctrl) {
                    false
                } else {
                    when (event.key) {
                        androidx.compose.ui.input.key.Key.Z -> {
                            if (event.isShiftPressed) { host.perform(com.cataiyst.editor.action.EditorAction.Redo); hostRef("重做") }
                            else { host.perform(com.cataiyst.editor.action.EditorAction.Undo); hostRef("撤销") }
                            true
                        }
                        androidx.compose.ui.input.key.Key.Y -> {
                            host.perform(com.cataiyst.editor.action.EditorAction.Redo); hostRef("重做"); true
                        }
                        androidx.compose.ui.input.key.Key.F -> { findOpen = true; true }
                        androidx.compose.ui.input.key.Key.S -> { onSave(); true }
                        else -> false
                    }
                }
            },
            onActivate = com.cataiyst.editor.markdown.rememberMarkdownActivations(controller),
            acceptsInput = !inputLocked,
            elasticCaret = true,
        )
        // The symbol bar is the editor's furniture: it rides the surface's edge when the file is
        // writable and folds away when it is not, rather than vanishing in a hard cut.
        AnimatedVisibility(
            visible = !inputLocked,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(100)),
        ) {
            SymbolBarRow(host = host, controller = controller, onAction = hostRef)
        }
        // The caret's address, right-aligned where the reader's eye already rests. The verbs
        // live in the top bar (and in Ctrl+Z/Y/F/S), so nothing else does here.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Ui.s, vertical = Ui.xs),
        ) {
            Box(Modifier.weight(1f)) {}
            Text(scriptAwareAnnotatedString("Ln ${controller.caretLine + 1}, Col ${controller.caretColumn + 1}${if (inputLocked) " · 已锁定" else ""}"),
                color = scheme.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
        }
        // The find strip floats at the bottom of the pane, over the furniture row, and the hits it
        // publishes are the hits the surface paints: one match list, two readers.
        if (findOpen && !inputLocked) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(Ui.s)
                    .shadow(10.dp, RoundedCornerShape(16.dp)),
            ) {
                FindBar(
                    controller = controller,
                    onClose = { findOpen = false },
                    onJump = { range ->
                        controller.setCaret(range.start)
                        controller.setCaret(range.end, extend = true)
                    },
                    onMatches = { matched, cursor -> findMatches = matched; findCursor = cursor },
                )
            }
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
                val strip = rememberLazyListState()
                LaunchedEffect(selected) { strip.animateScrollToItem(selected) }
                LazyRow(
                    state = strip,
                    modifier = Modifier.weight(1f).padding(start = Ui.l, end = Ui.s),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(panelTitles) { index, title ->
                        val active = index == selected
                        val background by animateColorAsState(
                            if (active) scheme.primaryContainer else scheme.surfaceContainerHigh,
                            tween(160), label = "panelChip",
                        )
                        val content by animateColorAsState(
                            if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            tween(160), label = "panelChipContent",
                        )
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                .background(background)
                                .clickable { onSelect(index) },
                            contentAlignment = Alignment.Center,
                        ) {
                            WebIconGlyph(
                                panelIcon(index),
                                glyphSize = 24.dp,
                                tint = content,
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
            // A page change travels horizontally like the phone's drawer: the direction follows
            // the strip's own order, so left and right are not the same animation played backwards.
            AnimatedContent(
                targetState = selected,
                transitionSpec = {
                    val direction = if (targetState >= initialState) 1 else -1
                    (slideInHorizontally(tween(210)) { direction * it / 5 } + fadeIn(tween(160))) togetherWith
                        (slideOutHorizontally(tween(170)) { -direction * it / 5 } + fadeOut(tween(120)))
                },
                label = "panelPage",
            ) { page ->
                when (page) {
                    0 -> PanelDiagnostics(uiTabs)
                    1 -> PanelBuild(running = execRunning, onRunExec = onRunExec)
                    2 -> PanelRun(lastCommand, running = execRunning, onRunExec = onRunExec)
                    3 -> PanelAssistant()
                    4 -> PanelTerminal(terminalLines, execRunning, onRunExec)
                    5 -> PanelRepo(git)
                    else -> PanelOutline(currentText)
                }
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
private fun PanelTerminal(lines: List<String> = emptyList(), running: Boolean = false, onRunExec: (String) -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    var command by remember { mutableStateOf("") }
    // The terminal's status pulse: 900ms linear in and out, one of the shell's three allowed
    // infinite animations (thinking dots and refresh spin are the other two).
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "termPulse")
    val pulseAlpha by pulse.animateFloat(
        0.35f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )
    ToolCard {
        Text(scriptAwareAnnotatedString("终端"), style = MaterialTheme.typography.titleMedium)
        Column(Modifier.background(scheme.surfaceContainerLowest).padding(Ui.m)) {
            if (lines.isEmpty()) {
                Text(scriptAwareAnnotatedString("\$ cataiyst --version"), fontSize = 12.sp, color = scheme.onSurface)
                Text(scriptAwareAnnotatedString("0.1-demo (web)"), fontSize = 12.sp, color = scheme.onSurfaceVariant)
            } else {
                lines.forEach { line -> Text(scriptAwareAnnotatedString(line), fontSize = 12.sp, color = scheme.onSurface) }
            }
            if (running) Text(scriptAwareAnnotatedString("执行中…"), fontSize = 12.sp, color = SuccessColor().copy(alpha = pulseAlpha))
            // The command line: Enter runs through the service's exec, exactly one command per
            // trip, because that is all the loopback API promises.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Ui.xs)) {
                Text(scriptAwareAnnotatedString("$ "), fontSize = 12.sp, color = scheme.primary)
                androidx.compose.foundation.text.BasicTextField(
                    value = command,
                    onValueChange = { command = it },
                    singleLine = true,
                    enabled = !running,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = scheme.onSurface,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    ),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier.weight(1f)
                        .onKeyEvent { event ->
                            if (event.type == androidx.compose.ui.input.key.KeyEventType.KeyUp && event.key == Key.Enter && command.isNotBlank()) {
                                onRunExec(command.trim())
                                command = ""
                                true
                            } else false
                        },
                )
            }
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
 * and a close target. A long press opens the reorganisation menu rather than dragging the tab.
 */
@Composable
private fun TabStrip(
    tabs: List<String>,
    active: String,
    dirty: (String) -> Boolean,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onLongPress: (String) -> Unit = {},
) {
    if (tabs.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val strip = rememberLazyListState()
    // A selected tab is scrolled into view the same way the phone's strip does it.
    LaunchedEffect(active) {
        val index = tabs.indexOfFirst { it == active }
        if (index >= 0) strip.animateScrollToItem(index)
    }
    LazyRow(
        state = strip,
        modifier = Modifier.fillMaxWidth().background(scheme.surfaceContainerLow),
    ) {
        items(tabs, key = { it }) { path ->
            val selected = path == active
            val interaction = remember(path) { MutableInteractionSource() }
            val content by animateColorAsState(
                if (selected) scheme.primary else scheme.onSurfaceVariant,
                tween(160), label = "tabContent",
            )
            val background by animateColorAsState(
                if (selected) scheme.surfaceContainerHigh else Color.Transparent,
                tween(160), label = "tabBackground",
            )
            Row(
                Modifier
                    .animateItem(
                        fadeInSpec = tween(durationMillis = 180, delayMillis = 26),
                        fadeOutSpec = tween(120),
                    )
                    .background(background)
                    .clip(RoundedCornerShape(topEnd = Ui.m, bottomEnd = Ui.m))
                    .pressBounce(interaction, pressedScale = 0.94f)
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = ripple(),
                        onClick = { onSelect(path) },
                        onLongClick = { onLongPress(path) },
                    )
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
