package com.cataiyst.app

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * 插件管理页的入口在当前版本收起：页面本身还在（[PluginsScreen]），把这里改成 true 就恢复
 * 主页右上角的图标。已安装的插件、内置模板和语言支持不受影响。
 */
private const val SHOW_PLUGIN_ENTRY = false

/**
 * The shell decided on 2026-11-13 is three pages, and this file owns the switch between
 * them. The home list only reports which projects exist and when you last opened one; the
 * live numbers stay inside the project page, where they can actually be answered.
 */
@OptIn(ExperimentalAnimationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppRoot(hub: AppHub) {
    var screen by remember { mutableStateOf<Destination>(Destination.Home) }
    var pushing by remember { mutableStateOf(true) }
    // [AppHub] owns the sessions, because the local server has to find one by id with no screen
    // open; the list here is the observable copy the page reads, so a project created or deleted
    // mid-session redraws.
    val live = remember { hub.projects().toMutableStateList() }
    // When a project was last opened is a fact about the list, not about the work, so it
    // lives in prefs rather than in the log: the list has to survive a restart.
    val prefs = LocalContext.current.getSharedPreferences(LIST_PREFS, Context.MODE_PRIVATE)
    val lastOpened = remember {
        mutableStateMapOf<String, Long>().apply {
            prefs.all.forEach { (key, value) ->
                if (key.startsWith(OPENED_PREFIX) && value is Long) put(key.removePrefix(OPENED_PREFIX), value)
            }
        }
    }
    fun touch(id: String) {
        val now = System.currentTimeMillis()
        lastOpened[id] = now
        prefs.edit().putLong(OPENED_PREFIX + id, now).apply()
    }
    val hidden = remember { mutableStateListOf<String>().apply { addAll(prefs.removedProjects()) } }
    var confirmDelete by remember { mutableStateOf<ProjectProfile?>(null) }
    var creating by remember { mutableStateOf(false) }
    var templateId by remember { mutableStateOf(com.cataiyst.plugin.BuiltIns.BLANK) }

    // System back unwinds the page, it does not leave the app from the middle of a run.
    BackHandler(enabled = screen != Destination.Home) {
        pushing = false
        screen = Destination.Home
    }

    val visible = live.filterNot { it.profile.id in hidden }
    // A name is free only if no live project answers to it — by display name or by the id that
    // becomes its directory — and no deleted fixture left its id sitting in the removed list.
    val taken = prefs.removedProjects().toMutableSet().apply {
        live.forEach { add(it.profile.id); add(it.profile.name) }
    }

    // "" / "调起 SAF": the picker copies the chosen tree into a private workspace. The name field
    // travels with the pick; an empty field means "use the folder's own name".
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var pendingImportName by remember { mutableStateOf("") }
    // Huawei's tree picker delivers the same URI twice: once when the folder is chosen and once
    // when the access dialog is confirmed. The second copy would create "name 2" for no reason.
    var lastImportUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var lastImportAt by remember { mutableStateOf(0L) }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val now = System.currentTimeMillis()
        if (importing || (uri == lastImportUri && now - lastImportAt < 5_000)) {
            return@rememberLauncherForActivityResult
        }
        lastImportUri = uri
        lastImportAt = now
        creating = false
        val typed = pendingImportName.trim()
        scope.launch {
            importing = true
            var failure: String? = null
            val engine = withContext(Dispatchers.IO) {
                val folder = WorkspaceImport.displayName(context, uri)
                val name = typed.ifBlank { folder ?: "导入的工作区" }
                hub.create(name, taken) { directory ->
                    when (val outcome = WorkspaceImport.copyTree(context, uri, directory)) {
                        is WorkspaceImport.Outcome.Done -> true
                        is WorkspaceImport.Outcome.Failed -> {
                            failure = outcome.reason
                            false
                        }
                    }
                }
            }
            importing = false
            if (engine != null) {
                live += engine
                touch(engine.profile.id)
                pushing = true
                screen = Destination.Project(engine.profile.id)
            } else {
                importError = failure ?: "导入没有完成"
            }
        }
    }

    if (importing) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在复制工作区…") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Ui.m),
                ) {
                    LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                    Text("选中的文件会复制进 Cataiyst 的私有目录，完成后自动打开。超过 512MB 会中止。")
                }
            },
            confirmButton = {},
        )
    }

    // The page switch uses the theme's spring rather than a fixed tween: the same boundary that
    // lets a card settle makes the next page arrive with a little weight behind it.
    val navSpatial = motionSpatial<IntOffset>()
    val navFade = motionFastEffects<Float>()

    AnimatedContent(
        targetState = screen,
        label = "navigation",
        transitionSpec = {
            val toward = if (pushing) 1 else -1
            (fadeIn(navFade) + slideInHorizontally(navSpatial) { toward * it / 5 }) togetherWith
                (fadeOut(navFade) + slideOutHorizontally(navSpatial) { -toward * it / 5 })
        },
    ) { target ->
        val engine = (target as? Destination.Project)
            ?.let { open -> visible.firstOrNull { it.profile.id == open.id } }
        when {
            target == Destination.Settings -> SettingsScreen(onBack = {
                pushing = false
                screen = Destination.Home
            })

            target == Destination.Terminal -> TerminalScreen(onBack = {
                pushing = false
                screen = Destination.Home
            })

            target == Destination.Plugins -> PluginsScreen(onBack = {
                pushing = false
                screen = Destination.Home
            })

            engine != null -> ProjectScreen(
                session = engine,
                onBack = {
                    pushing = false
                    screen = Destination.Home
                },
            )

            else -> HomeScreen(
                projects = visible,
                lastOpened = lastOpened,
                onOpen = { id ->
                    touch(id)
                    pushing = true
                    screen = Destination.Project(id)
                },
                onSettings = {
                    pushing = true
                    screen = Destination.Settings
                },
                onTerminal = {
                    pushing = true
                    screen = Destination.Terminal
                },
                onPlugins = {
                    pushing = true
                    screen = Destination.Plugins
                },
                onCreate = { creating = true },
                onDelete = { confirmDelete = it },
            )
        }
    }

    if (creating) {
        val templates = remember(PluginHost.generation) { Templates.all(context) }
        WorkspaceNameDialog(
            taken = taken,
            templates = templates,
            templateId = templateId,
            onTemplate = { templateId = it },
            onDismiss = { creating = false },
            onCreate = { name ->
                val engine = hub.create(name, taken, templateId, null)
                if (engine != null) {
                    live += engine
                    creating = false
                    touch(engine.profile.id)
                    pushing = true
                    screen = Destination.Project(engine.profile.id)
                }
            },
            onSaf = { name ->
                pendingImportName = name
                importPicker.launch(null)
            },
        )
    }

    importError?.let { reason ->
        AlertDialog(
            onDismissRequest = { importError = null },
            title = { Text("导入失败") },
            text = { Text(reason) },
            confirmButton = { TextButton(onClick = { importError = null }) { Text("知道了") } },
        )
    }

    confirmDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除 ${profile.name}？") },
            text = {
                Text(
                    buildString {
                        append("把这个项目从列表里移走；工作区里的文件留在磁盘上，需要的话自己清。")
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    hub.forget(profile.id)
                    live.removeAll { it.profile.id == profile.id }
                    confirmDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("取消") }
            },
        )
    }
}

private sealed interface Destination {
    data object Home : Destination
    data class Project(val id: String) : Destination
    data object Settings : Destination
    data object Terminal : Destination
    data object Plugins : Destination
}

/**
 * One collection point for every project: the card shows what the profile claims, and the
 * only live number is how long it has been since you opened it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeScreen(
    projects: List<IdeSession>,
    lastOpened: Map<String, Long>,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onTerminal: () -> Unit,
    onPlugins: () -> Unit,
    onCreate: () -> Unit,
    onDelete: (ProjectProfile) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    // Most recently opened first: the list is a set of doors, and the last one you used is the
    // one you are most likely to want. Timestamps live in prefs so a restart keeps the order.
    val ordered = projects.sortedByDescending { lastOpened[it.profile.id] ?: it.profile.lastOpenedAt }
    val itemFade = motionEffects<Float>()
    val itemMove = motionSpatial<IntOffset>()

    Scaffold(
        topBar = {
            // 20dp on the outside, brand colour on the name: the title is the one place the
            // accent is allowed to be large, and the list starts on the same line it ends on.
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(scheme.surface)
                    .statusBarsPadding()
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Cataiyst",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (SHOW_PLUGIN_ENTRY) {
                    IconButton(onClick = onPlugins) {
                        Icon(
                            Icons.Outlined.Extension,
                            contentDescription = "插件",
                            tint = scheme.onSurface,
                        )
                    }
                }
                IconButton(onClick = onTerminal, modifier = Modifier.semantics { contentDescription = "内置终端" }) {
                    ConsoleIcon(color = scheme.onSurface)
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "设置", tint = scheme.onSurface)
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreate) {
                Icon(Icons.Default.Add, contentDescription = "创建工作区")
            }
        }
    ) { insets ->
        LazyColumn(
            modifier = Modifier.padding(insets).fillMaxSize(),
            // 88dp at the bottom so the last card can still be read with the button sitting on it.
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = Ui.xs, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(Ui.m),
        ) {
            items(ordered, key = { it.profile.id }) { engine ->
                Box(
                    Modifier.animateItem(
                        fadeInSpec = itemFade,
                        placementSpec = itemMove,
                        fadeOutSpec = itemFade,
                    ),
                ) {
                    val profile = engine.profile
                    val template = remember(profile.template, PluginHost.generation) {
                        Templates.find(context, profile.template)
                    }
                    ProjectCard(
                        name = profile.name,
                        badge = template?.badge.orEmpty(),
                        accent = template?.accent ?: "neutral",
                        openedAt = lastOpened[profile.id] ?: profile.lastOpenedAt,
                        onOpen = { onOpen(profile.id) },
                        onSettings = onSettings,
                        onDelete = { onDelete(profile) },
                    )
                }
            }
        }
    }
}

/**
 * CandyIDE's card: a folder, a name, when it was last opened, two icons. Every card sits at
 * the same height — 主页 is a list of doors, not a dashboard; the answer to "which one needs
 * me" lives inside the project.
 */
@Composable
private fun ProjectCard(
    name: String,
    badge: String,
    accent: String,
    openedAt: Long,
    onOpen: () -> Unit,
    onSettings: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }

    Surface(
        color = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .pressBounce(interaction)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onOpen,
            ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = Ui.l, end = Ui.xs, top = Ui.m, bottom = Ui.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FolderGlyph()
            Spacer(Modifier.width(Ui.m))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (badge.isNotBlank()) {
                        Spacer(Modifier.width(Ui.s))
                        TemplateBadge(badge, accent)
                    }
                }
                Text(
                    openedAgo(openedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(onClick = onSettings) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = "$name 的设置",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "删除 $name",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * The name and the template are the only things a new workspace is asked for. The template sits
 * on the left of the action row because it is a property of the whole project, not of the name
 * field — and it is the one choice plugins can extend.
 */
@Composable
private fun WorkspaceNameDialog(
    taken: Set<String>,
    templates: List<com.cataiyst.plugin.ProjectTemplateContribution>,
    templateId: String,
    onTemplate: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    onSaf: (String) -> Unit,
) {
    var value by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    val name = value.trim()
    val template = templates.firstOrNull { it.id == templateId } ?: templates.firstOrNull()

    if (picking) {
        TemplatePickerDialog(
            templates = templates,
            selected = template?.id ?: templateId,
            onPick = {
                onTemplate(it)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("创建工作区", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Ui.s)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("工作区名字") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (name.isNotEmpty() && template != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
                        Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        TemplateBadge(template.badge, template.accent)
                    }
                }
                Text(
                    if (name.isEmpty() || name !in taken) {
                        "名字会成为它在磁盘上的目录名。用「调起 SAF」复制一个已有文件夹时，名字留空就用文件夹名。"
                    } else {
                        "已经有同名工作区了，换一个。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                template?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onSaf(name) }) { Text("调起 SAF 导入已有文件夹") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotEmpty() && name !in taken) {
                Text("创建")
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { picking = true }) {
                    Text("模板：${template?.title ?: "空白"}")
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

@Composable
private fun TemplatePickerDialog(
    templates: List<com.cataiyst.plugin.ProjectTemplateContribution>,
    selected: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("项目模板", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Ui.s)) {
                templates.forEach { template ->
                    val active = template.id == selected
                    Surface(
                        onClick = { onPick(template.id) },
                        shape = RoundedCornerShape(Ui.m),
                        color = if (active) scheme.primaryContainer else scheme.surfaceContainerLow,
                        contentColor = if (active) scheme.onPrimaryContainer else scheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.padding(horizontal = Ui.m, vertical = Ui.s),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
                                Text(template.title, style = MaterialTheme.typography.titleSmall)
                                if (template.badge.isNotBlank()) TemplateBadge(template.badge, template.accent)
                            }
                            Text(
                                template.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (active) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/**
 * The console glyph, drawn on the same 24dp grid and 2dp stroke as the Material icons beside it.
 *
 * A monospace ">_" set as text never lines up with a real icon: it is taller, sits on a different
 * baseline and changes size with the font scale. This is a shape, so it stays put.
 */
@Composable
private fun ConsoleIcon(color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(24.dp)) {
        val stroke = 2.dp.toPx()
        val corner = 3.dp.toPx()
        // Screen: 20x16 inside the 24dp icon box, like Material's terminal outline.
        drawRoundRect(
            color = color,
            topLeft = androidx.compose.ui.geometry.Offset(stroke, size.height * 0.18f),
            size = androidx.compose.ui.geometry.Size(size.width - stroke * 2, size.height * 0.64f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
        )
        val prompt = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.28f, size.height * 0.40f)
            lineTo(size.width * 0.42f, size.height * 0.50f)
            lineTo(size.width * 0.28f, size.height * 0.60f)
        }
        drawPath(
            path = prompt,
            color = color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.50f, size.height * 0.64f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.72f, size.height * 0.64f),
            strokeWidth = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

/** How long a project has been sitting is the one reason to read the list before opening one. */
private fun openedAgo(at: Long, now: Long = System.currentTimeMillis()): String {
    val since = (now - at).coerceAtLeast(0L)
    val minutes = since / 60_000L
    val hours = since / 3_600_000L
    val days = since / 86_400_000L
    return when {
        minutes < 1 -> "刚刚打开"
        minutes < 60 -> "$minutes 分钟前"
        hours < 24 -> "$hours 小时前"
        days == 1L -> "昨天"
        else -> "$days 天前"
    }
}
