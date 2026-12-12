package com.cataiyst.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Output
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cataiyst.plugin.BuiltIns
import com.cataiyst.plugin.PanelEntry
import com.cataiyst.plugin.PanelRegistry
import com.cataiyst.plugin.TabKindRegistry
import com.cataiyst.plugin.ViewSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The project page's shell: one top bar, one tab strip, two drawers.
 *
 * A shell may only be a frame. Every region below renders files or plugin contributions; there is
 * no separate conversation layer any more, and the local server drives the same tab/panel state a
 * person touches.
 */

private sealed interface Drawer {
    data object None : Drawer
    data object Left : Drawer
    data object Right : Drawer
}

/**
 * A tab is a contribution plus a target, not a variant of a sealed type. The shell holds it in
 * [ShellController] so an external caller and a tap open the same tab.
 */
internal typealias Tab = ShellTab

@Composable
internal fun ProjectScreen(
    session: IdeSession,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val workspace = session.workspace

    // Motion values are captured here because enter/exit lambdas are not composable. One spatial
    // spring for anything that travels, one effects spec for anything that only fades.
    val travel = motionSpatial<IntOffset>()
    val quickTravel = motionFast<IntOffset>()
    val fade = motionEffects<Float>()
    val quickFade = motionFastEffects<Float>()
    val grow = motionSpatial<Float>()

    val shell by session.shell.state.collectAsStateWithLifecycle()
    val tabs = shell.tabs
    val active = shell.active
    var closedTabs by remember { mutableStateOf<List<Tab>>(emptyList()) }
    val drawer = when {
        shell.filesOpen -> Drawer.Left
        shell.panelOpen -> Drawer.Right
        else -> Drawer.None
    }
    var menuFor by remember { mutableStateOf<Tab?>(null) }
    val scope = rememberCoroutineScope()
    val filePage = remember { FilePageState() }
    val editorContext = LocalContext.current
    val openFiles = remember(session.profile.id, editorContext) {
        val journalDir = java.io.File(editorContext.filesDir, "editor/${session.profile.id}").also { it.mkdirs() }
        OpenFiles { path -> EditorJournal(journalDir, path) }
    }

    // A write through the shared Workspace — from a plugin, the local server, or another screen —
    // reaches the open buffer instead of only the disk.
    DisposableEffect(workspace) {
        val listener: (String, String) -> Unit = { path, text ->
            filePage.revision.value++
            openFiles.applyExternal(path, text)
        }
        workspace.onWrite(listener)
        onDispose { workspace.offWrite(listener) }
    }

    // Changes that never pass through Workspace, such as adb or a guest process. The tree
    // re-flattens, and an open buffer takes the same path a direct write does.
    LaunchedEffect(workspace) {
        FileWatcher(workspace.root).changes().collect { changed ->
            if (changed.isEmpty()) return@collect
            if (BuildConfig.DEBUG) android.util.Log.i("CataiystWatch", "changed=$changed")
            filePage.revision.value++
            changed.forEach { path ->
                if (openFiles.of(path) == null) return@forEach
                workspace.readText(path)?.let { openFiles.applyExternal(path, it) }
            }
        }
    }

    // Contributions, not variants: the editor, the markdown preview and the web tab are entries in
    // this table. Built-ins and installed plugins share it, so a plugin's tab is dispatched by the
    // same `kindId` a built-in uses and there is no second path only plugins can take.
    val context = LocalContext.current
    val pluginGeneration = PluginHost.generation
    val templateId = session.profile.template
    val template = remember(templateId, pluginGeneration) { Templates.find(context, templateId) }
    val installedAll = remember(context, pluginGeneration) { PluginHost.get(context) }
    // A plugin that names templates only reaches the projects it named. Templates themselves are
    // read from the unfiltered set: the chooser needs them before a project exists.
    val installed = remember(installedAll, templateId) { installedAll.forProject(templateId) }
    val tabKinds = remember(installed) { TabKindRegistry(BuiltIns.tabKinds() + installed.tabs) }
    val panelRegistry = remember(installed, template) {
        val pages = BuiltIns.panels().toMutableList()
        if (template?.tasks?.isNotEmpty() == true) {
            pages += PanelEntry(BuiltIns.TASKS, "任务", ViewSpec.Native(BuiltIns.TASKS))
        }
        PanelRegistry(pages + installed.panels)
    }

    // Tool pages outlive the drawer: a closed panel must not kill a shell or drop a draft commit.
    val terminalHost = remember(workspace.root) { TerminalHost(context.applicationContext, workspace.root) }
    val repoHost = remember(workspace.root) { RepoHost(context.applicationContext, workspace.root) }
    val taskHost = remember(workspace.root) { TaskHost(context.applicationContext, workspace) }
    DisposableEffect(terminalHost) { onDispose { terminalHost.close() } }
    DisposableEffect(repoHost) { onDispose { repoHost.close() } }
    DisposableEffect(taskHost) { onDispose { taskHost.close() } }
    // Language contributions decide which span source a path gets: the built-in md plugin names
    // "markdown", a plugin can add more; the host maps the id to a provider.
    val languageKinds = remember(installed) { LanguageRegistry(BuiltIns.languages() + installed.languages) }

    // A language server is per project and per language. Starting one also triggers the runtime
    // check the plugin declared: the first Python project unpacks the bundled toolchain, later
    // entries only verify it.
    val lspServer = remember(installed) { installed.languages.firstNotNullOfOrNull { it.lsp } }
    val lspHost = remember(workspace.root, lspServer) {
        lspServer?.let { LspHost(context.applicationContext, workspace, it) }
    }
    DisposableEffect(lspHost) { onDispose { lspHost?.close() } }
    LaunchedEffect(lspHost, templateId) {
        if (lspHost != null && RuntimeEnv.ensure(context)) lspHost.start()
    }

    // Plugins contribute commands and keys through the same registry the tabs use. Chords are
    // resolved here, but only after KeyMap's built-ins have declined the key, so a plugin cannot
    // shadow Ctrl+S or an arrow.
    val pluginCommands = remember(installed) { com.cataiyst.plugin.Commands.of(installed.manifests.values) }
    val pluginBindings = remember(installed) { com.cataiyst.plugin.Keybindings.of(installed.manifests.values) }
    val commandByChord = remember(pluginBindings) { com.cataiyst.plugin.Keybindings.resolver(pluginBindings) }
    val pluginFiles = remember(context) { PluginHost(java.io.File(context.filesDir, "plugins")) }
    var commandNotice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(commandNotice) {
        if (commandNotice != null) {
            delay(2800)
            commandNotice = null
        }
    }

    fun chordOf(event: KeyEvent): String? = ShortcutChords.of(event)?.id

    fun runPluginCommand(id: String) {
        val entry = pluginCommands.firstOrNull { it.id == id }
        if (entry == null) {
            commandNotice = "没有这个命令：$id"
            return
        }
        val target = active?.target.orEmpty()
        scope.launch {
            val source = withContext(Dispatchers.IO) { pluginFiles.scriptSource(entry.pluginId, entry.run) }
            if (source == null) {
                commandNotice = "找不到命令脚本 ${entry.run}"
                return@launch
            }
            val text = if (
                com.cataiyst.plugin.Permissions.WORKSPACE_READ in entry.permissions && target.isNotEmpty()
            ) {
                withContext(Dispatchers.IO) { workspace.readText(target) }.orEmpty()
            } else {
                ""
            }
            val result = withContext(Dispatchers.Default) {
                ScriptHost().run(
                    source,
                    mapOf("target" to target, "name" to target.substringAfterLast('/'), "text" to text),
                )
            }
            commandNotice = if (result.ok) {
                result.value.lineSequence().firstOrNull { it.isNotBlank() }?.take(120) ?: "命令完成"
            } else {
                "命令失败：${result.error}".take(160)
            }
        }
    }

    // The working set belongs to the project, so it is restored per project and only ever stores
    // paths and carets — never text. A file that disappeared is skipped rather than resurrected.
    val sessionStore = remember(session.profile.id) {
        OpenTabsSession(
            context.getSharedPreferences("open-tabs", android.content.Context.MODE_PRIVATE),
            session.profile.id,
        )
    }
    val carets = remember { mutableStateMapOf<String, Int>() }
    var caretTick by remember { mutableIntStateOf(0) }
    var restored by remember { mutableStateOf(false) }
    var readyToSave by remember { mutableStateOf(false) }

    val jumpTargets = remember { mutableStateMapOf<String, Int>() }
    // Per-file reading page, owned here so the top bar's pen/eye stays in step with the
    // file page's own capsule. Absent means "the file page's default" (markdown reads).
    val readingModes = remember { mutableStateMapOf<String, Boolean>() }
    // The top bar's pen/eye is an input lock, not a page switch: locked means the editor page
    // stays put but the IME never comes up and nothing writes into the buffer. The markdown
    // capsule is the only thing that actually swaps reader and editor pages.
    val inputLockedModes = remember { mutableStateMapOf<String, Boolean>() }

    // The active editor's controller, so the top bar can read canUndo/canRedo and drive undo/redo.
    val activeEditor = active?.takeIf { it.kindId == BuiltIns.EDITOR && !it.target.startsWith("ext:") }
        ?.let { openFiles.of(it.target) }?.controller
    val canUndo = activeEditor?.canUndo == true
    val canRedo = activeEditor?.canRedo == true

    // Debounced so a word typed in one breath is one walk of the workspace, and cancelled by a
    // newer query because the old answer is about text nobody is looking for any more. The
    // query lives in the drawer box now; this effect only runs while that drawer is up.
    LaunchedEffect(shell.filesOpen, filePage.openPath.value) {
        if (!shell.filesOpen) return@LaunchedEffect
        val query = filePage.openPath.value
        if (query.isBlank()) {
            filePage.searchHits.value = emptyList()
            filePage.searching.value = false
            return@LaunchedEffect
        }
        if (filePage.projectFiles.value.isEmpty()) {
            filePage.projectFiles.value = ProjectSearch.files(workspace.root)
        }
        delay(250)
        filePage.searching.value = true
        filePage.searchHits.value = ProjectSearch.run(workspace.root, query)
        filePage.searching.value = false
    }

    LaunchedEffect(session.profile.id) {
        if (restored) return@LaunchedEffect
        restored = true
        val stored = sessionStore.restore()
        // The fixture workspaces are seeded lazily by the file page; restoring before that would
        // filter every saved tab out as "file gone". Seeding is idempotent, so ask now.
        withContext(Dispatchers.IO) { workspace.seedIfEmpty() }
        stored?.let { saved ->
            // A tab opened by the local server before this screen mounted already owns the shell.
            // Restoring the saved working set over it would silently close the caller's tab.
            if (session.shell.state.value.tabs.isNotEmpty()) return@let
            val restored = saved.tabs
                .filter { it.kind == BuiltIns.EDITOR && workspace.file(it.target).isFile }
                .map { Tab(it.kind, it.target, it.label) }
                .distinctBy { it.kindId to it.target }
            session.shell.restore(
                restored,
                restored.firstOrNull { it.target == saved.active } ?: restored.firstOrNull(),
            )
            carets.putAll(saved.carets)
        }
        readyToSave = true
    }

    // A caret move bumps a counter; waiting 400ms after the last one collapses a burst of typing
    // into one write instead of one write per keystroke.
    LaunchedEffect(tabs.toList(), active, caretTick) {
        if (!readyToSave) return@LaunchedEffect
        if (caretTick > 0) delay(400)
        sessionStore.save(
            tabs.filter { it.kindId == BuiltIns.EDITOR }.map { SavedTab(it.kindId, it.target, it.label) },
            active?.takeIf { it.kindId == BuiltIns.EDITOR }?.target,
            carets,
        )
    }

    // Autosave: there is no manual save any more. A burst of typing settles for about a
    // second, then every dirty buffer still open is written out. A failed write says so
    // once, in the notice, and leaves the buffer dirty for the next pass.
    LaunchedEffect(tabs.toList(), caretTick, activeEditor?.document?.revision) {
        if (!readyToSave) return@LaunchedEffect
        delay(900)
        val dirty = tabs.filter {
            it.kindId == BuiltIns.EDITOR && !it.target.startsWith("ext:") && openFiles.isDirty(it.target)
        }
        for (tab in dirty) {
            val buffer = openFiles.of(tab.target) ?: continue
            val text = buffer.text()
            val outcome = withContext(Dispatchers.IO) { workspace.writeText(tab.target, text) }
            if (outcome is Outcome.Done) {
                buffer.markSaved(text)
            } else {
                commandNotice = outcome.message
            }
        }
    }

    fun closeTab(tab: Tab) {
        if (tab.kindId == BuiltIns.EDITOR) openFiles.close(tab.target)
        closedTabs = (listOf(tab) + closedTabs).take(20)
        session.shell.closeTab(tab.kindId, tab.target)
    }

    fun saveThen(tab: Tab, after: () -> Unit) {
        val buffer = openFiles.of(tab.target)
        if (buffer == null) {
            after()
            return
        }
        val text = buffer.text()
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { workspace.writeText(tab.target, text) }
            if (outcome is Outcome.Done) {
                buffer.markSaved(text)
                after()
            }
        }
    }

    // Closing is the one tab action that can destroy work, so every close goes through here.
    // A dirty buffer is saved before the tab goes: unsaved text is persisted, never discarded.
    fun requestClose(tab: Tab) {
        if (tab.kindId == BuiltIns.EDITOR && openFiles.isDirty(tab.target)) {
            saveThen(tab) { closeTab(tab) }
        } else {
            closeTab(tab)
        }
    }

    fun requestCloseAll() {
        val dirty = tabs.filter { it.kindId == BuiltIns.EDITOR && openFiles.isDirty(it.target) }
        if (dirty.isEmpty()) {
            tabs.toList().forEach(::closeTab)
        } else {
            scope.launch {
                for (tab in dirty) saveThen(tab) {}
                tabs.toList().forEach(::closeTab)
            }
        }
    }

    fun requestCloseOthers(keep: Tab) {
        val others = tabs.filter { it != keep }
        val dirty = others.filter { it.kindId == BuiltIns.EDITOR && openFiles.isDirty(it.target) }
        if (dirty.isEmpty()) {
            others.forEach(::closeTab)
        } else {
            scope.launch {
                for (tab in dirty) saveThen(tab) {}
                others.forEach(::closeTab)
            }
        }
    }

    fun openTab(tab: Tab) {
        session.shell.openTab(tab.kindId, tab.target, tab.label)
    }

    /** Search lives in the left drawer's top box now; this is its one door. */
    fun openSearchBox() {
        session.shell.setFiles(true)
        filePage.focusBox.value++
    }

    /** The top bar's run button is a placeholder for now: it lands on the Run panel. */
    fun runActive() {
        session.shell.showPanel(BuiltIns.RUN)
    }

    fun runShortcutAction(binding: ShortcutBinding) {
        when (binding.type) {
            ShortcutActionType.Ide -> when (binding.payload) {
                "closeTab" -> active?.let(::requestClose) ?: run { commandNotice = "没有打开的标签页" }
                "reopenTab" -> {
                    val tab = closedTabs.firstOrNull()
                    if (tab == null) {
                        commandNotice = "没有可重新打开的标签页"
                    } else {
                        closedTabs = closedTabs.drop(1)
                        openTab(tab)
                    }
                }
                "nextTab", "prevTab" -> {
                    if (tabs.size < 2) {
                        commandNotice = "只有一个标签页"
                    } else {
                        val current = tabs.indexOf(active).coerceAtLeast(0)
                        val delta = if (binding.payload == "nextTab") 1 else -1
                        val next = tabs[(current + delta + tabs.size) % tabs.size]
                        session.shell.activate(next.kindId, next.target)
                    }
                }
                "searchWorkspace" -> openSearchBox()
                else -> commandNotice = "未知快捷键动作：${binding.payload}"
            }

            ShortcutActionType.Shell -> scope.launch {
                if (binding.payload.isBlank()) {
                    commandNotice = "快捷键命令为空"
                    return@launch
                }
                val probe = GuestExec.run(
                    context,
                    "shortcut:${binding.id}",
                    workspace.root,
                    binding.payload,
                    60,
                )
                commandNotice = probe.output.lineSequence().firstOrNull { it.isNotBlank() }
                    ?.take(160)
                    ?: if (probe.passed) "命令完成" else "命令退出码 ${probe.exit}"
            }

            ShortcutActionType.Script -> scope.launch {
                val target = active?.target.orEmpty()
                val text = if (target.isNotEmpty()) {
                    withContext(Dispatchers.IO) { workspace.readText(target) }.orEmpty()
                } else {
                    ""
                }
                val result = withContext(Dispatchers.Default) {
                    ScriptHost(1_000).run(
                        binding.payload,
                        mapOf(
                            "target" to target,
                            "name" to target.substringAfterLast('/'),
                            "text" to text,
                            "project" to workspace.root.absolutePath,
                        ),
                    )
                }
                commandNotice = if (result.ok) {
                    result.value.lineSequence().firstOrNull { it.isNotBlank() }?.take(160) ?: "脚本完成"
                } else {
                    "脚本失败：${result.error}".take(160)
                }
            }

            ShortcutActionType.Plugin -> runPluginCommand(binding.payload)
        }
    }

    fun openSide(next: Drawer) {
        when (next) {
            Drawer.Left -> session.shell.setFiles(!shell.filesOpen)
            Drawer.Right -> session.shell.setPanelOpen(!shell.panelOpen)
            Drawer.None -> session.shell.closeDrawers()
        }
    }

    // The innermost thing closes first: a query in the drawer box, then the drawer, then a tab.
    BackHandler(enabled = drawer != Drawer.None || tabs.isNotEmpty()) {
        when {
            drawer == Drawer.Left && filePage.openPath.value.isNotBlank() -> filePage.openPath.value = ""
            drawer != Drawer.None -> session.shell.closeDrawers()
            else -> requestClose(active ?: tabs.last())
        }
    }

    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                val activeTarget = active?.target
                val activeReading = activeTarget?.let { readingModes[it] }
                val activeLocked = activeTarget?.let { inputLockedModes[it] == true } == true
                // On a reader page the eye glyph means "page is reading"; the lock only applies
                // on the editor page. Tapping the pen on a reader page drops back to the editor
                // (and clears any lock), tapping the eye on the editor just locks input.
                val activeIsReaderPage = activeTarget != null &&
                    (activeReading ?: (viewOf(activeTarget) == FileView.Markdown))
                ShellTopBar(
                    projectName = session.profile.name,
                    drawer = drawer,
                    onMenu = { openSide(Drawer.Left) },
                    onPanel = { openSide(Drawer.Right) },
                    canUndo = canUndo && !activeLocked,
                    onUndo = { if (!activeLocked) activeEditor?.undo() },
                    canRedo = canRedo && !activeLocked,
                    onRedo = { if (!activeLocked) activeEditor?.redo() },
                    locked = activeLocked || activeIsReaderPage,
                    onModeTap = {
                        val target = activeTarget ?: return@ShellTopBar
                        if (activeIsReaderPage) {
                            readingModes[target] = false
                            inputLockedModes[target] = false
                        } else {
                            inputLockedModes[target] = !(inputLockedModes[target] == true)
                        }
                    },
                    onRun = { runActive() },
                )

                // A template with a runtime prepares it on first entry. The project stays usable;
                // this strip is the receipt, and the retry lives where the failure is.
                if (template?.runtime != null) {
                    AnimatedVisibility(
                        visible = RuntimeEnv.state is RuntimeEnv.State.Working ||
                            RuntimeEnv.state is RuntimeEnv.State.Failed,
                        enter = fadeIn(quickFade) + expandVertically(),
                        exit = fadeOut(quickFade) + shrinkVertically(),
                    ) {
                        EnvironmentBanner(
                            state = RuntimeEnv.state,
                            onRetry = { scope.launch { RuntimeEnv.ensure(context) } },
                        )
                    }
                }

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    Column(Modifier.fillMaxSize()) {
                        if (tabs.isNotEmpty()) {
                            TabStrip(
                                tabs,
                                active,
                                onSelect = { session.shell.activate(it.kindId, it.target) },
                                onClose = ::requestClose,
                                onLongPress = { menuFor = it },
                                isDirty = { tab -> tab.kindId == BuiltIns.EDITOR && openFiles.isDirty(tab.target) },
                            )
                        }
                        // The body crossfades between tabs: a tab switch is a change of what the
                        // reader is looking at, and a hard cut reads as the app having dropped work.
                        AnimatedContent(
                            targetState = active,
                            transitionSpec = {
                                val from = tabs.indexOf(initialState)
                                val to = tabs.indexOf(targetState)
                                val direction = when {
                                    from < 0 || to < 0 || from == to -> 0
                                    to > from -> 1
                                    else -> -1
                                }
                                (
                                    fadeIn(tween(160)) +
                                        slideInHorizontally(tween(210)) { if (direction == 0) 0 else direction * it / 10 }
                                    ) togetherWith (
                                    fadeOut(tween(120)) +
                                        slideOutHorizontally(tween(170)) { if (direction == 0) 0 else -direction * it / 12 }
                                    )
                            },
                            label = "tabBody",
                        ) { current ->
                            if (current == null) {
                                EmptyShellState(
                                    onOpenFiles = { session.shell.setFiles(true) },
                                )
                            } else {
                                val kind = tabKinds.byId(current.kindId)
                                when (current.kindId) {
                                    BuiltIns.EDITOR -> if (current.target.startsWith("ext:")) {
                                        ExternalTextTab(
                                            current.target.removePrefix("ext:"),
                                            allowEdit = EditorSettings.allowExternalEdit,
                                        )
                                    } else FileTab(
                                        current.target, workspace, openFiles,
                                        modifier = Modifier.fillMaxSize(),
                                        initialCaret = remember(current.target) { carets[current.target] },
                                        onCaret = { offset ->
                                            carets[current.target] = offset
                                            caretTick++
                                        },
                                        jumpCaret = jumpTargets[current.target],
                                        onJumpConsumed = { jumpTargets.remove(current.target) },
                                        onQuickOpen = { openSearchBox() },
                                        onGoToLine = { openSearchBox() },
                                        reading = readingModes[current.target],
                                        onReadingChange = { readingModes[current.target] = it },
                                        inputLocked = inputLockedModes[current.target] == true,
                                        languages = languageKinds,
                                        lsp = lspHost,
                                        diagnostics = lspHost?.diagnosticsFor(current.target).orEmpty(),
                                        commandForKey = { event -> chordOf(event)?.let(commandByChord::get) },
                                        onCommand = ::runPluginCommand,
                                        shortcuts = ShortcutRegistry.bindings,
                                        onShortcutAction = ::runShortcutAction,
                                    )
                                    BuiltIns.WEB -> WebTab(current.target)
                                    BuiltIns.URL_TEXT -> UrlTextTab(current.target)
                                    BuiltIns.IMAGE, BuiltIns.VIDEO, BuiltIns.AUDIO -> MediaTab(
                                        if (current.target.startsWith("/")) java.io.File(current.target)
                                        else workspace.file(current.target),
                                        current.kindId,
                                    )
                                    BuiltIns.CONSOLE -> ConsoleTab(workspace, current.target)
                                else -> PluginTabPage(kind, current.target, workspace, installed.manifests)
                            }
                        }
                    }
                }
            }
            }

            // A plugin command's answer, where the eye already is. It is a notice, not a panel:
            // the command's real output belongs to a view, and this is only "it ran / it failed".
            AnimatedVisibility(
                visible = commandNotice != null,
                enter = fadeIn(fade) + scaleIn(grow, initialScale = 0.88f) + slideInVertically(travel) { -it / 3 },
                exit = fadeOut(quickFade) + scaleOut(quickFade, targetScale = 0.94f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = Ui.xl, start = Ui.m, end = Ui.m),
            ) {
                val text = commandNotice ?: return@AnimatedVisibility
                Surface(
                    color = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                    shape = RoundedCornerShape(Ui.m),
                    shadowElevation = 4.dp,
                ) {
                    Text(
                        text,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = Ui.m, vertical = Ui.xs),
                    )
                }
            }

            // The scrim fades in and out; a shadow that snaps on is the tap landing twice.
            AnimatedVisibility(
                visible = drawer != Drawer.None,
                enter = fadeIn(quickFade),
                exit = fadeOut(quickFade),
                modifier = Modifier.matchParentSize(),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(scrimAlpha())
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { session.shell.closeDrawers() },
                        ),
                )
            }

            AnimatedVisibility(
                visible = drawer == Drawer.Left,
                enter = slideInHorizontally(travel) { -it } + fadeIn(fade),
                exit = slideOutHorizontally(quickTravel) { -it } + fadeOut(quickFade),
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding(),
            ) {
                WorkspaceDrawer(
                    projectName = session.profile.name,
                    workspace = workspace,
                    state = filePage,
                    openFiles = openFiles,
                    tabKinds = tabKinds,
                    onBack = onBack,
                    onOpenTab = ::openTab,
                    onJumpToHit = { hit ->
                        jumpTargets[hit.path] = hit.offset
                        openTab(Tab.file(hit.path))
                    },
                    onGoToLine = { line ->
                        val tab = active?.takeIf { it.kindId == BuiltIns.EDITOR }
                        val controller = tab?.let { openFiles.of(it.target)?.controller }
                        if (controller != null) {
                            val document = controller.document
                            controller.setCaret(document.startOf((line - 1).coerceIn(0, document.lineCount - 1)))
                        }
                    },
                )
            }

            AnimatedVisibility(
                visible = drawer == Drawer.Right,
                enter = slideInHorizontally(travel) { it } + fadeIn(fade),
                exit = slideOutHorizontally(quickTravel) { it } + fadeOut(quickFade),
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding(),
            ) {
                ToolDrawer(
                    page = shell.panel,
                    entries = panelRegistry.all(),
                    workspace = workspace,
                    manifests = installed.manifests,
                    terminal = terminalHost,
                    repo = repoHost,
                    tasks = taskHost,
                    lsp = lspHost,
                    onSetPage = { session.shell.setPanel(it) },
                    onDismiss = { session.shell.closeDrawers() },
                )
            }

            // An external caller's action leaves a mark where it landed: a short primary wash
            // plus who did it, so a change that was not a finger is never mistaken for one.
            shell.origin?.let { origin ->
                RemoteOriginFlash(
                    origin = origin,
                    modifier = Modifier.matchParentSize(),
                    onDone = { session.shell.clearOrigin() },
                )
            }
        }
    }

    menuFor?.let { tab ->
        val index = tabs.indexOf(tab)
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(tab.label) },
            text = {
                Column {
                    Text("标签页是并列的工作对象；抽屉里的面板是全局单例。要切换就点一下，长按才会到这里。")
                    Row {
                        if (index > 0) {
                            TextButton(onClick = {
                                menuFor = null
                                session.shell.moveTab(index, -1)
                            }) { Text("左移") }
                        }
                        if (index in 0 until tabs.lastIndex) {
                            TextButton(onClick = {
                                menuFor = null
                                session.shell.moveTab(index, 1)
                            }) { Text("右移") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuFor = null; requestClose(tab) }) { Text("关闭此标签") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        menuFor = null
                        requestCloseOthers(tab)
                    }) { Text("关闭其他") }
                    TextButton(onClick = {
                        menuFor = null
                        requestCloseAll()
                    }) { Text("关闭全部") }
                }
            },
        )
    }

}

@Composable
private fun scrimAlpha(): Color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)

/**
 * The shell with nothing open is a place to start, not a void. Picking from the file drawer
 * is the way in, and its top box is also the search — one door, not two guesses.
 */
@Composable
private fun EmptyShellState(onOpenFiles: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val reveal = remember { Animatable(0f) }
    val motion = motionSpatial<Float>()
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, motion)
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(Ui.xl)
            .graphicsLayer {
                alpha = reveal.value
                translationY = (1f - reveal.value) * 36f
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.FolderOpen,
            contentDescription = null,
            tint = scheme.primary.copy(alpha = 0.55f),
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(Ui.m))
        Text(
            "还没有打开的文件",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(Ui.xs))
        Text(
            "从文件抽屉里挑一个，或在抽屉顶部直接搜索。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Ui.l))
        Row(horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
            FilledTonalButton(onClick = onOpenFiles) { Text("浏览文件") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EnvironmentBanner(state: RuntimeEnv.State, onRetry: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val failed = state is RuntimeEnv.State.Failed
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.m, vertical = Ui.xs),
        shape = RoundedCornerShape(Ui.m),
        color = if (failed) scheme.errorContainer else scheme.secondaryContainer,
        contentColor = if (failed) scheme.onErrorContainer else scheme.onSecondaryContainer,
    ) {
        Row(
            Modifier.padding(horizontal = Ui.m, vertical = Ui.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui.s),
        ) {
            if (failed) {
                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
            } else {
                LoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    color = if (failed) scheme.onErrorContainer else scheme.primary,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (failed) "运行环境没准备好" else "正在准备运行环境",
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    when (val shown = state) {
                        is RuntimeEnv.State.Working -> "首次进入，正在准备 Python · 已解出 ${shown.count} 项"
                        is RuntimeEnv.State.Failed -> shown.message
                        else -> "准备完成后会自动进入"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (failed) {
                TextButton(onClick = onRetry) { Text("重试") }
            }
        }
    }
}

@Composable
private fun ShellTopBar(
    projectName: String,
    drawer: Drawer,
    onMenu: () -> Unit,
    onPanel: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    canRedo: Boolean,
    onRedo: () -> Unit,
    locked: Boolean,
    onModeTap: () -> Unit,
    onRun: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val menuTint by animateColorAsState(
        if (drawer == Drawer.Left) scheme.primary else scheme.onSurface,
        motionFast<Color>(),
        label = "menuTint",
    )
    val panelTint by animateColorAsState(
        if (drawer == Drawer.Right) scheme.primary else scheme.onSurface,
        motionFast<Color>(),
        label = "panelTint",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .background(scheme.surface)
            .statusBarsPadding()
            .padding(start = Ui.xs, end = Ui.xs, top = Ui.xs, bottom = Ui.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        TopBarButton(onClick = onMenu, description = "文件树") {
            Icon(Icons.Default.Menu, contentDescription = "文件树", tint = menuTint)
        }
        Text(
            projectName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = Ui.s),
        )
        // Undo/redo/mode/run live in the top bar: they are file verbs, and the bar is where
        // the reader's eye already is. Writes autosave, so there is no save button any more;
        // the pen/eye pair says which mode the open file is in instead.
        TopBarButton(onClick = onUndo, enabled = canUndo, description = "撤销") {
            Icon(
                Icons.Default.Undo,
                contentDescription = "撤销",
                tint = if (canUndo) scheme.onSurface else scheme.onSurface.copy(alpha = 0.35f),
            )
        }
        TopBarButton(onClick = onRedo, enabled = canRedo, description = "重做") {
            Icon(
                Icons.Default.Redo,
                contentDescription = "重做",
                tint = if (canRedo) scheme.onSurface else scheme.onSurface.copy(alpha = 0.35f),
            )
        }
        ModeButton(locked = locked, onModeTap = onModeTap)
        TopBarButton(onClick = onRun, description = "运行") {
            Icon(Icons.Default.PlayArrow, contentDescription = "运行", tint = scheme.onSurface)
        }
        TopBarButton(onClick = onPanel, description = "面板") {
            Icon(Icons.Default.List, contentDescription = "面板", tint = panelTint)
        }
    }
}

/** A round top-bar button: one circular plate, one glyph, no caption under it. */
@Composable
private fun TopBarButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    description: String,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = scheme.onSurface,
        modifier = Modifier.size(40.dp).semantics { contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/**
 * Pen = input open, eye = input locked. The top bar never swaps pages: on the editor page
 * the eye only locks the IME and writes; on a markdown reader page it shows the eye because
 * the page is already reading, and its tap drops back to the editor (handled by the caller).
 * No file open shows the pen — editing is where a caret-less file starts.
 */
@Composable
private fun ModeButton(locked: Boolean, onModeTap: () -> Unit) {
    TopBarButton(
        onClick = onModeTap,
        description = if (locked) "已锁定输入，点一下解锁编辑" else "编辑模式，点一下锁定输入",
    ) {
        if (locked) {
            ReadGlyph(tint = MaterialTheme.colorScheme.onSurface)
        } else {
            Icon(
                Icons.Default.Edit,
                contentDescription = "编辑模式",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabStrip(
    tabs: List<Tab>,
    active: Tab?,
    onSelect: (Tab) -> Unit,
    onClose: (Tab) -> Unit,
    onLongPress: (Tab) -> Unit,
    isDirty: (Tab) -> Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    LazyRow(
        Modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainerLow),
    ) {
        items(tabs, key = { "${it.kindId}:${it.target}" }) { tab ->
            val selected = tab == active
            val interaction = remember(tab.kindId, tab.target) { MutableInteractionSource() }
            val content by animateColorAsState(
                if (selected) scheme.primary else scheme.onSurfaceVariant,
                motionFast<Color>(),
                label = "tabContent",
            )
            val background by animateColorAsState(
                if (selected) scheme.surfaceContainerHigh else Color.Transparent,
                motionFast<Color>(),
                label = "tabBackground",
            )
            Row(
                Modifier
                    .animateItem()
                    .background(background)
                    .clip(RoundedCornerShape(topEnd = Ui.m, bottomEnd = Ui.m))
                    .pressBounce(interaction, pressedScale = 0.94f)
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = ripple(),
                        onClick = { onSelect(tab) },
                        onLongClick = { onLongPress(tab) },
                    )
                    .padding(start = Ui.m, end = Ui.s, top = Ui.s, bottom = Ui.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ui.xs),
            ) {
                DocumentGlyph(tint = content)
                // The same claim the tree row makes about the same file, in the same glyph.
                Text(
                    if (isDirty(tab)) "*${tab.label}" else tab.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    Icons.Default.Close,
                    contentDescription = "关闭 ${tab.label}",
                    tint = if (selected) content else scheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(15.dp).clip(CircleShape).clickable { onClose(tab) },
                )
            }
        }
    }
}

/**
 * The visual receipt for an action that did not come from a finger. A wash on the frame names the
 * window, and the badge names the caller: "something happened" is not enough when the point is
 * knowing who did it.
 */
@Composable
private fun RemoteOriginFlash(origin: RemoteOrigin, modifier: Modifier = Modifier, onDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val glow = remember(origin) { Animatable(1f) }
    LaunchedEffect(origin) {
        glow.animateTo(0f, androidx.compose.animation.core.tween(1500))
        onDone()
    }
    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .border(3.dp, scheme.primary.copy(alpha = glow.value * 0.75f)),
        )
        Surface(
            color = scheme.primary,
            contentColor = scheme.onPrimary,
            shape = RoundedCornerShape(Ui.l),
            shadowElevation = 8.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = Ui.xl, start = Ui.m, end = Ui.m),
        ) {
            Text(
                "来自 ${origin.client} · ${origin.target}",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = Ui.m, vertical = Ui.s),
            )
        }
    }
}
