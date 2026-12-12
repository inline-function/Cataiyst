package com.cataiyst.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cataiyst.plugin.PluginManifest
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Installed plugins as cards, and one page per plugin.
 *
 * A card answers the two questions you have at a glance: what is this, and is it on. A tap opens
 * the plugin's own page; the switch and the removal live behind the corner menu so the card itself
 * stays a name and a sentence.
 */
@Composable
internal fun PluginsScreen(onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val generation = PluginHost.generation
    val loaded = remember(context, generation) { PluginHost.get(context) }
    var openId by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var uninstallFor by remember { mutableStateOf<PluginManifest?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(2600)
            notice = null
        }
    }

    fun setEnabled(manifest: PluginManifest, enabled: Boolean) {
        PluginState.setEnabled(context, manifest.id, enabled)
        PluginAudit.enabled(context, manifest.id, enabled)
        PluginHost.reload(context)
        menuFor = null
        notice = if (enabled) "已启用 ${manifest.id}" else "已停用 ${manifest.id}"
    }

    val open = openId?.let { loaded.manifests[it] }
    BackHandler(enabled = open != null) { openId = null }

    if (open != null) {
        PluginDetailPage(
            manifest = open,
            enabled = open.id !in loaded.disabled,
            onBack = { openId = null },
            onToggle = { setEnabled(open, it) },
            onUninstall = { uninstallFor = open },
        )
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .statusBarsPadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Ui.m, vertical = Ui.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier
                        .size(Ui.chip)
                        .clip(RoundedCornerShape(Ui.m))
                        .clickable(onClick = onBack),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = scheme.onSurface)
                }
                Text(
                    "插件",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(start = Ui.s),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${loaded.installed} 个 · ${loaded.disabled.size} 个停用",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            notice?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.primary,
                    modifier = Modifier.padding(horizontal = Ui.m, vertical = Ui.xs),
                )
            }

            if (loaded.manifests.isEmpty()) {
                Surface(
                    color = scheme.surfaceContainerLow,
                    shape = RoundedCornerShape(Ui.l),
                    modifier = Modifier.fillMaxWidth().padding(Ui.m),
                ) {
                    Text(
                        "还没有安装插件。zip 安装入口在 设置 → 插件；装好的会出现在这里。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(Ui.l),
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Ui.m, end = Ui.m, top = Ui.s, bottom = Ui.xl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Ui.m),
                ) {
                    items(loaded.manifests.values.sortedBy { it.id }, key = { it.id }) { manifest ->
                        Box(Modifier.animateItem()) {
                            PluginCard(
                                manifest = manifest,
                                enabled = manifest.id !in loaded.disabled,
                                builtIn = BuiltinPlugins.isBuiltin(manifest.id),
                                menuOpen = menuFor == manifest.id,
                                onOpen = { openId = manifest.id },
                                onMenu = { menuFor = manifest.id },
                                onDismissMenu = { menuFor = null },
                                onToggle = { setEnabled(manifest, manifest.id in loaded.disabled) },
                                onUninstall = { uninstallFor = manifest },
                            )
                        }
                    }
                }
            }
        }
    }

    uninstallFor?.let { manifest ->
        AlertDialog(
            onDismissRequest = { uninstallFor = null },
            title = { Text("卸载 ${manifest.id}？") },
            text = { Text("插件文件会被删除，它贡献的标签、面板和命令随即消失。已经打开的标签不会替你保存。") },
            confirmButton = {
                TextButton(onClick = {
                    uninstallFor = null
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            File(context.filesDir, "plugins/${manifest.id}").deleteRecursively()
                        }
                        PluginState.forget(context, manifest.id)
                        PluginAudit.uninstalled(context, manifest.id)
                        PluginHost.reload(context)
                        openId = null
                        notice = "已卸载 ${manifest.id}"
                    }
                }) { Text("卸载", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { uninstallFor = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun PluginCard(
    manifest: PluginManifest,
    enabled: Boolean,
    builtIn: Boolean,
    menuOpen: Boolean,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onToggle: () -> Unit,
    onUninstall: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onOpen,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(Ui.l),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(Ui.l),
            verticalAlignment = Alignment.Top,
        ) {
            // The stripe is the state: blue while the plugin is live, red once it is off.
            AccentBar(pluginStateColor(enabled))
            Column(
                Modifier.weight(1f).padding(start = Ui.m),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    manifest.id,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    descriptionOf(manifest),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Box {
                if (builtIn) {
                    Text(
                        "内置",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Ui.s, end = Ui.s),
                    )
                } else {
                    IconButton(onClick = onMenu) {
                        Icon(Icons.Default.MoreVert, contentDescription = "更多", tint = scheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = onDismissMenu) {
                        DropdownMenuItem(
                            text = { Text(if (enabled) "停用" else "启用") },
                            onClick = {
                                onDismissMenu()
                                onToggle()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("卸载", color = scheme.error) },
                            onClick = {
                                onDismissMenu()
                                onUninstall()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginDetailPage(
    manifest: PluginManifest,
    enabled: Boolean,
    onBack: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onUninstall: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val builtIn = BuiltinPlugins.isBuiltin(manifest.id)
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Ui.m, vertical = Ui.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier
                    .size(Ui.chip)
                    .clip(RoundedCornerShape(Ui.m))
                    .clickable(onClick = onBack),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = scheme.onSurface)
            }
            Text(
                manifest.id,
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier.padding(start = Ui.s),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = Ui.xl),
        ) {
            // Identity: the same stripe and name the card showed, plus the full description.
            Surface(
                color = scheme.surfaceContainerLow,
                shape = RoundedCornerShape(Ui.l),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.m),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(Ui.l),
                    verticalAlignment = Alignment.Top,
                ) {
                    AccentBar(pluginStateColor(enabled))
                    Column(
                        Modifier.weight(1f).padding(start = Ui.m),
                        verticalArrangement = Arrangement.spacedBy(Ui.xs),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                manifest.id,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            StatusChip(enabled)
                        }
                        Text(
                            manifest.description.ifBlank { "这个插件没有写描述。" },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            DetailSection("状态") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Ui.l, vertical = Ui.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(if (builtIn) "随应用提供" else "启用", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (builtIn) "内置支持不可停用或卸载；它随应用升级。"
                            else "关掉后它的标签、面板和命令不再出现；文件保留，可以随时开回来。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    if (!builtIn) {
                        Switch(checked = enabled, onCheckedChange = onToggle)
                    }
                }
            }

            DetailSection("关于") {
                DetailRow("版本", "v${manifest.version} · API ${manifest.api}")
                DetailRow(
                    "贡献",
                    "${manifest.contributes.tabs.size} 标签 · " +
                        "${manifest.contributes.panels.size} 面板 · " +
                        "${manifest.contributes.commands.size} 命令",
                )
                DetailRow(
                    "权限",
                    if (manifest.permissions.isEmpty()) "不申请额外权限"
                    else manifest.permissions.joinToString("、"),
                )
            }

            if (!builtIn) {
                Surface(
                    color = scheme.surfaceContainerLow,
                    shape = RoundedCornerShape(Ui.l),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.m, vertical = Ui.m),
                ) {
                    Text(
                        "卸载插件",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onUninstall)
                            .padding(horizontal = Ui.l, vertical = Ui.m),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailSection(title: String, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = Ui.l)) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Ui.m + Ui.s, bottom = Ui.xs),
        )
        Surface(
            color = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
            shape = RoundedCornerShape(Ui.l),
            modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.m),
        ) {
            Column(Modifier.padding(vertical = Ui.xs)) { content() }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Ui.l, vertical = Ui.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurface,
            modifier = Modifier.width(64.dp),
        )
        Text(value, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

@Composable
private fun StatusChip(enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val on = pluginStateColor(true)
    Surface(
        color = if (enabled) on.copy(alpha = 0.16f) else scheme.errorContainer,
        contentColor = if (enabled) on else scheme.onErrorContainer,
        shape = CircleShape,
    ) {
        Text(
            if (enabled) "已启用" else "已停用",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = Ui.s, vertical = 2.dp),
        )
    }
}

/** The card promises one short paragraph, so a longer description is cut with an ellipsis. */
private fun descriptionOf(manifest: PluginManifest): String {
    val raw = manifest.description.ifBlank { "这个插件没有写描述。" }
    return if (raw.length <= 100) raw else raw.take(99) + "…"
}