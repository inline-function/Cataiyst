package com.cataiyst.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One command, its output, and a stop that actually stops.
 *
 * The command lives in `.cataiyst/run` inside the workspace: it travels with the project, the
 * a caller can read it, and it is one line a person can edit by hand. Nothing here parses ANSI —
 * the guest is started with a dumb terminal, so what arrives is what is shown.
 */
@Composable
internal fun OutputPage(workspace: Workspace) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val caller = remember(workspace.root) { "run:${workspace.root.name}" }

    var command by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(workspace.root) {
        command = withContext(Dispatchers.IO) { workspace.readText(CONFIG_PATH) }.orEmpty().trim()
    }

    fun save() {
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { workspace.writeText(CONFIG_PATH, command.trim() + "\n") }
            notice = outcome.message
        }
    }

    fun run() {
        if (command.isBlank()) {
            notice = "先写一条命令"
            return
        }
        scope.launch {
            running = true
            notice = null
            output = ""
            val probe = withContext(Dispatchers.IO) {
                GuestExec.run(context, caller, workspace.root, command.trim(), 60)
            }
            output = buildString {
                append(probe.output.trim())
                if (isNotEmpty()) append('\n')
                append(
                    when {
                        probe.stopped -> "(已停止)"
                        probe.exit == null -> "(超时掐断)"
                        else -> "(退出码 ${probe.exit})"
                    },
                )
            }
            running = false
        }
    }

    Column(Modifier.fillMaxSize().padding(Ui.m), verticalArrangement = Arrangement.spacedBy(Ui.s)) {
        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            placeholder = { Text("例如 ./gradlew test 或 git status") },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui.s),
        ) {
            TextButton(onClick = { save() }, enabled = !running) { Text("保存命令") }
            if (running) {
                TextButton(onClick = {
                    GuestExec.stop(caller)
                    running = false
                }) { Text("停止") }
            } else {
                TextButton(onClick = { run() }) { Text("运行") }
            }
            Text(
                if (running) "运行中…" else "写入 .cataiyst/run",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        notice?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = scheme.tertiary, maxLines = 2)
        }
        Surface(
            color = scheme.surfaceContainerHigh,
            shape = RoundedCornerShape(Ui.m),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            Text(
                output.ifBlank { "还没有输出。" },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = scheme.onSurface,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(Ui.s),
            )
        }
    }
}

private const val CONFIG_PATH = ".cataiyst/run"