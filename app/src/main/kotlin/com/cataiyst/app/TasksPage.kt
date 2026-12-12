package com.cataiyst.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cataiyst.editor.JetBrainsMono
import com.cataiyst.plugin.TemplateTask

/**
 * The template's tasks — run, check, build — with one output well underneath.
 *
 * The list is read from `.cataiyst/tasks.json`, so a person can add a task with the editor without
 * waiting for a new template, and a plugin template only has to seed that file.
 */
@Composable
internal fun TasksPage(host: TaskHost, lsp: LspHost?) {
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(host) { host.refresh() }

    if (host.tasks.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(Ui.l), contentAlignment = Alignment.Center) {
            ToolCard {
                Text("还没有任务", style = MaterialTheme.typography.titleMedium)
                Text(
                    "在项目里新建 ${TASKS_PATH}，写上标题和命令，刷新后就会出现。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    TASKS_PATH,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMono,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Ui.l, top = Ui.s, end = Ui.l, bottom = Ui.xl),
        verticalArrangement = Arrangement.spacedBy(Ui.m),
    ) {
        item("tasks") {
            ToolCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("任务", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    LspChip(lsp)
                }
                host.tasks.forEach { task ->
                    TaskRow(
                        task = task,
                        running = host.runningId == task.id,
                        idle = host.runningId == null,
                        onRun = { host.run(task) },
                        onStop = { host.stop() },
                    )
                }
            }
        }

        if (host.runningId != null || host.output.isNotBlank() || host.exit != null || host.notice != null) {
            item("output") {
                ToolCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            host.lastTitle.ifBlank { "输出" },
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (host.runningId != null) {
                            LoadingIndicator(modifier = Modifier.size(18.dp), color = scheme.primary)
                        } else {
                            ExitChip(host.exit, host.ms, host.notice)
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 360.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.surfaceContainerLowest,
                    ) {
                        Text(
                            host.output.ifBlank {
                                if (host.runningId != null) "运行中…" else "没有输出。"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(Ui.m),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    task: TemplateTask,
    running: Boolean,
    idle: Boolean,
    onRun: () -> Unit,
    onStop: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ui.m),
    ) {
        Surface(
            shape = CircleShape,
            color = if (running) scheme.secondaryContainer else scheme.surfaceContainerHigh,
            contentColor = if (running) scheme.onSecondaryContainer else scheme.primary,
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (running) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(task.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                task.command,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMono,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Button(
            onClick = if (running) onStop else onRun,
            enabled = running || idle,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.height(40.dp),
        ) {
            Text(if (running) "停止" else "运行")
        }
    }
}

@Composable
private fun LspChip(lsp: LspHost?) {
    if (lsp == null) return
    val scheme = MaterialTheme.colorScheme
    val (text, color) = when (lsp.status) {
        LspHost.Status.Ready -> "LSP 已连接" to diffAddedColor()
        LspHost.Status.Starting -> "LSP 启动中" to scheme.tertiary
        LspHost.Status.Failed -> "LSP 失败" to scheme.error
        LspHost.Status.Stopped -> "LSP 已停止" to scheme.onSurfaceVariant
        LspHost.Status.Idle -> "LSP 待启动" to scheme.onSurfaceVariant
    }
    Surface(shape = CircleShape, color = color.copy(alpha = 0.14f), contentColor = color) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = Ui.s, vertical = 2.dp),
        )
    }
}

@Composable
private fun ExitChip(exit: Int?, ms: Long, notice: String?) {
    val scheme = MaterialTheme.colorScheme
    val ok = exit == 0
    val color = when {
        notice != null -> scheme.error
        ok -> diffAddedColor()
        else -> scheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        contentColor = color,
    ) {
        Row(
            Modifier.padding(horizontal = Ui.s, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                notice ?: "退出 ${exit ?: "?"}",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
            if (ms > 0) {
                Text("· ${if (ms < 1000) "${ms}ms" else "${ms / 1000}s"}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
