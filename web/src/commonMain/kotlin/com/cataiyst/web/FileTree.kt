package com.cataiyst.web

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.design.FileIconKind
import com.cataiyst.design.FolderGlyph
import com.cataiyst.design.Ui
import com.cataiyst.design.fileIconKindFor

/**
 * The left drawer, as the Android `WorkspaceDrawer` draws it: a back button, the one search box
 * (its job is "open a path, jump to a line, or find the file"), the tree, and the counts at the
 * bottom. On the web it is a docked pane rather than an overlay, but every row inside it is the
 * same row the phone shows.
 */
@Composable
internal fun FileTreePanel(
    files: List<FileNode>,
    openPath: String,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    dirtyPaths: Set<String> = emptySet(),
    onJumpToLine: (Int) -> Unit = {},
    onCreateEntry: (parent: String, name: String, dir: Boolean) -> Unit = { _, _, _ -> },
    onRenameEntry: (path: String, name: String) -> Unit = { _, _ -> },
    onDeleteEntry: (path: String) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(setOf("src")) }
    val visible = remember(files, expanded) { flattenFiles(files, expanded) }
    val nameMatches = remember(query, files) {
        if (query.isBlank()) emptyList()
        else files.filter { !it.isDir && it.path.contains(query, ignoreCase = true) }
    }
    // The long-press menu: the same entries Android's FileAction sheet shows, as dialogs.
    var actionFor by remember { mutableStateOf<FileNode?>(null) }
    var namingDir by remember { mutableStateOf<Boolean?>(null) } // null = the menu itself
    var renaming by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }

    Surface(
        modifier = Modifier.width(300.dp).fillMaxHeight(),
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(0.dp),
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.padding(start = Ui.xs, end = Ui.s, top = Ui.m, bottom = Ui.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(34.dp)) {
                    WebIconGlyph(WebIcon.Back, tint = scheme.onSurfaceVariant)
                }
                Box(Modifier.weight(1f).height(38.dp).padding(start = Ui.xs)) {
                    CompactSearchField(value = query, onValueChange = { query = it })
                }
                if (query.isBlank()) {
                    FilterChip(selected = false, onClick = {}, label = { Text(scriptAwareAnnotatedString("多选")) })
                } else {
                    TextButton(onClick = { nameMatches.firstOrNull()?.let { onOpen(it.path) } }) { Text(scriptAwareAnnotatedString("打开")) }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))

            if (query.isBlank()) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState())
                        .padding(top = Ui.s, bottom = Ui.l),
                ) {
                    visible.forEachIndexed { index, row ->
                        // The tree enters row by row at the phone's cadence: 26ms per row, a
                        // third of the row's height of travel, and nothing for the eye to chase.
                        AnimatedVisibility(
                            visible = true,
                            enter = fadeIn(tween(durationMillis = 180, delayMillis = index * 26)) +
                                slideInVertically(tween(durationMillis = 220, delayMillis = index * 26)) { it / 3 },
                        ) {
                            FileRowLine(
                                file = row.file,
                                depth = row.depth,
                                open = row.open,
                                dirty = row.file.path in dirtyPaths,
                                onClick = {
                                    if (row.file.isDir) {
                                        expanded = if (row.open) expanded - row.file.path else expanded + row.file.path
                                    } else {
                                        onOpen(row.file.path)
                                    }
                                },
                                onLongPress = {
                                    actionFor = row.file
                                    namingDir = null
                                    renaming = false
                                },
                            )
                        }
                    }
                    if (visible.none { it.file.path.isNotEmpty() }) {
                        Text(scriptAwareAnnotatedString("工作区是空的。长按根目录，或用标题栏的图标新建一个目录或文件。"),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Ui.l, vertical = Ui.m),
                        )
                    }
                }
            } else {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Ui.m)) {
                    Text(scriptAwareAnnotatedString("文件"), style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                    if (nameMatches.isEmpty() && query.toIntOrNull() == null) {
                        Text(scriptAwareAnnotatedString("没有匹配的文件"), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    nameMatches.forEach { file ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.m))
                                .clickable { onOpen(file.path) }
                                .padding(horizontal = Ui.s, vertical = Ui.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            com.cataiyst.design.FileTypeGlyph(file.path)
                            Text(scriptAwareAnnotatedString(file.path),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = Ui.s),
                            )
                        }
                    }
                    query.toIntOrNull()?.takeIf { it > 0 }?.let { line ->
                        Text(scriptAwareAnnotatedString("跳转到第 $line 行"),
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.primary,
                            modifier = Modifier.clickable { onJumpToLine(line) }.padding(top = Ui.s),
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Ui.m, vertical = Ui.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(scriptAwareAnnotatedString("${visible.count { !it.file.isDir }} 个文件 · ${visible.count { it.file.isDir && it.file.path.isNotEmpty() }} 个目录"),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // The long-press menu, as Android's FileAction sheet: new file, new directory, rename, delete.
    // Creating always lands inside the pressed directory, or next to a pressed file.
    actionFor?.let { target ->
        val parent = if (target.isDir) target.path else target.path.substringBeforeLast('/', "")
        if (renaming) {
            NameDialog(
                title = "重命名 ${target.path.substringAfterLast('/')}",
                initial = target.path.substringAfterLast('/'),
                confirmLabel = "重命名",
                onConfirm = { name ->
                    onRenameEntry(target.path, name)
                    actionFor = null
                    renaming = false
                },
                onDismiss = { actionFor = null; renaming = false },
            )
        } else if (namingDir != null) {
            NameDialog(
                title = if (namingDir == true) "新建目录" else "新建文件",
                initial = "",
                confirmLabel = "新建",
                onConfirm = { name ->
                    onCreateEntry(parent, name, namingDir == true)
                    actionFor = null
                    namingDir = null
                },
                onDismiss = { actionFor = null; namingDir = null },
            )
        } else {
            AlertDialog(
                onDismissRequest = { actionFor = null },
                title = { Text(scriptAwareAnnotatedString(target.path.substringAfterLast('/'))) },
                text = {
                    Text(scriptAwareAnnotatedString(
                        if (target.isDir) "目录里的操作，与 Android 文件页一致。"
                        else "文件操作，与 Android 文件页一致。",
                    ))
                },
                confirmButton = {
                    Row {
                        TextButton(onClick = { namingDir = true }) { Text(scriptAwareAnnotatedString("新建目录")) }
                        TextButton(onClick = { namingDir = false }) { Text(scriptAwareAnnotatedString("新建文件")) }
                        if (target.path.isNotEmpty()) {
                            TextButton(onClick = { renaming = true; draftName = target.path.substringAfterLast('/') }) {
                                Text(scriptAwareAnnotatedString("重命名"))
                            }
                            TextButton(onClick = {
                                onDeleteEntry(target.path)
                                actionFor = null
                            }) { Text(scriptAwareAnnotatedString("删除")) }
                        }
                    }
                },
                dismissButton = { TextButton(onClick = { actionFor = null }) { Text(scriptAwareAnnotatedString("取消")) } },
            )
        }
    }
}

/** The one text field both file operations share: a name, pre-filled or blank, with a verb. */
@Composable
private fun NameDialog(title: String, initial: String, confirmLabel: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(scriptAwareAnnotatedString(title)) },
        text = {
            BasicTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().padding(vertical = Ui.s),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) {
                Text(scriptAwareAnnotatedString(confirmLabel))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(scriptAwareAnnotatedString("取消")) } },
    )
}

/** The path box: 38dp tall, monospace, no label ceremony (Android `CompactSearchField`). */
@Composable
private fun CompactSearchField(value: String, onValueChange: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        color = scheme.onSurface,
    )
    Surface(
        color = scheme.surfaceContainerHighest.copy(alpha = 0.55f),
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(Ui.chip),
        modifier = Modifier.fillMaxSize(),
    ) {
        Row(Modifier.fillMaxSize().padding(start = Ui.s, end = Ui.xs), verticalAlignment = Alignment.CenterVertically) {
            WebIconGlyph(WebIcon.Search, glyphSize = 17.dp, tint = scheme.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(start = Ui.s), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(scriptAwareAnnotatedString("搜索，或输入路径"), style = style.copy(color = scheme.onSurfaceVariant), maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = style,
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).clickable { onValueChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    WebIconGlyph(WebIcon.Close, glyphSize = 15.dp, tint = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

private data class FlatRow(val file: FileNode, val depth: Int, val open: Boolean)

/** The tree the drawer draws: directories first, then name; the expanded set decides what shows. */
private fun flattenFiles(files: List<FileNode>, expanded: Set<String>): List<FlatRow> {
    val byParent = files.groupBy { parentOf(it.path) }
    val out = ArrayList<FlatRow>()
    fun walk(parent: String, depth: Int) {
        val children = byParent[parent].orEmpty()
            .sortedWith(
                compareByDescending<FileNode> { it.isDir }
                    .thenBy { it.path.substringAfterLast('/').lowercase() },
            )
        children.forEach { node ->
            val isOpen = node.path in expanded
            out += FlatRow(node, depth, isOpen)
            if (node.isDir && isOpen) walk(node.path, depth + 1)
        }
    }
    walk("", 0)
    return out
}

private fun parentOf(path: String): String = path.substringBeforeLast('/', "")

/** One tree row, as `FileRowLine` draws it: chevron, glyph, name, and the size column for files. */
@Composable
private fun FileRowLine(file: FileNode, depth: Int, open: Boolean, dirty: Boolean, onClick: () -> Unit, onLongPress: () -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember(file.path) { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(Ui.m))
            .background(
                when {
                    file.isDir && depth == 0 -> scheme.surfaceContainerHighest.copy(alpha = 0.45f)
                    else -> Color.Transparent
                },
            )
            .pressBounce(interaction, pressedScale = 0.985f)
            .combinedClickable(interaction, indication = ripple(), onClick = onClick, onLongClick = onLongPress)
            .padding(start = Ui.l + 14.dp * depth, end = Ui.s, top = Ui.xs, bottom = Ui.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ui.xs),
    ) {
        if (file.isDir && file.path.isNotEmpty()) {
            WebIconGlyph(
                WebIcon.ChevronDown,
                glyphSize = 16.dp,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.width(16.dp).rotate(if (open) 0f else -90f),
            )
        } else {
            Box(Modifier.width(16.dp))
        }
        if (file.isDir) {
            FolderGlyph(
                modifier = Modifier.size(19.dp, 15.dp),
                tint = if (depth == 0) scheme.primary else scheme.tertiary,
            )
        } else {
            com.cataiyst.design.FileTypeGlyph(
                path = file.path,
                tint = if (dirty) scheme.primary else when (fileIconKindFor(file.path)) {
                    FileIconKind.Code, FileIconKind.Web, FileIconKind.Data -> scheme.onSurface
                    FileIconKind.Markdown, FileIconKind.Image,
                    FileIconKind.Video, FileIconKind.Audio -> scheme.tertiary
                    else -> scheme.onSurfaceVariant
                },
            )
        }
        Text(scriptAwareAnnotatedString(if (dirty) "*${file.path.substringAfterLast('/')}" else file.path.substringAfterLast('/')),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!file.isDir) {
            Text(scriptAwareAnnotatedString(formatBytes(file.content.length)),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.width(52.dp),
            )
        }
    }
}

private fun formatBytes(bytes: Int): String = when {
    bytes < 1024 -> "${bytes}B"
    bytes < 1024 * 1024 -> "${(bytes / 1024.0 * 10).toInt() / 10.0}K"
    else -> "${(bytes / 1024.0 / 1024.0 * 10).toInt() / 10.0}M"
}
