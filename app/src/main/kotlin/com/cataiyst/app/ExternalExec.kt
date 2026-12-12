package com.cataiyst.app

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * The one guest invocation an outside package is allowed to borrow: a single bash command, inside
 * one named project's tree, with the process kept where the status bar can reach it.
 *
 * This is not a sandbox, and nothing here pretends to be one. proot is the translation layer our own
 * userland needs to find its baked prefix, and a package holding the 执行 grant was already trusted
 * to write files in that tree. What keeps it livable is that the person named the package, that the
 * row sits in the shade for as long as the command runs, and that 停止 kills the guest's whole
 * process tree rather than only hiding its label.
 */
internal object GuestExec {

    /** Enough for `ls -R` over a demo tree. A louder command gets its tail reported, not killed. */
    private const val OUTPUT_CAP = 32 * 1024

    /** One at a time per package: a caller that will not wait for its own answer gets no second. */
    private val running = mutableMapOf<String, Live>()

    /** The process, plus the host path it was started from — how to find its pid again. */
    private class Live(val process: Process, val command: String) {
        /** Set by 停止 so the reply can say who ended it: a killed 255 is not the command's own code. */
        @Volatile
        var stopped = false
    }

    fun busy(caller: String): Boolean = synchronized(running) { caller in running }

    /** 停止 in the shade, and 撤销 while something is still running: both mean it stops writing now. */
    fun stop(caller: String): Boolean {
        val live = synchronized(running) { running.remove(caller) } ?: return false
        live.stopped = true
        halt(live)
        return true
    }

    suspend fun run(context: Context, caller: String, project: File, script: String, secs: Int): Probe {
        val started = System.currentTimeMillis()
        val label = "外部 exec · $caller"
        val process = try {
            val builder = ProcessBuilder(LinuxConsole.oneShot(context, script, project))
                .redirectErrorStream(true)
            LinuxConsole.guestEnv(context, builder.environment())
            builder.start()
        } catch (t: Throwable) {
            return Probe(label, -1, "${t.javaClass.simpleName}: ${t.message}", 0)
        }

        val live = Live(process, LinuxConsole.elf(context, "proot").absolutePath)
        synchronized(running) { running[caller] = live }
        val (exit, output) = try {
            coroutineScope {
                // Reading and waiting are two blocks on purpose: a command that prints nothing and
                // never exits would otherwise hold the deadline hostage, and 停止 has to be able to
                // reach both. Killing the tree closes the stream, which is what frees the read.
                val read = async(Dispatchers.IO) { capture(process.inputStream) }
                val code = withContext(Dispatchers.IO) {
                    if (process.waitFor(secs.toLong(), TimeUnit.SECONDS)) process.exitValue() else null
                }
                if (code == null) halt(live)
                code to read.await()
            }
        } catch (t: Throwable) {
            null to Captured("${t.javaClass.simpleName}: ${t.message}", false)
        } finally {
            synchronized(running) { running.remove(caller) }
        }

        var text = output.text
        // Neither 停止 nor a blown budget leaves an exit code that means anything: 255 is what a
        // killed proot reports. The caller is told which of the two it was instead of one number.
        if (live.stopped) text += "\n(被停止掐断)"
        else if (exit == null) text += "\n(超过 ${secs}s 还没结束，已掐断)"
        if (output.truncated) text += "\n(输出超过 $OUTPUT_CAP 字节，后面没有了)"
        val code = if (live.stopped) null else exit
        return Probe(label, code, text, System.currentTimeMillis() - started, live.stopped)
    }

    private class Captured(val text: String, val truncated: Boolean)

    /**
     * Kill the whole guest tree, not only the process we started.
     *
     * `destroyForcibly` reaches proot alone, and proot is a tracer: the command it was running is a
     * separate host process that outlives it, still holding the inherited stdout open. Stopping the
     * tracer then leaves the stranger's code writing into the workspace with nothing above it, and
     * delays this reply — and the notification the user is watching — until that orphan finishes on
     * its own clock. Descendants first, so a fork in flight cannot slip out from under the sweep.
     */
    private fun halt(live: Live) {
        pidOf(live.command)?.let { root ->
            subtree(root).filter { it != root }.forEach { pid ->
                android.os.Process.sendSignal(pid, android.os.Process.SIGNAL_KILL)
            }
        }
        live.process.destroyForcibly()
    }

    /**
     * Android's `Process` reports no pid, so the process is recognised by what it was started as:
     * the first argument in `/proc/<pid>/cmdline` is proot's own host path. Only this uid's entries
     * are legible, and the app's own processes list their package name there, so the match is
     * unique. Reached after `start()` returned, when the exec has already happened.
     */
    private fun pidOf(command: String): Int? {
        File("/proc").list()?.forEach { name ->
            val pid = name.toIntOrNull() ?: return@forEach
            val raw = runCatching { File("/proc/$name/cmdline").readBytes() }.getOrNull() ?: return@forEach
            if (String(raw, Charsets.UTF_8).split('\u0000').firstOrNull() == command) return pid
        }
        return null
    }

    /** [root] and every process below it, read off `/proc` — same uid, so all of it is legible. */
    private fun subtree(root: Int): List<Int> {
        val byParent = HashMap<Int, MutableList<Int>>()
        File("/proc").list()?.forEach { name ->
            val pid = name.toIntOrNull() ?: return@forEach
            val stat = runCatching { File("/proc/$name/stat").readText() }.getOrNull() ?: return@forEach
            // Field 2 is the comm in parens and may hold spaces and more parens, so the numeric
            // tail is counted from the last one rather than split from the front.
            val ppid = stat.substringAfterLast(')').trim().split(' ').getOrNull(1)?.toIntOrNull() ?: return@forEach
            byParent.getOrPut(ppid) { ArrayList() }.add(pid)
        }
        val found = ArrayList<Int>()
        val queue = ArrayDeque<Int>().apply { add(root) }
        while (queue.isNotEmpty()) {
            val pid = queue.removeFirst()
            found += pid
            byParent[pid]?.let { queue.addAll(it) }
        }
        return found
    }

    private fun capture(input: InputStream): Captured {
        val buffer = ByteArray(8 * 1024)
        val kept = StringBuilder()
        var truncated = false
        while (true) {
            val read = try { input.read(buffer) } catch (t: Throwable) { break }
            if (read < 0) break
            // Keep draining after the cap so the command can finish on its own instead of blocking
            // on a full pipe until the deadline destroys it.
            if (kept.length >= OUTPUT_CAP) truncated = true else kept.append(String(buffer, 0, read, Charsets.UTF_8))
        }
        // The same noise as on the ladder: one line per exec, from the Android linker, about a config
        // file the guest has no business reading.
        val text = kept.toString().lines()
            .filterNot { it.startsWith("WARNING: linker:") || it.contains("generated linker configuration") }
            .joinToString("\n")
        return Captured(text, truncated)
    }
}
