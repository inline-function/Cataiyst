package com.cataiyst.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The drawer's tool pages outlive the drawer.
 *
 * A drawer closed by a swipe should not kill a running build, forget half a commit message or
 * throw away a diff the person was reading. Both hosts therefore live at the shell level and the
 * panel only renders their state; closing the panel just stops compositing it.
 */

private const val TRANSCRIPT_LIMIT = 256_000
private const val HISTORY_LIMIT = 12

internal class TerminalHost(
    private val context: Context,
    private val root: File,
) {
    private val prefs = context.getSharedPreferences("terminal-history", Context.MODE_PRIVATE)

    var transcript by mutableStateOf("")
        private set
    var started by mutableStateOf(false)
        private set
    var history by mutableStateOf(readHistory())
        private set
    var generation by mutableStateOf(0)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: GuestSession? = null
    private var starting = false

    /** Start the shell if the runtime is installed; idempotent, so both the page and a retry use it. */
    fun start() {
        if (starting || session?.alive == true) return
        if (!LinuxConsole.ready(context)) return
        session?.close()
        session = null
        starting = true
        generation++
        scope.launch {
            val fresh = withContext(Dispatchers.IO) {
                runCatching { LinuxConsole.session(context, root) { chunk -> append(chunk) } }.getOrNull()
            }
            starting = false
            if (fresh == null) {
                started = false
                append("无法启动 shell，检查运行环境后重试。\n")
                return@launch
            }
            session = fresh
            started = true
            fresh.pump()
        }
    }

    fun restart() {
        session?.close()
        session = null
        transcript = ""
        started = false
        start()
    }

    fun clear() {
        transcript = ""
    }

    fun send(line: String) {
        val text = line.trim()
        if (text.isEmpty()) return
        remember(text)
        val live = session?.takeIf { it.alive } ?: return
        live.send(text)
    }

    fun stop() {
        session?.close()
        session = null
        started = false
    }

    fun close() {
        stop()
        scope.cancel()
    }

    private fun append(chunk: String) {
        val merged = transcript + chunk
        transcript = if (merged.length <= TRANSCRIPT_LIMIT) {
            merged
        } else {
            val kept = merged.takeLast(TRANSCRIPT_LIMIT)
            kept.substringAfter('\n', kept)
        }
    }

    private fun remember(command: String) {
        val next = (listOf(command) + history.filterNot { it == command }).take(HISTORY_LIMIT)
        history = next
        prefs.edit().putString("root:${root.absolutePath}", next.joinToString("\u0000")).apply()
    }

    private fun readHistory(): List<String> = prefs
        .getString("root:${root.absolutePath}", "")
        .orEmpty()
        .split('\u0000')
        .filter { it.isNotBlank() }
        .take(HISTORY_LIMIT)
}

/** A transient line above the commit card; the page decides the colour from [ok]. */
internal data class RepoNotice(val message: String, val ok: Boolean)

/**
 * The project's task list and the last run, kept at shell level for the same reason the terminal
 * is: closing the drawer must not kill a build or throw away its output.
 */
internal class TaskHost(
    private val context: Context,
    private val workspace: Workspace,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var tasks by mutableStateOf<List<com.cataiyst.plugin.TemplateTask>>(emptyList())
        private set
    var runningId by mutableStateOf<String?>(null)
        private set
    var output by mutableStateOf("")
        private set
    var lastTitle by mutableStateOf("")
        private set
    var exit by mutableStateOf<Int?>(null)
        private set
    var ms by mutableStateOf(0L)
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    fun refresh() {
        tasks = Templates.tasks(workspace.root)
    }

    fun run(task: com.cataiyst.plugin.TemplateTask) {
        if (runningId != null) return
        val caller = "task:${workspace.root.absolutePath}"
        scope.launch {
            runningId = task.id
            lastTitle = task.title
            output = ""
            notice = null
            val probe = withContext(Dispatchers.IO) {
                GuestExec.run(context, caller, workspace.root, task.command, 180)
            }
            output = probe.output.trim()
            exit = probe.exit
            ms = probe.ms
            runningId = null
            if (!probe.passed) {
                notice = when {
                    probe.stopped -> "已停止"
                    probe.exit == null -> "超时，已掐断"
                    else -> "退出码 ${probe.exit}"
                }
            }
        }
    }

    fun stop() {
        GuestExec.stop("task:${workspace.root.absolutePath}")
    }

    fun close() = scope.cancel()
}

internal class RepoHost(context: Context, val root: File) {

    private val service = GitService(context, root)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var snapshot by mutableStateOf<GitService.Snapshot?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
    var notice by mutableStateOf<RepoNotice?>(null)
        private set
    var expandedPath by mutableStateOf<String?>(null)
        private set
    var diff by mutableStateOf("")
        private set
    var diffLoading by mutableStateOf(false)
        private set
    var expandedCommit by mutableStateOf<String?>(null)
        private set
    var patch by mutableStateOf("")
        private set
    var patchLoading by mutableStateOf(false)
        private set

    private var noticeJob: Job? = null

    fun refresh() {
        if (busy) return
        scope.launch {
            busy = true
            snapshot = runCatching {
                withContext(Dispatchers.IO) { service.snapshot() }
            }.getOrNull()
            busy = false
            loaded = true
        }
    }

    fun stage(path: String) = operate({ service.stage(path) }, "已暂存 $path")
    fun unstage(path: String) = operate({ service.unstage(path) }, "已取消暂存 $path")
    fun stageAll() = operate({ service.stageAll() }, "已暂存全部改动")
    fun unstageAll() = operate({ service.unstageAll() }, "已取消全部暂存")

    fun commit() {
        val text = message.trim()
        if (text.isEmpty()) return
        operate({ service.commit(text) }, "已提交") { message = "" }
    }

    fun initRepo() = operate({ service.init() }, "仓库已初始化")

    fun toggleDiff(path: String) {
        if (expandedPath == path) {
            expandedPath = null
            return
        }
        expandedPath = path
        diff = ""
        diffLoading = true
        scope.launch {
            val text = withContext(Dispatchers.IO) { service.diff(path) }
            if (expandedPath == path) {
                diff = text
                diffLoading = false
            }
        }
    }

    fun toggleCommit(hash: String) {
        if (expandedCommit == hash) {
            expandedCommit = null
            return
        }
        expandedCommit = hash
        patch = ""
        patchLoading = true
        scope.launch {
            val text = withContext(Dispatchers.IO) { service.showCommit(hash) }
            if (expandedCommit == hash) {
                patch = text
                patchLoading = false
            }
        }
    }

    private fun operate(
        block: suspend () -> Probe,
        success: String,
        then: () -> Unit = {},
    ) {
        if (busy) return
        scope.launch {
            busy = true
            val probe = runCatching {
                withContext(Dispatchers.IO) { block() }
            }.getOrElse { Probe("git", -1, it.message ?: it.javaClass.simpleName, 0) }
            busy = false
            if (probe.passed) then()
            show(
                if (probe.passed) RepoNotice(success, true)
                else RepoNotice(
                    probe.output.lineSequence().lastOrNull { it.isNotBlank() } ?: "git 没有返回原因",
                    false,
                ),
            )
            val next = withContext(Dispatchers.IO) { service.snapshot() }
            snapshot = next
            // An open diff must follow the file into its new group; if the file just left the
            // working tree, keeping the panel open would show a patch for something gone.
            val open = expandedPath
            if (open != null) {
                if (next.entries.none { it.path == open }) {
                    expandedPath = null
                } else {
                    diff = withContext(Dispatchers.IO) { service.diff(open) }
                }
            }
        }
    }

    private fun show(next: RepoNotice) {
        notice = next
        noticeJob?.cancel()
        noticeJob = scope.launch {
            delay(3200)
            notice = null
        }
    }

    fun close() = scope.cancel()
}
