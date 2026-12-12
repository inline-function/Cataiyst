package com.cataiyst.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.cataiyst.plugin.PanelEntry
import com.cataiyst.plugin.TabKind
import com.cataiyst.plugin.ViewSpec

/**
 * The renderers a plugin's contribution lands on.
 *
 * v1 renders text honestly and says so where it does not render: a table shown as raw CSV with a
 * note is a fact the user can use; a blank page that pretends to be a table is not. Markdown could
 * ride the document reader, but that reader is the app's own tab — a plugin `markdown` view is
 * still a contribution, and until the declarative renderer understands blocks, text with a note is
 * the truthful answer.
 */
@Composable
internal fun PluginTabPage(
    kind: TabKind?,
    target: String,
    workspace: Workspace,
    manifests: Map<String, com.cataiyst.plugin.PluginManifest>,
) {
    val builtIn = kind != null && !kind.id.contains('/')
    val manifest = kind?.id?.substringBefore('/')?.let(manifests::get)
    val view = kind?.view
    val problem = if (builtIn) null else when (view) {
        is ViewSpec.Text -> {
            val source = view.source
            if (source == null || source.startsWith("file:")) {
                need(manifest, com.cataiyst.plugin.Permissions.WORKSPACE_READ)
            } else {
                null
            }
        }
        is ViewSpec.Markdown, is ViewSpec.Table, is ViewSpec.Tree, is ViewSpec.Form, ViewSpec.Image ->
            need(manifest, com.cataiyst.plugin.Permissions.WORKSPACE_READ)
        is ViewSpec.Script ->
            need(manifest, com.cataiyst.plugin.Permissions.WORKSPACE_READ, com.cataiyst.plugin.Permissions.UI_TABS)
        is ViewSpec.Web -> need(manifest, com.cataiyst.plugin.Permissions.UI_TABS)
        else -> null
    }
    if (problem != null) {
        PluginUnavailable(kind?.title ?: "插件视图", problem)
        return
    }

    when (view) {
        is ViewSpec.Text -> {
            val source = view.source
            val text = if (source == null) {
                rememberFileText(target, workspace)
            } else if (source.startsWith("file:")) {
                rememberFileText(source.removePrefix("file:"), workspace)
            } else {
                resolveText(source, target, workspace)
            }
            PluginTextPage(text, null)
        }
        is ViewSpec.Markdown -> PluginMarkdownPage(
            resolveText(view.source, target, workspace),
            target,
            workspace,
        )
        is ViewSpec.Table -> PluginTablePage(
            resolveText(view.source, target, workspace),
        )
        is ViewSpec.Tree -> PluginTreePage(
            resolveText(view.source, target, workspace),
        )
        is ViewSpec.Form -> PluginFormPage(
            resolveText(view.source, target, workspace),
        )
        ViewSpec.Image -> PluginImagePage(target, workspace)
        is ViewSpec.Web -> PluginUnavailable("网页视图", "这个平台还没有可用的 WebView 容器。")
        is ViewSpec.Script -> {
            if (kind == null) {
                PluginUnavailable("脚本视图", "没有找到这个标签类型的声明")
            } else {
                PluginScriptPage(kind.id.substringBefore('/'), view.entry, target, workspace)
            }
        }
        else -> PluginUnavailable(
            kind?.title ?: "插件视图",
            "这个视图类型还没有渲染器（${view ?: "未知"}）。",
        )
    }
}

@Composable
internal fun PluginPanelPage(
    entry: PanelEntry?,
    workspace: Workspace,
    manifests: Map<String, com.cataiyst.plugin.PluginManifest>,
) {
    val builtIn = entry != null && !entry.id.contains('/')
    val manifest = entry?.id?.substringBefore('/')?.let(manifests::get)
    val view = entry?.view
    val problem = if (builtIn) null else {
        val required = mutableListOf(com.cataiyst.plugin.Permissions.UI_PANELS)
        when (view) {
            is ViewSpec.Text -> {
                val source = view.source
                if (source == null || source.startsWith("file:")) {
                    required += com.cataiyst.plugin.Permissions.WORKSPACE_READ
                }
            }
            is ViewSpec.Markdown, is ViewSpec.Table, is ViewSpec.Tree, is ViewSpec.Form, ViewSpec.Image ->
                required += com.cataiyst.plugin.Permissions.WORKSPACE_READ
            is ViewSpec.Script -> required += com.cataiyst.plugin.Permissions.WORKSPACE_READ
            else -> Unit
        }
        need(manifest, *required.toTypedArray())
    }
    if (problem != null) {
        PluginUnavailable(entry?.title ?: "插件面板", problem)
        return
    }

    when (view) {
        is ViewSpec.Text -> {
            val source = view.source
            val text = if (source != null && source.startsWith("file:")) {
                rememberFileText(source.removePrefix("file:"), workspace)
            } else if (source == null) {
                rememberFileText("", workspace)
            } else {
                resolveText(source, "", workspace)
            }
            PluginTextPage(text, null)
        }
        is ViewSpec.Markdown -> PluginMarkdownPage(resolveText(view.source, "", workspace), "", workspace)
        is ViewSpec.Table -> PluginTablePage(resolveText(view.source, "", workspace))
        is ViewSpec.Tree -> PluginTreePage(resolveText(view.source, "", workspace))
        is ViewSpec.Form -> PluginFormPage(resolveText(view.source, "", workspace))
        ViewSpec.Image -> PluginUnavailable("图片面板", "面板没有目标文件，图片视图只能挂在文件标签上。")
        is ViewSpec.Script -> {
            if (entry == null) {
                PluginUnavailable("脚本面板", "没有找到这个面板的声明")
            } else {
                PluginPanelScriptPage(entry.id.substringBefore('/'), view.entry, entry.id)
            }
        }
        else -> PluginUnavailable(
            entry?.title ?: "插件面板",
            "这个视图类型还没有渲染器（${view ?: "未知"}）。",
        )
    }
}

/**
 * `static:` is literal text, `file:` is a workspace path, `exec` points at the output page, and
 * an empty source means "this tab's own target file".
 */
private fun resolveText(source: String?, target: String, workspace: Workspace): String = when {
    source == null -> workspace.readText(target).orEmpty()
    source.startsWith("static:") -> source.removePrefix("static:")
    source.startsWith("file:") -> workspace.readText(source.removePrefix("file:")).orEmpty()
    source == "exec" -> "这个面板的数据来自输出页；先去「输出」运行一条命令。"
    else -> source
}

/**
 * A script view: the plugin's file runs with `target`, `text` and `name` bound, and its result is
 * shown as text. The script sees strings, never a Java object, and the host budgets its run.
 */
@Composable
private fun PluginScriptPage(pluginId: String, entry: String, target: String, workspace: Workspace) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val host = remember(context) { PluginHost(java.io.File(context.filesDir, "plugins")) }
    val source = remember(pluginId, entry) { host.scriptSource(pluginId, entry) }
    if (source == null) {
        PluginUnavailable("脚本视图", "找不到脚本 $entry（插件 $pluginId）")
        return
    }
    val text = rememberFileText(target, workspace)
    var result by remember(source, target) { androidx.compose.runtime.mutableStateOf<ScriptHost.Result?>(null) }
    LaunchedEffect(source, target, text) {
        // Rhino and the file read both leave the frame: a 250 ms script budget spent on the main
        // thread is four dropped frames every time the tab is opened.
        result = withContext(Dispatchers.Default) {
            ScriptHost().run(
                source,
                mapOf("target" to target, "name" to target.substringAfterLast('/'), "text" to text),
            )
        }
    }
    val outcome = result
    PluginTextPage(
        text = if (outcome?.ok == true) outcome.value else "",
        note = when {
            outcome == null -> "脚本视图 · 运行中…"
            outcome.ok -> "脚本视图 · $entry"
            else -> "脚本失败：${outcome.error}"
        },
    )
}

@Composable
private fun PluginTextPage(text: String, note: String?) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(Ui.m), verticalArrangement = Arrangement.spacedBy(Ui.s)) {
        note?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
        Surface(
            color = scheme.surfaceContainerHigh,
            shape = RoundedCornerShape(Ui.m),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            Text(
                text.ifBlank { "（空）" },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = scheme.onSurface,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(Ui.s),
            )
        }
    }
}

/** A plugin's markdown uses the same block renderer the editor's 阅读 mode uses. */
@Composable
private fun PluginMarkdownPage(text: String, target: String, workspace: Workspace) {
    ReaderSurface(
        FileView.Markdown,
        text,
        Modifier.fillMaxSize(),
        if (target.isBlank()) null else MarkdownImageContext(workspace, target),
    )
}

/**
 * Tables are laid out by the shell, not by the plugin: the declarative view says "this file is a
 * table", and what a table looks like stays the host's decision. Read-only and capped.
 */
@Composable
private fun PluginTablePage(text: String) {
    val scheme = MaterialTheme.colorScheme
    val data = remember(text) { com.cataiyst.plugin.DataViews.table(text) }
    if (data.rows.isEmpty()) {
        PluginTextPage("", "这个文件里没有可显示的表格行")
        return
    }
    Column(
        Modifier.fillMaxSize().padding(Ui.m),
        verticalArrangement = Arrangement.spacedBy(Ui.xs),
    ) {
        Surface(
            color = scheme.surfaceContainerHigh,
            shape = RoundedCornerShape(Ui.m),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            val horizontal = rememberScrollState()
            val vertical = rememberScrollState()
            Column(
                Modifier
                    .horizontalScroll(horizontal)
                    .verticalScroll(vertical)
                    .padding(Ui.s),
            ) {
                data.rows.forEachIndexed { index, row ->
                    Row(
                        Modifier.background(
                            if (index == 0) scheme.surfaceContainer else androidx.compose.ui.graphics.Color.Transparent,
                        ),
                    ) {
                        row.forEach { cell ->
                            Text(
                                cell,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = if (index == 0) scheme.onSurface else scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .widthIn(min = 88.dp)
                                    .padding(horizontal = Ui.s, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
        if (data.truncated) {
            Text(
                "只显示前 ${data.rows.size} 行 / 每行前 20 列",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PluginTreePage(text: String) {
    val scheme = MaterialTheme.colorScheme
    val nodes = remember(text) { com.cataiyst.plugin.DataViews.tree(text) }
    if (nodes.isEmpty()) {
        PluginTextPage(text.take(4000), "这个文件不是可展开的 JSON")
        return
    }
    Surface(
        color = scheme.surfaceContainerHigh,
        shape = RoundedCornerShape(Ui.m),
        modifier = Modifier.fillMaxSize().padding(Ui.m),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(Ui.s),
        ) {
            TreeRows(nodes, 0)
        }
    }
}

@Composable
private fun TreeRows(nodes: List<com.cataiyst.plugin.TreeNode>, depth: Int) {
    val scheme = MaterialTheme.colorScheme
    nodes.forEach { node ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = Ui.s * depth, top = 1.dp, bottom = 1.dp),
        ) {
            Text(
                node.label,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = scheme.onSurface,
            )
            node.value?.let { value ->
                Text(
                    "  $value",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.tertiary,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        if (node.children.isNotEmpty()) TreeRows(node.children, depth + 1)
    }
}

@Composable
private fun PluginFormPage(text: String) {
    val scheme = MaterialTheme.colorScheme
    val fields = remember(text) { com.cataiyst.plugin.DataViews.form(text) }
    if (fields.isEmpty()) {
        PluginTextPage(text.take(4000), "这个文件不是 JSON 对象，无法按表单显示")
        return
    }
    Surface(
        color = scheme.surfaceContainerHigh,
        shape = RoundedCornerShape(Ui.m),
        modifier = Modifier.fillMaxSize().padding(Ui.m),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(Ui.s),
            verticalArrangement = Arrangement.spacedBy(Ui.xs),
        ) {
            fields.forEach { field ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        field.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(min = 96.dp).padding(end = Ui.s),
                    )
                    Text(
                        field.value,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginImagePage(path: String, workspace: Workspace) {
    val scheme = MaterialTheme.colorScheme
    var bitmap by remember(path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(path) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { android.graphics.BitmapFactory.decodeFile(workspace.file(path).absolutePath) }.getOrNull()
        }
    }
    val loaded = bitmap
    if (loaded == null) {
        PluginTextPage("", "图片还没有解码出来，或者这不是一张可读的图片。")
        return
    }
    Surface(
        color = scheme.surfaceContainerHigh,
        shape = RoundedCornerShape(Ui.m),
        modifier = Modifier.fillMaxSize().padding(Ui.m),
    ) {
        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = path.substringAfterLast('/'),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** A panel's script: no file target, so it is handed its own id and an empty text. */
@Composable
private fun PluginPanelScriptPage(pluginId: String, scriptEntry: String, panelId: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val host = remember(context) { PluginHost(java.io.File(context.filesDir, "plugins")) }
    val source = remember(pluginId, scriptEntry) { host.scriptSource(pluginId, scriptEntry) }
    if (source == null) {
        PluginUnavailable("脚本面板", "找不到脚本 $scriptEntry（插件 $pluginId）")
        return
    }
    var result by remember(source) { mutableStateOf<ScriptHost.Result?>(null) }
    LaunchedEffect(source) {
        result = withContext(Dispatchers.Default) {
            ScriptHost().run(source, mapOf("panel" to panelId, "text" to "", "target" to ""))
        }
    }
    val outcome = result
    PluginTextPage(
        text = if (outcome?.ok == true) outcome.value else "",
        note = when {
            outcome == null -> "脚本面板 · 运行中…"
            outcome.ok -> "脚本面板 · $scriptEntry"
            else -> "脚本失败：${outcome.error}"
        },
    )
}

/** A workspace file, read off the main thread once per target. */
@Composable
private fun rememberFileText(target: String, workspace: Workspace): String {
    var text by remember(target, workspace) { androidx.compose.runtime.mutableStateOf("") }
    LaunchedEffect(target, workspace) {
        text = withContext(Dispatchers.IO) { workspace.readText(target).orEmpty() }
    }
    return text
}

/** Null when the manifest grants everything the view needs; otherwise why it does not. */
private fun need(manifest: com.cataiyst.plugin.PluginManifest?, vararg permissions: String): String? {
    if (manifest == null) return "找不到这个插件的清单，不能运行它的视图。"
    val missing = com.cataiyst.plugin.Permissions.missing(manifest, permissions.toList())
    return if (missing.isEmpty()) null else "插件缺少权限：${missing.joinToString()}"
}

@Composable
internal fun PluginUnavailable(title: String, reason: String) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().padding(Ui.l),
        verticalArrangement = Arrangement.spacedBy(Ui.s, Alignment.CenterVertically),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
        Text(reason, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}