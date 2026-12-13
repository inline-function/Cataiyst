package com.cataiyst.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cataiyst.plugin.BuiltIns
import androidx.compose.runtime.DisposableEffect
import com.cataiyst.editor.action.CaretUnit
import com.cataiyst.editor.action.EditorAction
import com.cataiyst.editor.action.EditorActionHost
import com.cataiyst.editor.state.EditorEvent
import com.cataiyst.plugin.TabKindRegistry
import com.cataiyst.editor.highlight.CompositeSpanSource
import com.cataiyst.editor.highlight.FindHighlightSource
import com.cataiyst.editor.highlight.SpanSource
import com.cataiyst.editor.search.FindMatches
import com.cataiyst.editor.search.FindQuery
import com.cataiyst.editor.search.FindReplace
import com.cataiyst.editor.render.EditorSurface
import com.cataiyst.editor.structure.defaultBlockSource
import com.cataiyst.editor.ui.rememberSelectionActions
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The file page is a listing of a real directory, so it can answer the two questions a file
 * manager is for: what is here, and what do I do with it.
 *
 * It deliberately does not show what the log claims. A task's `owns` pattern is still what the
 * gate checks a write against, and it is still the name printed beside a file — but the rows come
 * off the disk, because a page that lists a glob is describing a permission, not a file.
 */

/** One visible line of the tree. Only what [flatten] can see is ever selectable. */
internal class FileRow(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val depth: Int,
    val open: Boolean,
    val sizeBytes: Long,
)

private sealed interface FileAction {
    data object Delete : FileAction
    data object Rename : FileAction
    data object Copy : FileAction
    data object Cut : FileAction
    data object Paste : FileAction
    data object NewFolder : FileAction
    data object NewFile : FileAction
    data object CopyPath : FileAction
}

internal sealed interface FileDialog {
    /** One entry on its own, or the whole selection when [paths] carries more than one. */
    data class Operations(val paths: List<String>) : FileDialog

    data class Rename(val path: String, val current: String) : FileDialog

    data class Create(val dir: String, val asDir: Boolean) : FileDialog
}

/** A cut is a copy that promises to remove the source, so it has to outlive the dialog that made it. */
internal sealed interface Clip {
    data object None : Clip

    data class Copied(val paths: List<String>) : Clip

    data class Moved(val paths: List<String>) : Clip
}

/**
 * The drawer's whole subtree leaves the composition when it closes, so anything remembered inside it
 * is forgotten with it — and a file manager that collapses every directory each time you peek at it
 * is not one you can hold a place in. The page's state therefore belongs to the shell.
 */
internal class FilePageState {
    val expanded = mutableStateOf(emptySet<String>())
    val multi = mutableStateOf(false)
    val picked = mutableStateOf(emptySet<String>())
    val clip = mutableStateOf<Clip>(Clip.None)
    val dialog = mutableStateOf<FileDialog?>(null)
    val notice = mutableStateOf<String?>(null)
    val revision = mutableStateOf(0)
    val rows = mutableStateOf<List<FileRow>>(emptyList())

    /** The path/address box at the top: text survives closing the drawer, like the rest of it. */
    val openPath = mutableStateOf("")

    /** Content-search hits for the current box text, debounced by the shell. */
    val searchHits = mutableStateOf<List<SearchHit>>(emptyList())

    /** Every openable path in the workspace, read once and filtered in place. */
    val projectFiles = mutableStateOf<List<String>>(emptyList())

    val searching = mutableStateOf(false)

    /**
     * Bumped by whichever entry point wants the box focused next (a shortcut, say). The drawer
     * watches it because the field itself only exists while the drawer is composed.
     */
    val focusBox = mutableStateOf(0)
}

@Composable
internal fun WorkspaceDrawer(
    projectName: String,
    workspace: Workspace,
    state: FilePageState,
    openFiles: OpenFiles,
    tabKinds: TabKindRegistry,
    onBack: () -> Unit,
    onOpenTab: (Tab) -> Unit,
    onJumpToHit: (SearchHit) -> Unit = {},
    onGoToLine: (Int) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var expanded by state.expanded
    var multi by state.multi
    var picked by state.picked
    var clip by state.clip
    var dialog by state.dialog
    // A path whose opener is being chosen; null when no chooser is open.
    var openAs by remember { mutableStateOf<String?>(null) }
    var notice by state.notice
    var revision by state.revision
    var rows by state.rows
    var openPath by state.openPath
    var searchHits by state.searchHits
    var projectFiles by state.projectFiles
    var searching by state.searching
    // The opening the user still has to choose between (text vs page, edit vs run, …).
    var choice by remember { mutableStateOf<OpenTarget?>(null) }
    val boxFocus = remember { FocusRequester() }
    val boxKeyboard = LocalSoftwareKeyboardController.current
    val boxFocusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // An entry point (a shortcut) asks for the box by bumping this counter; the drawer is the
    // only place the field exists, so the handoff to the IME happens here. The hide-then-show
    // dance is the one SearchSheet made: the editor may still own the IME's input connection.
    LaunchedEffect(state.focusBox.value) {
        if (state.focusBox.value == 0) return@LaunchedEffect
        boxKeyboard?.hide()
        boxFocusManager.clearFocus(force = true)
        delay(120)
        boxFocus.requestFocus()
        boxKeyboard?.show()
    }
    // One box, four questions: an exact open, a line number, which file, where the text is.
    // classifyOpen is I/O, so the exact-open row only answers for a web address or a path
    // that exists on disk — anything else falls through to the file and content lists.
    val exactOpen = remember(openPath) {
        if (isWebUrl(openPath) || File(workspace.root, openPath.trim()).exists() ||
            File(openPath.trim()).isAbsolute && File(openPath.trim()).exists()
        ) {
            classifyOpen(openPath, workspace)
        } else {
            null
        }
    }
    val lineNumber = openPath.trim().toIntOrNull()?.takeIf { it > 0 }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { workspace.seedIfEmpty() }
        revision++
    }
    LaunchedEffect(workspace, revision, expanded, projectName) {
        rows = flatten(workspace, expanded, projectName)
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(2800)
            notice = null
        }
    }

    val staged = when (val current = clip) {
        is Clip.Copied -> current.paths
        is Clip.Moved -> current.paths
        Clip.None -> emptyList()
    }

    fun openInTab(target: OpenTarget) {
        when (target) {
            is OpenTarget.Editor -> onOpenTab(Tab(BuiltIns.EDITOR, target.target, target.label))
            is OpenTarget.Web -> onOpenTab(Tab(BuiltIns.WEB, target.url, target.label))
            is OpenTarget.UrlText -> onOpenTab(Tab(BuiltIns.URL_TEXT, target.url, target.label))
            is OpenTarget.Media -> onOpenTab(Tab(target.kindId, target.file.absolutePath, target.label))
            is OpenTarget.Console -> onOpenTab(Tab(BuiltIns.CONSOLE, target.relativePath, target.label))
            is OpenTarget.Message -> notice = target.label
            else -> choice = target
        }
    }

    fun requestOpen(raw: String) {
        val target = classifyOpen(raw, workspace)
        openInTab(target)
        if (target !is OpenTarget.Message &&
            target !is OpenTarget.HtmlChoice &&
            target !is OpenTarget.ScriptChoice &&
            target !is OpenTarget.Unknown
        ) {
            openPath = ""
        }
    }

    /** A file-result tap opens the file the way a tree tap would, then clears the query. */
    fun openTabFile(path: String) {
        val name = path.substringAfterLast('/')
        val mediaKind = mediaKindFor(path)
        when {
            mediaKind != null -> onOpenTab(Tab(mediaKind, workspace.file(path).absolutePath, name))
            isHtmlPath(path) -> choice = OpenTarget.HtmlChoice(
                label = name, url = null,
                fileTarget = workspace.file(path).absolutePath, external = false,
            )
            path.endsWith(".js", true) || path.endsWith(".mjs", true) ||
                path.endsWith(".sh", true) || path.endsWith(".bash", true) -> choice = OpenTarget.ScriptChoice(
                label = name, editorTarget = path, consolePath = path, external = false,
            )
            else -> onOpenTab(Tab.file(path))
        }
        if (choice == null) openPath = ""
    }

    fun editorTargetFor(absolute: String, external: Boolean): String {
        if (external) return "ext:$absolute"
        val root = workspace.root
        return runCatching { File(absolute).relativeTo(root).path.replace(File.separatorChar, '/') }
            .getOrDefault(File(absolute).name)
    }

    /** Every mutation runs off the main thread and reports the words the footer then shows. */
    fun act(block: suspend () -> Outcome) {
        scope.launch {
            notice = withContext(Dispatchers.IO) { block() }.message
            revision++
        }
    }

    fun forget(paths: Set<String>) {
        picked = picked - paths
        expanded = expanded - paths
        if (staged.any { it in paths }) clip = Clip.None
    }

    fun perform(action: FileAction, paths: List<String>) {
        dialog = null
        val lone = paths.singleOrNull()?.let { path -> rows.firstOrNull { it.path == path } }
        // A directory is pasted into; a file is pasted beside, which is what a file manager does.
        val into = when {
            lone?.isDir == true -> lone.path
            lone != null -> parentOf(lone.path)
            else -> ""
        }
        when (action) {
            FileAction.Delete -> {
                forget(paths.toSet())
                act { workspace.delete(paths) }
            }

            FileAction.Copy -> {
                clip = Clip.Copied(paths)
                notice = "已暂存 ${paths.size} 项待复制。"
            }

            FileAction.Cut -> {
                clip = Clip.Moved(paths)
                notice = "已暂存 ${paths.size} 项待移动。"
            }

            FileAction.Rename -> paths.singleOrNull()?.let {
                dialog = FileDialog.Rename(it, it.substringAfterLast('/'))
            }

            FileAction.CopyPath -> paths.singleOrNull()?.let { path ->
                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("path", path))
                notice = "已复制路径：$path"
            }

            FileAction.Paste -> {
                val pending = clip
                clip = Clip.None
                act {
                    when (pending) {
                        is Clip.Copied -> workspace.copyTo(pending.paths, into)
                        is Clip.Moved -> workspace.moveTo(pending.paths, into)
                        Clip.None -> Outcome.Failed("剪贴板是空的。")
                    }
                }
            }

            FileAction.NewFolder -> dialog = FileDialog.Create(into, asDir = true)
            FileAction.NewFile -> dialog = FileDialog.Create(into, asDir = false)
        }
    }

    Surface(
        modifier = Modifier.fillMaxHeight().fillMaxWidth(0.86f),
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(topEnd = Ui.xl, bottomEnd = Ui.xl),
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.padding(start = Ui.xs, end = Ui.s, top = Ui.m, bottom = Ui.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Default.ArrowBack,
                        contentDescription = "返回主页",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(Ui.xs))
                CompactSearchField(
                    value = openPath,
                    onValueChange = { openPath = it },
                    focusRequester = boxFocus,
                    onImeAction = {
                        when {
                            exactOpen != null -> requestOpen(openPath)
                            lineNumber != null -> onGoToLine(lineNumber)
                            else -> projectFiles
                                .firstOrNull { it.contains(openPath, ignoreCase = true) }
                                ?.let(::openTabFile)
                        }
                    },
                    modifier = Modifier.weight(1f).padding(end = Ui.s),
                )
                if (openPath.isBlank()) {
                    // No leading glyph: the chip's job is the word inside it, and a fused "+" read
                    // as "add" next to a path box.
                    FilterChip(
                        selected = multi,
                        onClick = {
                            multi = !multi
                            if (!multi) picked = emptySet()
                        },
                        label = { Text("多选") },
                    )
                } else {
                    TextButton(onClick = { requestOpen(openPath) }) { Text("打开") }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))

            if (openPath.isBlank()) LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = Ui.s, bottom = Ui.l),
            ) {
                items(rows, key = { it.path }) { row ->
                    FileRowLine(
                        row = row,
                        owners = emptyList(),
                        multi = multi,
                        picked = row.path in picked,
                        staged = row.path in staged,
                        dirty = openFiles.isDirty(row.path),
                        modifier = Modifier.animateItem(),
                        onClick = {
                            val mediaKind = mediaKindFor(row.path)
                            when {
                                multi -> picked = if (row.path in picked) picked - row.path else picked + row.path
                                // The root is always open; tapping it only targets it for an action.
                                row.path.isEmpty() -> Unit
                                row.isDir -> expanded = if (row.open) expanded - row.path else expanded + row.path
                                // Media opens in its own in-app tab, never the system player.
                                mediaKind != null ->
                                    onOpenTab(Tab(mediaKind, workspace.file(row.path).absolutePath, row.name))
                                // HTML asks which in-app view this time: editor or web tab.
                                row.path.endsWith(".html", true) || row.path.endsWith(".htm", true) ->
                                    choice = OpenTarget.HtmlChoice(
                                        label = row.name,
                                        url = null,
                                        fileTarget = workspace.file(row.path).absolutePath,
                                        external = false,
                                    )
                                // A script has two honest openings too: edit it, or run it.
                                row.path.endsWith(".js", true) || row.path.endsWith(".mjs", true) ||
                                    row.path.endsWith(".sh", true) || row.path.endsWith(".bash", true) ->
                                    choice = OpenTarget.ScriptChoice(
                                        label = row.name,
                                        editorTarget = row.path,
                                        consolePath = row.path,
                                        external = false,
                                    )
                                else -> {
                                    // Markdown opens straight into its reader, with the 编辑 segment
                                    // in the corner as the switch. Asking which view first turns a
                                    // one-step open into a question whose answer is already the
                                    // default.
                                    if (viewOf(row.path) == FileView.Markdown) {
                                        onOpenTab(Tab.file(row.path))
                                    } else if (tabKinds.forTarget(row.path).size > 1) {
                                        openAs = row.path
                                    } else {
                                        onOpenTab(Tab.file(row.path))
                                    }
                                }
                            }
                        },
                        // A long press on something already picked asks to act on the whole
                        // selection; on something not picked it only asks to pick it.
                        onLongClick = {
                            when {
                                multi && row.path in picked -> dialog = FileDialog.Operations(picked.toList())
                                multi -> picked = picked + row.path
                                else -> dialog = FileDialog.Operations(listOf(row.path))
                            }
                        },
                    )
                }
                if (rows.none { it.path.isNotEmpty() }) {
                    item {
                        Text(
                            "工作区是空的。长按根目录，或用标题栏的图标新建一个目录或文件。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Ui.l, vertical = Ui.m),
                        )
                    }
                }
            } else DrawerSearchResults(
                query = openPath,
                exactOpen = exactOpen,
                lineNumber = lineNumber,
                files = projectFiles,
                hits = searchHits,
                busy = searching,
                onOpenExact = { requestOpen(openPath) },
                onGoToLine = { number -> onGoToLine(number); openPath = "" },
                onPickFile = ::openTabFile,
                onPickHit = { hit -> onJumpToHit(hit); openPath = "" },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )

            HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Ui.m, vertical = Ui.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val current = clip
                Text(
                    notice ?: when (current) {
                        is Clip.Copied -> "剪贴板 · 复制 ${current.paths.size} 项"
                        is Clip.Moved -> "剪贴板 · 剪切 ${current.paths.size} 项"
                        Clip.None -> "${rows.count { !it.isDir }} 个文件 · ${rows.count { it.isDir && it.path.isNotEmpty() }} 个目录"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (notice != null) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (multi && picked.isNotEmpty()) {
                    TextButton(onClick = { picked = emptySet() }) { Text("清空") }
                    TextButton(
                        onClick = {
                            picked.filter { it.isNotEmpty() }.forEach { path ->
                                onOpenTab(Tab.file(path))
                            }
                            picked = emptySet()
                            multi = false
                        },
                    ) { Text("打开标签") }
                }
            }
        }
    }

    openAs?.let { path ->
        val kinds = tabKinds.forTarget(path)
        OpenChoiceSheet(
            title = path.substringAfterLast('/'),
            subtitle = if ('/' in path) path else "选择打开方式",
            options = kinds.map { kind -> tabKindIcon(kind.id) to kind.title },
            onPick = { index ->
                kinds.getOrNull(index)?.let { kind ->
                    openAs = null
                    onOpenTab(Tab(kind.id, path, path.substringAfterLast('/')))
                }
            },
            onDismiss = { openAs = null },
        )
    }

    when (val current = dialog) {
        is FileDialog.Operations -> {
            val targets = current.paths
            val lone = targets.singleOrNull()?.let { path -> rows.firstOrNull { it.path == path } }
            val atRoot = targets.any { it.isEmpty() }
            val actions = buildList {
                // The workspace root is a container, not an entry: it can be opened up with
                // creations and a paste, and nothing else. Delete/move/rename would aim at the
                // project itself, and "copy the root" would mean copying a tree into itself.
                if (atRoot) {
                    if (clip !is Clip.None) add(FileAction.Paste to "粘贴到这里")
                    add(FileAction.NewFolder to "新建目录")
                    add(FileAction.NewFile to "新建文件")
                } else {
                    val many = if (targets.size > 1) " ${targets.size} 项" else ""
                    if (targets.size == 1) add(FileAction.Rename to "重命名")
                    add(FileAction.Copy to "复制$many")
                    add(FileAction.Cut to "剪切$many")
                    // A path is often what you want to paste into a terminal or an address box,
                    // and it is the one "copy" that does not need a destination.
                    if (targets.size == 1 && lone?.isDir == false) add(FileAction.CopyPath to "复制路径")
                    // Pasting and creating need exactly one directory to land in, so a batch never
                    // offers them: two targets would mean two different answers to one request.
                    if (lone?.isDir == true) {
                        if (clip !is Clip.None) add(FileAction.Paste to "粘贴到这里")
                        add(FileAction.NewFolder to "新建目录")
                        add(FileAction.NewFile to "新建文件")
                    }
                    // Destructive last, so the one row that cannot be undone is not the first thing
                    // a thumb lands on when the sheet is still settling.
                    add(FileAction.Delete to "删除$many")
                }
            }
            val rootLabel = rows.firstOrNull { it.path.isEmpty() }?.name ?: "工作区根目录"
            FileActionDialog(
                title = when {
                    atRoot -> rootLabel
                    targets.size == 1 -> targets.first().substringAfterLast('/')
                    else -> "${targets.size} 项"
                },
                subtitle = if (atRoot) "工作区根目录" else parentOf(targets.first()).ifEmpty { "工作区根目录" },
                isDir = atRoot || lone?.isDir == true,
                actions = actions,
                onDismiss = { dialog = null },
                onAction = { action -> perform(action, targets) },
            )
        }

        is FileDialog.Rename -> FileNameDialog(
            title = "重命名",
            hint = "新的名称",
            initial = current.current,
            onDismiss = { dialog = null },
            onConfirm = { name ->
                val path = current.path
                dialog = null
                act { workspace.rename(path, name) }
            },
        )

        is FileDialog.Create -> FileNameDialog(
            title = if (current.asDir) "新建目录" else "新建文件",
            hint = if (current.asDir) "目录名" else "文件名，含扩展名",
            initial = "",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                val dir = current.dir
                val asDir = current.asDir
                dialog = null
                if (dir.isNotEmpty()) expanded = expanded + dir
                act { if (asDir) workspace.createDir(dir, name) else workspace.createFile(dir, name) }
            },
        )

        null -> Unit
    }

    choice?.let { pending ->
        when (pending) {
            is OpenTarget.HtmlChoice -> AlertDialog(
                onDismissRequest = { choice = null },
                title = { Text("打开 ${pending.label}") },
                text = {
                    Text(
                        if (pending.url != null) "把地址抓成文本，还是用网页视图打开？"
                        else "把文件当文本标签打开，还是用网页视图打开？",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        choice = null
                        openPath = ""
                        if (pending.url != null) {
                            onOpenTab(Tab(BuiltIns.URL_TEXT, pending.url, pending.label))
                        } else {
                            val absolute = pending.fileTarget.orEmpty()
                            onOpenTab(
                                Tab(
                                    BuiltIns.EDITOR,
                                    editorTargetFor(absolute, pending.external),
                                    pending.label,
                                ),
                            )
                        }
                    }) { Text("文本") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            choice = null
                            openPath = ""
                            val url = pending.url
                                ?: android.net.Uri.fromFile(File(pending.fileTarget.orEmpty())).toString()
                            onOpenTab(Tab(BuiltIns.WEB, url, pending.label))
                        }) { Text("网页") }
                        TextButton(onClick = { choice = null }) { Text("取消") }
                    }
                },
            )

            is OpenTarget.ScriptChoice -> AlertDialog(
                onDismissRequest = { choice = null },
                title = { Text("打开 ${pending.label}") },
                text = {
                    Text(
                        if (pending.external) "非工作区的脚本只能编辑；guest 只绑定当前工作区，不能在这里执行它。"
                        else "用编辑标签打开，还是在控制台里执行并在标签里看日志？",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        choice = null
                        openPath = ""
                        onOpenTab(Tab(BuiltIns.EDITOR, pending.editorTarget, pending.label))
                    }) { Text("编辑") }
                },
                dismissButton = {
                    Row {
                        if (pending.consolePath != null) {
                            TextButton(onClick = {
                                choice = null
                                openPath = ""
                                onOpenTab(Tab(BuiltIns.CONSOLE, pending.consolePath, pending.label))
                            }) { Text("执行") }
                        }
                        TextButton(onClick = { choice = null }) { Text("取消") }
                    }
                },
            )

            is OpenTarget.Unknown -> AlertDialog(
                onDismissRequest = { choice = null },
                title = { Text("打开 ${pending.label}") },
                text = { Text("不是文本，也不是已知的图片/视频/音频/脚本。仍然用编辑标签打开吗？") },
                confirmButton = {
                    TextButton(onClick = {
                        choice = null
                        openPath = ""
                        onOpenTab(Tab(BuiltIns.EDITOR, pending.target, pending.label))
                    }) { Text("用编辑打开") }
                },
                dismissButton = {
                    TextButton(onClick = { choice = null }) { Text("取消") }
                },
            )

            else -> Unit
        }
    }
}

/** Whether a picked path is a directory, answered from the listing rather than a fresh stat. */
private fun isWorkspaceDir(path: String, rows: List<FileRow>): Boolean =
    rows.firstOrNull { it.path == path }?.isDir == true

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRowLine(
    row: FileRow,
    owners: List<String>,
    multi: Boolean,
    picked: Boolean,
    staged: Boolean,
    dirty: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        targetValue = when {
            picked -> scheme.primaryContainer.copy(alpha = 0.5f)
            row.isDir && row.depth == 0 -> scheme.surfaceContainerHighest.copy(alpha = 0.45f)
            else -> Color.Transparent
        },
        animationSpec = motionFast(),
        label = "fileRowBackground",
    )
    Row(
        modifier
            .fillMaxWidth()
            // A cut entry stays where it is until the paste lands, but it should not read as
            // untouched.
            .alpha(if (staged) 0.55f else 1f)
            .clip(RoundedCornerShape(Ui.m))
            .background(background)
            .pressBounce(interaction, pressedScale = 0.985f)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(start = Ui.l + 14.dp * row.depth, end = Ui.s, top = Ui.xs, bottom = Ui.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ui.xs),
    ) {
        when {
            multi -> Pickbox(checked = picked, onToggle = onClick)
            // The root never folds, so it shows the folder without a chevron that would lie.
            row.isDir && row.path.isNotEmpty() -> {
                val rotation by animateFloatAsState(
                    targetValue = if (row.open) 0f else -90f,
                    animationSpec = motionSpatial(),
                    label = "fileChevron",
                )
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp).rotate(rotation),
                )
            }

            else -> Spacer(Modifier.width(16.dp))
        }
        if (row.isDir) {
            FolderGlyph(
                modifier = Modifier.size(19.dp, 15.dp),
                tint = if (row.depth == 0) scheme.primary else scheme.tertiary,
            )
        } else {
            FileTypeGlyph(
                path = row.path,
                tint = if (dirty) scheme.primary else when (fileIconKindFor(row.path)) {
                    FileIconKind.Code, FileIconKind.Web, FileIconKind.Data -> scheme.onSurface
                    FileIconKind.Markdown, FileIconKind.Image, FileIconKind.Video,
                    FileIconKind.Audio -> scheme.tertiary
                    else -> scheme.onSurfaceVariant
                },
            )
        }
        Text(
            // Same marker as the tab: a file listed here and open in a tab has to answer the
            // question the same way in both places, or one of them is decoration.
            if (dirty) "*${row.name}" else row.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!row.isDir) {
            Text(
                formatSize(row.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.width(52.dp),
            )
        }
        // Two owners on one file is Invariant-A in plain sight, so this is the column that carries
        // the error colour.
        if (owners.isNotEmpty()) {
            Text(
                owners.joinToString(" "),
                style = MaterialTheme.typography.labelSmall,
                color = if (owners.size > 1) scheme.error else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(88.dp),
            )
        }
    }
}

@Composable
private fun Pickbox(checked: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(20.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (checked) scheme.primary else Color.Transparent)
            .border(1.5.dp, if (checked) scheme.primary else scheme.outline, RoundedCornerShape(4.dp))
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(Icons.Default.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(15.dp))
        }
    }
}

/**
 * What the drawer's one box found, in four stacked sections. The box used to only open a
 * path, and the full-screen search sheet used to own the other three questions separately;
 * now the sections are ordered by how exact the answer is — an openable path first, then
 * files whose name matches, then where the text appears.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DrawerSearchResults(
    query: String,
    exactOpen: OpenTarget?,
    lineNumber: Int?,
    files: List<String>,
    hits: List<SearchHit>,
    busy: Boolean,
    onOpenExact: () -> Unit,
    onGoToLine: (Int) -> Unit,
    onPickFile: (String) -> Unit,
    onPickHit: (SearchHit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val visibleFiles = remember(query, files) {
        if (query.isBlank()) emptyList()
        else files.filter { it.contains(query, ignoreCase = true) }
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = Ui.s, bottom = Ui.l),
    ) {
        if (exactOpen != null) {
            item(key = "exact") {
                Surface(
                    color = scheme.primaryContainer.copy(alpha = 0.6f),
                    contentColor = scheme.onSurface,
                    shape = RoundedCornerShape(Ui.m),
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clickable(onClick = onOpenExact)
                        .padding(horizontal = Ui.m, vertical = Ui.s),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Ui.s),
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            "打开 ${exactOpen.label}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        if (lineNumber != null) {
            item(key = "line") {
                Surface(
                    color = scheme.surfaceContainerHighest.copy(alpha = 0.6f),
                    contentColor = scheme.onSurface,
                    shape = RoundedCornerShape(Ui.m),
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clickable { onGoToLine(lineNumber) }
                        .padding(horizontal = Ui.m, vertical = Ui.s),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Ui.s),
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            "跳到当前文件第 $lineNumber 行",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        if (visibleFiles.isNotEmpty()) {
            item(key = "files-header") {
                Text(
                    "${visibleFiles.size} 个文件",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.animateItem().padding(start = Ui.m, end = Ui.m).padding(top = Ui.s, bottom = Ui.xs),
                )
            }
            items(visibleFiles, key = { "file:$it" }) { path ->
                Surface(
                    color = scheme.surfaceContainerHighest.copy(alpha = 0.6f),
                    contentColor = scheme.onSurface,
                    shape = RoundedCornerShape(Ui.m),
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clickable { onPickFile(path) }
                        .padding(horizontal = Ui.m, vertical = Ui.xs),
                ) {
                    Text(
                        path,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = Ui.s, vertical = Ui.xs),
                    )
                }
            }
        }
        item(key = "content-header") {
            Row(
                modifier = Modifier.animateItem().padding(start = Ui.m, end = Ui.m).padding(top = Ui.s, bottom = Ui.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ui.xs),
            ) {
                if (busy) {
                    androidx.compose.material3.LoadingIndicator(modifier = Modifier.size(16.dp), color = scheme.primary)
                }
                Text(
                    when {
                        busy -> "搜索中…"
                        hits.isEmpty() -> "没有命中"
                        else -> "${hits.size} 处 · ${hits.map { it.path }.distinct().size} 个文件"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        hits.groupBy { it.path }.forEach { (path, fileHits) ->
            item(key = "header:$path") {
                Text(
                    path,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.animateItem().padding(start = Ui.m, end = Ui.m).padding(top = Ui.s, bottom = Ui.xs),
                )
            }
            items(fileHits, key = { "${it.path}:${it.offset}" }) { hit ->
                Surface(
                    color = scheme.surfaceContainerHighest.copy(alpha = 0.6f),
                    contentColor = scheme.onSurface,
                    shape = RoundedCornerShape(Ui.m),
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clickable { onPickHit(hit) }
                        .padding(horizontal = Ui.m, vertical = Ui.xs),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Ui.s),
                        modifier = Modifier.padding(horizontal = Ui.s, vertical = Ui.xs),
                    ) {
                        Surface(
                            color = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer,
                            shape = RoundedCornerShape(Ui.xs),
                            modifier = Modifier.size(22.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "${hit.line}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                )
                            }
                        }
                        Text(
                            hit.text,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The path box is a search field, not a form: 38dp tall, one line, and no outlined frame.
 * Material's OutlinedTextField reserves 56dp and floats a label into the border, which is more
 * ceremony than a box that mostly holds a path someone pasted.
 */
@Composable
private fun CompactSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, color = scheme.onSurface)
    Surface(
        color = scheme.surfaceContainerHighest.copy(alpha = 0.55f),
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(Ui.chip),
        modifier = modifier.height(38.dp),
    ) {
        Row(
            Modifier.fillMaxSize().padding(start = Ui.s, end = Ui.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(Ui.s))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        "搜索，或输入路径",
                        style = style.copy(color = scheme.onSurfaceVariant),
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = style,
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSearch = { onImeAction() },
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = value.isNotEmpty(),
                enter = fadeIn(motionFastEffects()) + scaleIn(motionFastEffects(), initialScale = 0.6f),
                exit = fadeOut(motionFastEffects()) + scaleOut(motionFastEffects(), targetScale = 0.6f),
            ) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "清空",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileActionDialog(
    title: String,
    subtitle: String,
    isDir: Boolean,
    actions: List<Pair<FileAction, String>>,
    onDismiss: () -> Unit,
    onAction: (FileAction) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(topStart = Ui.xl, topEnd = Ui.xl),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                width = 40.dp,
                color = scheme.onSurfaceVariant.copy(alpha = 0.35f),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = Ui.l, end = Ui.l, bottom = Ui.xl),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = Ui.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                    shape = RoundedCornerShape(Ui.m),
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (isDir) Icons.Outlined.Folder else Icons.Outlined.Description,
                            contentDescription = null,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
                Spacer(Modifier.width(Ui.m))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions.forEachIndexed { index, (action, label) ->
                val destructive = action == FileAction.Delete
                AnimatedVisibility(
                    visible = revealed,
                    enter = fadeIn(tween(delayMillis = index * 26, durationMillis = 180)) +
                        slideInVertically(tween(delayMillis = index * 26, durationMillis = 220)) { it / 3 },
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(Ui.m))
                            .background(
                                if (destructive) scheme.errorContainer.copy(alpha = 0.32f)
                                else Color.Transparent,
                            )
                            .clickable { onAction(action) }
                            .padding(horizontal = Ui.m, vertical = Ui.m),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            actionIcon(action),
                            contentDescription = null,
                            tint = if (destructive) scheme.error else scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(Ui.m))
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (destructive) scheme.error else scheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

private fun actionIcon(action: FileAction): ImageVector = when (action) {
    FileAction.Delete -> Icons.Outlined.DeleteOutline
    FileAction.Rename -> Icons.Outlined.DriveFileRenameOutline
    FileAction.Copy -> Icons.Outlined.ContentCopy
    FileAction.Cut -> Icons.Outlined.ContentCut
    FileAction.Paste -> Icons.Outlined.ContentPaste
    FileAction.NewFolder -> Icons.Outlined.CreateNewFolder
    FileAction.NewFile -> Icons.Outlined.NoteAdd
    FileAction.CopyPath -> Icons.Outlined.Link
}

private fun tabKindIcon(id: String): ImageVector = when (id) {
    BuiltIns.EDITOR -> Icons.Outlined.EditNote
    "markdown-preview" -> Icons.Outlined.Visibility
    BuiltIns.WEB -> Icons.Outlined.Language
    BuiltIns.CONSOLE -> Icons.Outlined.Terminal
    BuiltIns.URL_TEXT -> Icons.Outlined.Link
    BuiltIns.IMAGE -> Icons.Outlined.Image
    BuiltIns.VIDEO -> Icons.Outlined.Movie
    BuiltIns.AUDIO -> Icons.Outlined.MusicNote
    else -> Icons.Outlined.OpenInNew
}

/**
 * "Open this file as…" is a fork in the road, not a warning: the chooser is a sheet with one row
 * per reader, each carrying the glyph of what it will show. The old AlertDialog with bare text
 * buttons made every choice look like a dismissal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpenChoiceSheet(
    title: String,
    subtitle: String,
    options: List<Pair<ImageVector, String>>,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(topStart = Ui.xl, topEnd = Ui.xl),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                width = 40.dp,
                color = scheme.onSurfaceVariant.copy(alpha = 0.35f),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = Ui.l, end = Ui.l, bottom = Ui.xl),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = Ui.xs),
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = Ui.m),
            )
            options.forEachIndexed { index, (icon, label) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(Ui.m))
                        .clickable { onPick(index) }
                        .padding(horizontal = Ui.m, vertical = Ui.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                        shape = RoundedCornerShape(Ui.s),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(Ui.m))
                    Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FileNameDialog(
    title: String,
    hint: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember(title) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleSmall) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(hint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()) }, enabled = value.isNotBlank()) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * The tree is walked, not folded: a directory that is not open is not listed at all. That is also
 * why a selection cannot silently point at something deleted — the row is gone with it.
 */
private suspend fun flatten(
    workspace: Workspace,
    expanded: Set<String>,
    rootLabel: String,
): List<FileRow> =
    withContext(Dispatchers.IO) {
        val out = ArrayList<FileRow>()
        // The root is a row of its own: without it there is no way to long-press or multi-pick the
        // workspace itself, which is the only target for "create a file at the top".
        out += FileRow("", rootLabel, isDir = true, depth = 0, open = true, sizeBytes = 0)

        fun walk(dir: File, prefix: String, depth: Int) {
            workspace.list(dir).forEach { entry ->
                val path = if (prefix.isEmpty()) entry.name else "$prefix/${entry.name}"
                val open = entry.isDir && path in expanded
                out += FileRow(path, entry.name, entry.isDir, depth, open, entry.sizeBytes)
                if (open) walk(File(dir, entry.name), path, depth + 1)
            }
        }

        walk(workspace.root, "", 1)
        out
    }

private fun parentOf(path: String): String = path.substringBeforeLast('/', "")

/**
 * A workspace file opens on its reader, and the bar floating over the top-right corner of the
 * content decides whether you are looking at the document or typing into the buffer — and, while
 * the buffer has unsaved edits, offers the way to keep them or drop them.
 *
 * Reading is the default because opening a file from the tree is usually a question — *what does
 * this say* — and answering it should not put a keyboard on the screen. Markdown gets blocks,
 * everything else gets its lines; both draw the live buffer, so a saved file and a half-typed one
 * read the same way and the `*` on the tab is the only thing that says they differ.
 *
 * Nothing here names the file or counts its characters: the tab strip already says which file this
 * is, so a header row would only push the content down. The controls hang over the content instead,
 * and the buffer lives in [OpenFiles] rather than in state remembered here, so switching tabs does
 * not discard what was typed into it.
 */
@Composable
internal fun FileTab(
    path: String,
    workspace: Workspace,
    openFiles: OpenFiles,
    modifier: Modifier = Modifier,
    initialCaret: Int? = null,
    onCaret: (Int) -> Unit = {},
    jumpCaret: Int? = null,
    onJumpConsumed: () -> Unit = {},
    onQuickOpen: () -> Unit = {},
    onGoToLine: () -> Unit = {},
    reading: Boolean? = null,
    onReadingChange: (Boolean) -> Unit = {},
    // Top-bar eye: stay on the editor page, but never raise the IME and never write the buffer.
    // Only the markdown capsule (reading/onReadingChange) swaps reader and editor pages.
    inputLocked: Boolean = false,
    languages: LanguageRegistry = LanguageRegistry.Empty,
    lsp: LspHost? = null,
    diagnostics: List<Diagnostic> = emptyList(),
    commandForKey: (androidx.compose.ui.input.key.KeyEvent) -> String? = { null },
    onCommand: (String) -> Unit = {},
    shortcuts: List<ShortcutBinding> = emptyList(),
    onShortcutAction: (ShortcutBinding) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val markdown = viewOf(path) == FileView.Markdown
    var loaded by remember(path) { mutableStateOf(false) }
    // Only a document that reads differently from how it edits starts in the reader. Every other
    // file opens in the editor, where its caret belongs. The shell may own the mode so the top
    // bar's pen/eye can drive it; null keeps the local default above.
    var localReading by remember(path) { mutableStateOf(markdown) }
    var reading = reading ?: localReading
    fun setReading(value: Boolean) {
        localReading = value
        onReadingChange(value)
    }
    // Reading and editing are two views of one file, not two screens. Their scroll positions (and
    // the editor's pinch zoom) live here so the capsule switches views without sending either one
    // back to the top.
    val readerState = remember(path) { LazyListState() }
    val editorVertical = remember(path) { com.cataiyst.editor.render.EditorVScroll() }
    val editorZoom = rememberSaveable(path) { mutableStateOf(1f) }
    var activeModifiers by remember { mutableStateOf<Set<String>>(emptySet()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var findOpen by remember(path) { mutableStateOf(false) }
    var findQuery by remember(path) { mutableStateOf("") }
    var findReplace by remember(path) { mutableStateOf("") }
    var findCase by remember(path) { mutableStateOf(false) }
    var findRegex by remember(path) { mutableStateOf(false) }
    var findIndex by remember(path) { mutableStateOf(0) }

    // Locking drops the keyboard and any open find bar at once; unlocking does not reopen them.
    LaunchedEffect(inputLocked) {
        if (inputLocked) {
            findOpen = false
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }

    LaunchedEffect(path) {
        if (openFiles.of(path) == null) {
            withContext(Dispatchers.IO) { workspace.readText(path) }?.let { openFiles.open(path, it) }
        }
        openFiles.of(path)?.controller?.let { controller ->
            initialCaret?.let(controller::setCaret)
        }
        loaded = true
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(2800)
            notice = null
        }
    }

    val buffer = openFiles.of(path)
    val current = buffer?.controller

    // The language server sees the buffer that is actually on screen, including unsaved edits.
    // didOpen happens once per tab visit; edits arrive as full-text didChange after a short pause.
    LaunchedEffect(current, loaded) {
        if (loaded && current != null) lsp?.open(path, current.document.text())
    }
    val documentRevision = current?.document?.revision
    LaunchedEffect(documentRevision) {
        if (documentRevision != null && current != null) lsp?.change(path, current.document.text())
    }
    DisposableEffect(current) {
        onDispose { lsp?.close(path) }
    }

    // One save, reached from the chip and from Ctrl+S alike: the shortcut must not be a second
    // implementation with its own idea of what "saved" means.
    val saveNow: () -> Unit = {
        val target = buffer
        if (target != null && target.isDirty) {
            val saved = target.text()
            scope.launch {
                val outcome = withContext(Dispatchers.IO) { workspace.writeText(path, saved) }
                notice = outcome.message
                if (outcome is Outcome.Done) {
                    target.markSaved(saved)
                    if (markdown) setReading(true)
                }
            }
        }
    }

    // A search result asks for a specific spot, which is not the same thing as "where I left the
    // caret" — it wins once, then the session's own caret takes over again.
    LaunchedEffect(jumpCaret, loaded) {
        val target = jumpCaret ?: return@LaunchedEffect
        if (!loaded) return@LaunchedEffect
        current?.setCaret(target)
        onJumpConsumed()
    }
    // The session stores where the caret sat; every move reports it upward rather than this tab
    // writing to prefs, so the shell can debounce one save for however many tabs are open.
    DisposableEffect(current) {
        val listener: (EditorEvent) -> Unit = { event ->
            when (event) {
                is EditorEvent.CaretMoved -> onCaret(event.caret)
                // The debug sampler closes its interval on the next frame; a model's edit did not
                // come from a keystroke and must not be timed as one.
                is EditorEvent.TextChanged ->
                    if (event.source == com.cataiyst.editor.state.EditSource.User) DebugPerf.markKeystroke()
                is EditorEvent.CaretScrolled -> Unit
            }
        }
        current?.addListener(listener)
        onDispose { current?.removeListener(listener) }
    }
    val clipboardPort = rememberClipboardPort()
    val actions = remember(current, clipboardPort) {
        current?.let { EditorActionHost(it, clipboardPort) }
    }
    val shortcutByChord = remember(shortcuts) { shortcuts.associateBy { it.chord.id } }

    fun runShortcut(binding: ShortcutBinding) {
        val action = binding.payload
        val editorAction = when (action) {
            "undo" -> EditorAction.Undo
            "redo" -> EditorAction.Redo
            "selectAll" -> EditorAction.SelectAll
            "copy" -> EditorAction.Copy
            "cut" -> EditorAction.Cut
            "paste" -> EditorAction.Paste
            "duplicateLine" -> EditorAction.DuplicateLine
            "moveLineUp" -> EditorAction.MoveLine(up = true)
            "moveLineDown" -> EditorAction.MoveLine(up = false)
            else -> null
        }
        // Locked: read-only verbs (copy/select/caret) still work, everything that rewrites the
        // buffer — cut/paste/delete/indent/duplicate/move-line/undo/redo — is refused.
        if (inputLocked && editorAction != null &&
            editorAction !is EditorAction.Copy &&
            editorAction !is EditorAction.SelectAll &&
            editorAction !is EditorAction.MoveCaret
        ) return
        if (binding.type == ShortcutActionType.Ide) {
            when {
                editorAction != null && actions?.perform(editorAction) == true -> return
                action == "save" -> {
                    saveNow()
                    return
                }
                action == "find" -> {
                    setReading(false)
                    focusManager.clearFocus(force = true)
                    findOpen = true
                    return
                }
                action == "gotoLine" -> {
                    onGoToLine()
                    return
                }
                action == "quickOpen" -> {
                    onQuickOpen()
                    return
                }
            }
        }
        onShortcutAction(binding)
    }
    // [EditorDocument.revision] is snapshot state, so the text below is rebuilt only when the buffer
    // actually moved — which in a tab with no caret in it means a save or a discard.
    val revision = current?.document?.revision ?: 0L
    val text = remember(current, revision) { current?.document?.text() }
    val query = remember(findQuery, findCase, findRegex) { FindQuery(findQuery, findCase, findRegex) }
    val regexInvalid = findRegex && findQuery.isNotEmpty() && runCatching { Regex(findQuery) }.isFailure
    val matches = remember(current, text, query, findOpen) {
        if (findOpen && current != null) FindMatches.of(text.orEmpty(), query) else emptyList()
    }

    fun jumpTo(index: Int) {
        if (matches.isEmpty() || current == null) return
        val wrapped = ((index % matches.size) + matches.size) % matches.size
        findIndex = wrapped
        val match = matches[wrapped]
        current.setCaret(match.start)
        current.setCaret(match.end, extend = true)
    }

    // Typing in the bar moves the selection with it; that is the whole point of seeing hits while
    // you refine the query.
    LaunchedEffect(matches) {
        if (findOpen) jumpTo(findIndex.coerceAtMost(matches.lastIndex.coerceAtLeast(0)))
    }

    Box(modifier) {
        if (current == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (loaded) "这条路径已经不是可读的文本文件，或者文件太大。" else "读取中…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(Ui.l),
                )
            }
        } else {
            AnimatedContent(
                targetState = reading,
                transitionSpec = {
                    val towardReader = targetState
                    (
                        fadeIn(tween(160)) +
                            slideInHorizontally(tween(220)) { if (towardReader) it / 10 else -it / 10 }
                        ) togetherWith (
                        fadeOut(tween(120)) +
                            slideOutHorizontally(tween(180)) { if (towardReader) -it / 12 else it / 12 }
                        )
                },
                label = "fileMode",
                modifier = Modifier.fillMaxSize(),
            ) { showReader ->
                if (showReader) {
                    ReaderSurface(
                        viewOf(path),
                        text.orEmpty(),
                        Modifier.fillMaxSize(),
                        if (markdown) MarkdownImageContext(workspace, path) else null,
                        readerState,
                    )
                } else {
                    Column(Modifier.fillMaxSize()) {
            EditorSurface(
                controller = current,
                style = editorStyle(EditorSettings.ligatures),
                acceptsInput = !findOpen && !inputLocked,
                elasticCaret = EditorSettings.elasticCaret,
                zoomState = editorZoom,
                vertical = editorVertical,
                onMenuUnavailable = { notice = "当前功能菜单不可用" },
                spanSource = run {
                    val base = languages.highlightFor(path)?.let { highlightId ->
                        when (highlightId) {
                            "markdown" -> markdownSpanSource(current.document)
                            else -> rememberCodeSpanSource(path)
                        }
                    } ?: rememberCodeSpanSource(path)
                    val baseWithDiagnostics = if (diagnostics.isEmpty()) {
                        base
                    } else {
                        CompositeSpanSource(
                            listOf(base, DiagnosticSpanSource(diagnostics, scheme.error)),
                        )
                    }
                    if (findOpen && matches.isNotEmpty()) {
                        CompositeSpanSource(
                            listOf(
                                baseWithDiagnostics,
                                FindHighlightSource(
                                    matches = matches,
                                    currentIndex = findIndex,
                                    color = scheme.primary.copy(alpha = 0.16f),
                                    currentColor = scheme.primary.copy(alpha = 0.38f),
                                ),
                            ),
                        )
                    } else {
                        baseWithDiagnostics
                    }
                },
                completionSource = remember(current, markdown, lsp, path) {
                    // Markdown is a rendered source view with no completion at all: the popup was
                    // moving the caret while punctuation was being typed. Code files keep the
                    // document-word source, and a language server answers on top of it.
                    if (markdown) {
                        com.cataiyst.editor.completion.CompletionSource.None
                    } else {
                        val words = com.cataiyst.editor.completion.DocumentWordsCompletion(current.document)
                        if (lsp != null) LspCompletion(lsp, path, words) else words
                    }
                },
                commandForKey = commandForKey,
                onShortcut = { event ->
                    val chord = ShortcutChords.of(event)
                    val binding = if (chord == null) null else shortcutByChord[chord.id]
                    if (binding == null) {
                        false
                    } else {
                        runShortcut(binding)
                        activeModifiers = emptySet()
                        true
                    }
                },
                onImeShortcut = { char ->
                    val mods = activeModifiers
                    if (mods.isEmpty()) {
                        false
                    } else {
                        val chord = ShortcutChords.fromIme(char, mods)
                        val binding = chord?.let { shortcutByChord[it.id] }
                        if (binding == null) {
                            false
                        } else {
                            runShortcut(binding)
                            activeModifiers = emptySet()
                            true
                        }
                    }
                },
                blockSource = defaultBlockSource(),
                selectionActions = if (inputLocked) emptyList() else rememberSelectionActions(current),
                onActivate = if (inputLocked) { _, _ -> } else rememberMarkdownActivations(current),
                onAction = { action ->
                    when (action) {
                        EditorAction.Find -> {
                            setReading(false)
                            focusManager.clearFocus(force = true)
                            findOpen = true
                            true
                        }
                        EditorAction.Save -> {
                            saveNow()
                            true
                        }
                        EditorAction.GoToLine -> {
                            onGoToLine()
                            true
                        }
                        EditorAction.QuickOpen -> {
                            onQuickOpen()
                            true
                        }
                        is EditorAction.RunCommand -> {
                            onCommand(action.id)
                            true
                        }
                        EditorAction.Dismiss -> {
                            if (findOpen) {
                                findOpen = false
                                true
                            } else {
                                false
                            }
                        }
                        else -> if (inputLocked &&
                            action !is EditorAction.Copy &&
                            action !is EditorAction.SelectAll &&
                            action !is EditorAction.MoveCaret
                        ) false else actions?.perform(action) == true
                    }
                },
                modifier = Modifier.weight(1f).fillMaxSize(),
            )
            // The symbol bar is the editor's furniture: it rides under the surface with the
            // keyboard's edge, carrying markdown's punctuation one tap from the caret.
            if (!inputLocked) SymbolBar(
                onInsert = { if (!inputLocked) current.type(it) },
                shortcuts = shortcuts,
                onRunShortcut = { binding ->
                    runShortcut(binding)
                    activeModifiers = emptySet()
                },
                activeModifiers = activeModifiers,
                onToggleModifier = { modifier ->
                    activeModifiers = if (modifier in activeModifiers) {
                        activeModifiers - modifier
                    } else {
                        activeModifiers + modifier
                    }
                },
                onEscape = {
                    if (activeModifiers.isNotEmpty()) {
                        activeModifiers = emptySet()
                    } else if (findOpen) {
                        findOpen = false
                    }
                },
                onMove = { move ->
                    actions?.perform(
                        when (move) {
                            CaretMove.Up -> EditorAction.MoveCaret(CaretUnit.LineUp)
                            CaretMove.Down -> EditorAction.MoveCaret(CaretUnit.LineDown)
                            CaretMove.Left -> EditorAction.MoveCaret(CaretUnit.CharBack)
                            CaretMove.Right -> EditorAction.MoveCaret(CaretUnit.CharForward)
                        },
                    )
                },
                    )
                    }
                }
            }
        }

        buffer?.conflictText?.let { disk ->
            val documentRevision = buffer.controller.document.revision
            val (added, removed) = remember(disk, documentRevision) {
                TextDelta.lineDelta(buffer.controller.document.text(), disk)
            }
            var preview by remember(disk) { mutableStateOf(false) }
            Surface(
                color = scheme.tertiaryContainer,
                contentColor = scheme.onTertiaryContainer,
                shape = RoundedCornerShape(Ui.m),
                modifier = Modifier
                    // The top edge belongs to the floating toolbar and the find bar; a conflict
                    // plate there was rendered underneath them. The bottom edge is free.
                    .align(Alignment.BottomStart)
                    .padding(start = Ui.l, end = Ui.l, bottom = Ui.m),
            ) {
                Column(Modifier.padding(horizontal = Ui.s, vertical = Ui.xs)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "磁盘被外部改过",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "磁盘版 +$added / −$removed 行",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Ui.xs)) {
                        ActionSegment(if (preview) "收起磁盘版" else "看磁盘版") { preview = !preview }
                        ActionSegment("采用磁盘") { buffer.acceptDisk() }
                        ActionSegment("保留我的") { buffer.keepMine() }
                    }
                    if (preview) {
                        val shown = if (disk.length > 20_000) disk.take(20_000) + "\n…（已截断）" else disk
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(top = Ui.xs),
                        ) {
                            Text(shown, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = current != null && loaded && findOpen,
            enter = slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(160)) { it / 2 } + fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // The keyboard owns the bottom edge while find is open; the inset pushes the plate
                // up with it instead of leaving the query field buried under the keys.
                .imePadding(),
        ) {
            FindBar(
                query = findQuery,
                onQuery = { findQuery = it; findIndex = 0 },
                replacement = findReplace,
                onReplacement = { findReplace = it },
                matchCount = matches.size,
                currentIndex = findIndex,
                caseSensitive = findCase,
                onCaseSensitive = { findCase = it; findIndex = 0 },
                regex = findRegex,
                onRegex = { findRegex = it; findIndex = 0 },
                regexInvalid = regexInvalid,
                onPrev = { jumpTo(findIndex - 1) },
                onNext = { jumpTo(findIndex + 1) },
                onReplaceOne = {
                    val index = findIndex.coerceIn(0, matches.lastIndex.coerceAtLeast(0))
                    if (current != null && matches.isNotEmpty() &&
                        FindReplace.replaceOne(current, matches[index], findReplace)
                    ) {
                        setReading(false)
                        findIndex = index
                    }
                },
                onReplaceAll = {
                    if (current != null) {
                        val count = FindReplace.replaceAll(current, query, findReplace)
                        if (count > 0) {
                            setReading(false)
                            findIndex = 0
                            notice = "替换了 $count 处"
                        }
                    }
                },
                onClose = { findOpen = false },
                modifier = Modifier.padding(horizontal = Ui.l, vertical = Ui.s),
            )
        }

        if (current != null && loaded) {
            // The capsule holds only the mode pair: undo/redo/save live in the top bar, and 放弃
            // went with them — a discard is one undo away from the top bar's 撤销 anyway.
            if (markdown) {
                ViewToggle(
                    reading = reading,
                    onReading = { setReading(it) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = Ui.l, vertical = Ui.s),
                )
            }
            // The last write's answer floats under the capsule while it is worth reading.
            notice?.let { text ->
                Surface(
                    color = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                    shape = RoundedCornerShape(Ui.m),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = Ui.l, top = Ui.l + Ui.chip + Ui.s),
                ) {
                    Text(
                        text,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = Ui.m, vertical = Ui.xs),
                    )
                }
            }
        }
    }
}

/** A control inside the floating bar — the bar is the plate, so this one is not. */
@Composable
internal fun ActionSegment(label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        contentColor = scheme.primary,
        shape = CircleShape,
        modifier = Modifier.height(Ui.chip),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = Ui.m),
        )
    }
}

/** The last write's answer, for as long as it is worth reading. */
@Composable
private fun NoticeSegment(text: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        shape = CircleShape,
        modifier = modifier.height(Ui.chip),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Ui.m),
        )
    }
}
