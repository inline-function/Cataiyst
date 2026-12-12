package com.cataiyst.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The built-in terminal: the same guest the spike proves, but held open and fed a line at a time.
 * There is no PTY on this build (no NDK), so it is a line-oriented shell — bash reads a command
 * from a pipe, writes the answer back, and the input field is where the next line is typed. The
 * command set is whatever ships as a fake native library, because at targetSdk 35 that is the only
 * place an ELF can still be exec'd from; for now that is bash, git, gzip and the multicall coreutils.
 */
internal object LinuxConsole {
    /** coreutils is one binary and dispatches on argv[0], so each tool name gets its own bind. */
    private val coreutilsTools = listOf(
        "ls", "cat", "mkdir", "rmdir", "rm", "mv", "cp", "ln", "chmod", "touch",
        "head", "tail", "wc", "echo", "uname", "id", "whoami", "date", "sleep", "seq",
        "env", "pwd", "basename", "dirname", "cut", "sort", "uniq", "tr", "tee", "du",
        "df", "stat", "realpath", "true", "false", "printf", "test",
    )
    private val singleTools = listOf("bash", "git", "gzip")

    /** The guest must be there before anything can run; the settings page unpacks it. */
    fun ready(context: Context): Boolean = LinuxRootfs.isUnpacked(context)

    /**
     * One of the guest's ELFs on this side of the wall. Every program the guest gets to exec ships
     * as a fake native library, because at targetSdk 35 `nativeLibraryDir` is the only directory the
     * installer fills that still allows an exec.
     */
    fun elf(context: Context, name: String): File =
        File(context.applicationInfo.nativeLibraryDir, "lib$name.so")

    /** Every program the guest gets to exec, bound over the baked name it was compiled against. */
    private fun binds(context: Context): List<String> =
        singleTools.map { "${elf(context, it).absolutePath}:$BAKED_PREFIX_BIN/$it" } +
            coreutilsTools.map { "${elf(context, "coreutils").absolutePath}:$BAKED_PREFIX_BIN/$it" }

    private fun command(context: Context, project: File?): List<String> =
        prootInvocation(context, binary = { elf(context, it) }, binds(context), project) +
            listOf("$BAKED_PREFIX_BIN/bash", "--noediting", "-i")

    /**
     * The same guest as the terminal, told to run one command and stop: the shape an outside package
     * borrows. It opens inside that project's own tree and nothing else is bound in, so a relative
     * path in a stranger's command has no sibling to walk up to. `HOME` stays `/tmp` on purpose —
     * a tool that writes its dotfiles should not litter the user's code.
     */
    fun oneShot(context: Context, script: String, project: File): List<String> =
        prootInvocation(
            context,
            binary = { elf(context, it) },
            binds = binds(context),
            project = project,
        ) + listOf("$BAKED_PREFIX_BIN/bash", "--noediting", "-lc", "cd $GUEST_WORK && $script")

    /** proot's own knobs and the shared libraries: identical for a held-open shell and a one-shot. */
    fun guestEnv(context: Context, env: MutableMap<String, String>) {
        env["LD_LIBRARY_PATH"] = File(LinuxRootfs.prefix(context), "lib").absolutePath
        prootEnv(env, elf(context, "prootloader"), LinuxRootfs.root(context))
    }

    /**
     * [project] is the directory the shell starts in and the only project tree it can reach. The
     * drawer passes the open workspace, so the prompt begins where the files are instead of at the
     * rootfs, and a sibling project is not one `cd ..` away.
     */
    /**
     * A long-lived program in the guest: same binds and environment as the terminal, but the caller
     * keeps stdin/stdout for a protocol (the language server speaks JSON-RPC over them).
     */
    fun serverBuilder(
        context: Context,
        project: File,
        command: String,
        args: List<String>,
    ): ProcessBuilder {
        val program = if (command.startsWith("/")) command else "$BAKED_PREFIX_BIN/$command"
        val builder = ProcessBuilder(
            prootInvocation(context, binary = { elf(context, it) }, binds(context), project) +
                listOf(program) + args,
        )
        val env = builder.environment()
        guestEnv(context, env)
        env["HOME"] = "/tmp"
        env["PYTHONPATH"] = "$BAKED_PREFIX/lib/cataiyst/pylsp"
        env["PYTHONUNBUFFERED"] = "1"
        env["PYTHONDONTWRITEBYTECODE"] = "1"
        return builder
    }

    fun session(context: Context, project: File, onLine: (String) -> Unit): GuestSession {
        val builder = ProcessBuilder(command(context, project))
            .redirectErrorStream(true)
        val env = builder.environment()
        guestEnv(context, env)
        env["PS1"] = ""
        env["TERM"] = "dumb"
        env["SHELL"] = "$BAKED_PREFIX_BIN/bash"
        return GuestSession(builder.start(), onLine)
    }
}

/** One held-open bash under proot: [send] a line, and every chunk read lands in the callback. */
internal class GuestSession(
    private val process: Process,
    private val onLine: (String) -> Unit,
) {
    private val stdin: OutputStream = process.outputStream
    private val reader = process.inputStream.bufferedReader(Charsets.UTF_8)

    fun send(line: String) {
        if (!process.isAlive) return
        onLine("\n\$ $line\n")
        // The process can die between the check and the write; a dead shell is not a crash.
        runCatching {
            stdin.write((line + "\n").toByteArray(Charsets.UTF_8))
            stdin.flush()
        }
    }

    /** Blocks on the stream until the shell exits; run it off the main dispatcher. */
    suspend fun pump(): Unit = withContext(Dispatchers.IO) {
        // Line-buffered: bash's prompt has no trailing newline, so complete lines are emitted as they
        // arrive while a lone prompt is held until the stream goes quiet, otherwise it would only
        // surface once the next command ran.
        val pending = StringBuilder()
        val buffer = CharArray(4096)
        try {
            while (true) {
                val n = reader.read(buffer)
                if (n < 0) break
                pending.append(buffer, 0, n)
                var nl = pending.indexOf('\n')
                while (nl >= 0) {
                    post(pending.substring(0, nl + 1))
                    pending.delete(0, nl + 1)
                    nl = pending.indexOf('\n')
                }
                if (pending.isNotEmpty() && !reader.ready()) {
                    post(pending.toString())
                    pending.clear()
                }
            }
            if (pending.isNotEmpty()) post(pending.toString())
        } catch (_: IOException) {
            // Leaving the page or 重开 destroys the process, which interrupts this blocking read.
            // That is the shell ending, not a failure that should take the app down with it.
        }
    }

    private suspend fun post(fragment: String) {
        // Same noise as on the ladder: the Android linker, once per exec, complaining about a config
        // file the guest has no business reading. It would bury the actual answers.
        val kept = fragment.lines()
            .filterNot {
                it.startsWith("WARNING: linker:") ||
                    it.contains("generated linker configuration") ||
                    it.contains("linkerconfig/ld.config.txt")
            }
            // The guest shell has no pty, so bash reports this on every start. Expected, not an error.
            .filterNot { it.startsWith("bash: cannot set terminal process group") }
            .filterNot { it == "bash: no job control in this shell" }
            .joinToString("\n")
        if (kept.isNotBlank()) withContext(Dispatchers.Main) { onLine(kept) }
    }

    fun close() = runCatching { process.destroyForcibly() }

    val alive: Boolean get() = process.isAlive
}

// Keep the transcript bounded; a long build in the guest can print megabytes into a single Text.
private const val TRANSCRIPT_LIMIT = 256_000

@Composable
internal fun TerminalScreen(onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val ready = remember { LinuxConsole.ready(context) }
    var transcript by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var sessionKey by remember { mutableStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.surface)
            .statusBarsPadding()
            .imePadding(),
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
                "内置终端",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                modifier = Modifier.padding(start = Ui.s),
            )
            TextButton(onClick = { transcript = ""; sessionKey++ }) {
                Text("重开", color = scheme.primary)
            }
        }

        if (!ready) {
            Text(
                "rootfs 还没解包。去 设置 → 运行环境 点一次解包，再回来。\n归档路径：${LinuxRootfs.source(context).absolutePath}",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(Ui.l),
            )
            return@Column
        }

        // Keyed on `sessionKey` so "重开" spawns a fresh process instead of reusing the dead one;
        // the lambda closes over the stable transcript state, so output still lands here.
        val session = remember(sessionKey) {
            LinuxConsole.session(context, workspacesRoot(context)) { line ->
                val merged = transcript + line
                transcript = if (merged.length > TRANSCRIPT_LIMIT) {
                    val kept = merged.takeLast(TRANSCRIPT_LIMIT)
                    kept.substringAfter('\n', kept)
                } else merged
            }
        }
        DisposableEffect(sessionKey) {
            onDispose { session.close() }
        }
        LaunchedEffect(session) { session.pump() }

        val list = rememberLazyListState()
        LaunchedEffect(transcript) { if (transcript.isNotEmpty()) list.animateScrollToItem(Int.MAX_VALUE) }

        LazyColumn(
            state = list,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = Ui.m),
        ) {
            item {
                Text(
                    transcript.ifBlank { "连接到 guest…" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.onSurface,
                )
            }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Ui.m, vertical = Ui.s),
            placeholder = { Text("命令…", color = scheme.onSurfaceVariant) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            singleLine = true,
            trailingIcon = {
                IconButton(onClick = { if (input.isNotBlank()) { session.send(input); input = "" } }) {
                    Icon(Icons.Default.Send, contentDescription = "发送", tint = scheme.primary)
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (input.isNotBlank()) { session.send(input); input = "" } }),
        )
    }
}