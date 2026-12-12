package com.cataiyst.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「本地服务」和「插件」两个分区在当前版本收起：服务、令牌、安装器等代码都还在，把这里改成
 * true 就按原样出现。
 */
private const val SHOW_LOCAL_SERVER_AND_PLUGIN = false

/**
 * The third page of the shell: a quiet section label, then rows of `label left / value right`,
 * hairlines inside one rounded card. Every row here writes into a setting the IDE actually reads.
 */
@Composable
internal fun SettingsScreen(onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme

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
            Box(
                Modifier
                    .size(Ui.chip)
                    .clip(RoundedCornerShape(Ui.m))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = scheme.onSurface)
            }
            Text(
                "设置",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier.padding(start = Ui.s),
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = Ui.xl),
        ) {
            Section("编辑器") {
                SwitchRow(
                    "连字",
                    "关掉后 != => 这类字形按两个字符显示，方便逐字对齐。",
                    EditorSettings.ligatures,
                ) { EditorSettings.updateLigatures(it) }
                SwitchRow(
                    "编辑非工作区文件",
                    "关闭时，从文件页打开工作区外的文件只读；打开后才允许写回那个文件。",
                    EditorSettings.allowExternalEdit,
                ) { EditorSettings.updateAllowExternalEdit(it) }
                SwitchRow(
                    "弹性光标",
                    "开启时光标移动用弹簧动画（轻微过冲后落定）；关闭时直接显示在目标位置，不带动画。",
                    EditorSettings.elasticCaret,
                ) { EditorSettings.updateElasticCaret(it) }
                SwitchRow(
                    "符号栏完整显示",
                    "开启后符号自动换行成多行；关闭时保持单行，超出部分左右滑动。",
                    EditorSettings.symbolBarFull,
                ) { EditorSettings.updateSymbolBarFull(it) }
                SwitchRow(
                    "符号栏控制符",
                    "在符号栏上方加一行控制符（Tab、Ctrl、Alt、Shift、Esc、方向键），不与符号同排。",
                    EditorSettings.symbolControls,
                ) { EditorSettings.updateSymbolControls(it) }
                SwitchRow(
                    "控制键快捷键悬浮窗",
                    "按住或点按 Ctrl/Alt/Shift 时，在控制键栏上方显示对应快捷键；关闭后只切换修饰状态。",
                    EditorSettings.shortcutOverlay,
                ) { EditorSettings.updateShortcutOverlay(it) }
            }

            ShortcutSection()

            Section("运行环境") {
                ShizukuRow()
                ShizukuSelfTestRow()
                LinuxSpikeSection()
            }

            if (SHOW_LOCAL_SERVER_AND_PLUGIN) {
                Section("本地服务") {
                    LocalServerSection()
                }

                Section("插件") {
                    PluginSection()
                }
            }
        }
    }
}

@Composable
private fun PluginSection() {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var loaded by remember { mutableStateOf(PluginHost.get(context)) }
    ValueRow("插件目录", File(context.filesDir, "plugins").absolutePath, mono = true)
    ValueRow(
        "已加载",
        "${loaded.installed} 个目录 · ${loaded.tabs.size} 个标签类型 · ${loaded.panels.size} 个面板" +
            if (loaded.disabled.isEmpty()) "" else " · ${loaded.disabled.size} 个停用",
    )
    loaded.rejected.forEach { reason -> ValueRow("未加载", reason) }
    // A chord a plugin wants that a built-in already owns will never fire; saying so is cheaper
    // than watching a key do nothing and wondering why.
    val keyConflicts = remember(loaded) {
        com.cataiyst.plugin.Keybindings.conflicts(
            com.cataiyst.plugin.Keybindings.of(loaded.manifests.values),
            setOf(
                "ctrl+z", "ctrl+y", "ctrl+a", "ctrl+c", "ctrl+x", "ctrl+v", "ctrl+s",
                "ctrl+f", "ctrl+g", "ctrl+p", "ctrl+backspace", "ctrl+delete",
                "ctrl+.", "ctrl+shift+.",
            ),
        )
    }
    if (keyConflicts.isNotEmpty()) ValueRow("键位冲突（内置优先）", keyConflicts.joinToString())
    loaded.manifests.values.forEach { manifest ->
        ValueRow(manifest.id, "v${manifest.version}")
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Ui.l, vertical = Ui.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "放好插件后点右侧重新读取，不用重启",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            loaded = PluginHost.reload(context)
            PluginAudit.reloaded(context, loaded.tabs.size, loaded.panels.size)
        }) { Text("重新加载") }
    }

    var notice by remember { mutableStateOf<String?>(null) }
    // A picked zip waits here, with its manifest, until the user confirms the permissions.
    var pending by remember {
        mutableStateOf<Pair<File, com.cataiyst.plugin.PluginManifest>?>(null)
    }
    val scope = rememberCoroutineScope()

    fun install(temp: File, manifest: com.cataiyst.plugin.PluginManifest) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                PluginInstaller.install(temp, File(context.filesDir, "plugins"))
            }
            notice = when (result) {
                is PluginInstaller.Result.Ok -> {
                    PluginAudit.installed(context, result.installed.id, manifest.version, manifest.permissions)
                    "已安装 ${result.installed.id}（${result.installed.tabs} 标签 / ${result.installed.panels} 面板）"
                }
                is PluginInstaller.Result.Failed -> {
                    PluginAudit.rejected(context, result.reason)
                    "安装失败：${result.reason}"
                }
            }
            if (result is PluginInstaller.Result.Ok) loaded = PluginHost.reload(context)
            temp.delete()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val temp = File(context.cacheDir, "plugin-install.zip")
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        temp.outputStream().use { input.copyTo(it) }
                    } != null
                }.getOrDefault(false)
            }
            if (!copied) {
                notice = "读取安装包失败"
                return@launch
            }
            when (val inspected = withContext(Dispatchers.IO) { PluginInstaller.inspect(temp) }) {
                is com.cataiyst.plugin.ManifestResult.Accepted -> pending = temp to inspected.manifest
                is com.cataiyst.plugin.ManifestResult.Rejected -> {
                    notice = "不能安装：${inspected.reason}"
                    PluginAudit.rejected(context, inspected.reason)
                    temp.delete()
                }
            }
        }
    }

    pending?.let { (temp, manifest) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("安装 ${manifest.id}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Ui.xs)) {
                    Text("版本 ${manifest.version} · API ${manifest.api}")
                    if (manifest.permissions.isEmpty()) {
                        Text("不申请额外权限")
                    } else {
                        Text("申请权限")
                        manifest.permissions.forEach { Text("· $it") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    install(temp, manifest)
                }) { Text("安装") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pending = null
                    temp.delete()
                }) { Text("取消") }
            },
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Ui.l, vertical = Ui.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            notice ?: "安装包需包含 plugin.json（zip）",
            style = MaterialTheme.typography.bodySmall,
            color = if (notice != null) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            picker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
        }) { Text("从 zip 安装") }
    }
}

/**
 * Shortcut list and editor. The chord is entered as text rather than captured from the hardware
 * keyboard: a phone without an external keyboard still has to be able to add one, and the same
 * canonical strings are what manifests use.
 */
@Composable
private fun ShortcutSection() {
    val scheme = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf<ShortcutBinding?>(null) }
    val bindings = ShortcutRegistry.bindings

    Section("快捷键") {
        bindings.forEach { binding ->
            RowFrame(onClick = { editing = binding }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(binding.title, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${binding.chord.id} · ${shortcutKindLabel(binding.type)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { ShortcutRegistry.remove(binding.id) }) {
                        Text("删除", color = scheme.error)
                    }
                }
            }
        }
        RowFrame {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (bindings.isEmpty()) "还没有快捷键。" else "共 ${bindings.size} 个快捷键",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { editing = newShortcut() }) { Text("添加") }
                TextButton(onClick = { ShortcutRegistry.reset() }) { Text("恢复默认") }
            }
        }
    }

    editing?.let { binding ->
        ShortcutEditor(
            initial = binding,
            onDismiss = { editing = null },
            onSave = {
                ShortcutRegistry.upsert(it)
                editing = null
            },
        )
    }
}

private fun shortcutKindLabel(type: ShortcutActionType): String = when (type) {
    ShortcutActionType.Ide -> "IDE 操作"
    ShortcutActionType.Shell -> "Shell"
    ShortcutActionType.Script -> "JS"
    ShortcutActionType.Plugin -> "插件命令"
}

private fun newShortcut(): ShortcutBinding = ShortcutBinding(
    id = "user.${System.currentTimeMillis()}",
    title = "新快捷键",
    chord = com.cataiyst.plugin.Keybindings.parse("ctrl+shift+p")!!,
    type = ShortcutActionType.Ide,
    payload = "save",
)

@Composable
private fun ShortcutEditor(
    initial: ShortcutBinding,
    onDismiss: () -> Unit,
    onSave: (ShortcutBinding) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var title by remember(initial.id) { mutableStateOf(initial.title) }
    var chord by remember(initial.id) { mutableStateOf(initial.chord.id) }
    var payload by remember(initial.id) { mutableStateOf(initial.payload) }
    var type by remember(initial.id) { mutableStateOf(initial.type) }
    val parsed = com.cataiyst.plugin.Keybindings.parse(chord)
    val duplicate = parsed?.let { candidate ->
        ShortcutRegistry.bindings.firstOrNull { it.id != initial.id && it.chord.id == candidate.id }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.builtIn) "编辑快捷键" else "快捷键") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Ui.s)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = chord,
                    onValueChange = { chord = it },
                    label = { Text("按键，例如 ctrl+shift+p") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Ui.xs)) {
                    ShortcutActionType.entries.forEach { kind ->
                        TextButton(onClick = { type = kind }) {
                            Text(
                                shortcutKindLabel(kind),
                                color = if (kind == type) scheme.primary else scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = payload,
                    onValueChange = { payload = it },
                    label = {
                        Text(
                            when (type) {
                                ShortcutActionType.Ide -> "IDE 动作 id（如 save、closeTab）"
                                ShortcutActionType.Shell -> "Shell 命令"
                                ShortcutActionType.Script -> "JS 代码"
                                ShortcutActionType.Plugin -> "插件命令 id"
                            },
                        )
                    },
                    minLines = if (type == ShortcutActionType.Script) 3 else 1,
                    modifier = Modifier.fillMaxWidth(),
                )
                val problem = when {
                    parsed == null -> "按键格式不正确。"
                    duplicate != null -> "按键已被「${duplicate.title}」占用。"
                    payload.isBlank() -> "动作内容不能为空。"
                    else -> null
                }
                problem?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && duplicate == null && payload.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(
                            title = title.ifBlank { initial.title },
                            chord = parsed ?: initial.chord,
                            type = type,
                            payload = payload,
                        ),
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * A category: a quiet uppercase-ish label, then its rows in one rounded card.
 *
 * The card, not a rule under every row, is what separates groups. A divider between every line
 * turned the page into a long table; a card lets a group end where it ends.
 */
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = Ui.s)) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(start = Ui.m + Ui.s, top = Ui.l, bottom = Ui.xs),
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
private fun RowFrame(
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .pressBounce(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(),
                            onClick = onClick,
                        )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = Ui.l, vertical = Ui.m),
    ) {
        content()
    }
}

@Composable
private fun Chevron() {
    Icon(
        Icons.Default.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.padding(start = Ui.xs).size(18.dp),
    )
}

@Composable
private fun ValueRow(label: String, value: String, mono: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    RowFrame {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                // Weighted, not merely padded: an unweighted long value measured at its intrinsic
                // width and squeezed the label to zero.
                modifier = Modifier.weight(1f).padding(start = Ui.m),
            )
        }
    }
}

@Composable
private fun SwitchRow(label: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    RowFrame {
        // The whole row is the switch: a setting whose only touch target is the 40dp toggle is a
        // row that looks tappable and is not.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

/** The Shizuku gate: shows what the user already granted, and asks when they tap an un-granted row. */
@Composable
private fun ShizukuRow() {
    val scheme = MaterialTheme.colorScheme
    val granted = ShizukuState.granted
    val alive = ShizukuState.serviceAlive
    RowFrame(onClick = { ShizukuState.request() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Shizuku 权限", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                Text(
                    "给 Cataiyst shell 级权限（需要 Shizuku 服务在运行）。未授权时点这一行弹出授权对话框。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Text(
                when {
                    granted -> "已授权"
                    alive -> "未授权"
                    else -> "服务未运行"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Ui.m),
            )
            Chevron()
        }
    }
}

/**
 * A one-tap proof that the shell channel works: the command is the smallest one that still proves
 * a process was really started under Shizuku's uid.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShizukuSelfTestRow() {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    RowFrame(onClick = {
        if (running) return@RowFrame
        running = true
        result = null
        scope.launch {
            val probe = ShizukuExec.run("id -u; echo ok", 10)
            result = if (probe.exit == 0) {
                "uid ${probe.output.lineSequence().firstOrNull().orEmpty()} · ${probe.output.trim().take(80)}"
            } else {
                probe.output.trim().take(140)
            }
            running = false
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("测试 Shizuku", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                Text(
                    result ?: "跑一条 `id -u; echo ok`，确认 shell 通道真的能起进程。",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result == null) scheme.onSurfaceVariant else scheme.primary,
                )
            }
            if (running) LoadingIndicator(modifier = Modifier.size(20.dp), color = scheme.primary)
        }
    }
}

/**
 * The local server's switches. Two of them widen what a token can do, so each says exactly what
 * it removes: the workspace boundary, or the refusal to run code.
 */
@Composable
private fun LocalServerSection() {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val config = remember { ServerConfig.get(context) }
    val clipboard = LocalClipboardManager.current
    var enabled by remember { mutableStateOf(config.enabled) }
    var port by remember { mutableStateOf(config.port) }
    var outside by remember { mutableStateOf(config.allowOutsideWorkspace) }
    var exec by remember { mutableStateOf(config.allowExec) }
    var token by remember { mutableStateOf(config.token) }
    var editingPort by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun restart() {
        if (!enabled) return
        scope.launch {
            IdeServerService.stop(context)
            kotlinx.coroutines.delay(250)
            IdeServerService.start(context)
        }
    }

    SwitchRow(
        "启动本地 HTTP 服务",
        "只监听 127.0.0.1；电脑用 adb forward tcp:$port tcp:$port 访问。开启后保持前台服务。",
        enabled,
    ) { on ->
        enabled = on
        config.enabled = on
        if (on) IdeServerService.start(context) else IdeServerService.stop(context)
    }

    ValueRow("地址", "http://127.0.0.1:$port", mono = true)

    RowFrame(onClick = { editingPort = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("端口", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, modifier = Modifier.weight(1f))
            Text("$port", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Chevron()
        }
    }

    ValueRow("令牌", "Bearer " + token.take(8) + "…", mono = true)

    Row(
        Modifier.fillMaxWidth().padding(horizontal = Ui.l, vertical = Ui.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (copied) "已复制完整令牌" else "每个请求带 Authorization: Bearer <令牌>；X-Cataiyst-Client 标明来源。",
            style = MaterialTheme.typography.bodySmall,
            color = if (copied) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            clipboard.setText(AnnotatedString(token))
            copied = true
        }) { Text("复制") }
        TextButton(onClick = {
            token = config.rotateToken()
            copied = false
            restart()
        }) { Text("重置") }
    }

    SwitchRow(
        "允许工作区外路径",
        "关闭时，文件和编辑接口只能落在项目目录里；打开后仍经过规范化，但能读写整台设备。",
        outside,
    ) { on ->
        outside = on
        config.allowOutsideWorkspace = on
    }

    SwitchRow(
        "允许 exec",
        "关闭时 /v1/exec 一律 403。打开后请求方可借这台机器里的 guest 跑单条命令，只挂它点名的项目目录。",
        exec,
    ) { on ->
        exec = on
        config.allowExec = on
    }

    RowFrame {
        Text(
            "GET /v1/health · /v1/projects · /v1/files · /v1/file · /v1/ui/state · /v1/git/status · /v1/events (SSE)。" +
                "PUT /v1/file；POST /v1/file/create｜delete｜rename、/v1/ui/tab｜close-tab｜activate｜panel｜files｜search、/v1/editor/open、/v1/exec。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }

    if (editingPort) {
        var draft by remember { mutableStateOf(port.toString()) }
        AlertDialog(
            onDismissRequest = { editingPort = false },
            title = { Text("监听端口") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.filter(Char::isDigit).take(5) },
                    singleLine = true,
                    label = { Text("1024–65535") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = draft.toIntOrNull()
                    if (value != null && value in 1024..65535) {
                        port = value
                        config.port = value
                        restart()
                    }
                    editingPort = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { editingPort = false }) { Text("取消") } },
        )
    }
}
