package com.cataiyst.app

import android.os.ParcelFileDescriptor
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku

/**
 * Shell-uid execution through Shizuku.
 *
 * Shizuku removed its `Shizuku.newProcess` helper in 13, but the service still exposes
 * `IShizukuService.newProcess`; calling it through the binder is the supported route and the one
 * that actually runs. A missing helper used to be reported as "this Shizuku API cannot run shell
 * commands", which looked like Shizuku itself was broken.
 */
internal object ShizukuExec {

    private const val OUTPUT_CAP = 32 * 1024

    private val service: IShizukuService? by lazy {
        runCatching {
            Shizuku.getBinder()?.let { IShizukuService.Stub.asInterface(it) }
        }.getOrNull()
    }

    fun unavailableReason(): String? = when {
        !ShizukuState.serviceAlive -> "Shizuku 服务没有运行。"
        !ShizukuState.granted -> "Cataiyst 还没拿到 Shizuku 授权（设置 → 运行环境）。"
        service == null -> "Shizuku 服务没有返回可用的 binder。"
        else -> null
    }

    suspend fun run(command: String, secs: Int): Probe {
        val started = System.currentTimeMillis()
        unavailableReason()?.let { return Probe("Shizuku", -1, it, 0) }
        val remote = try {
            service!!.newProcess(arrayOf("sh", "-c", command), null, null)
        } catch (t: Throwable) {
            return Probe("Shizuku", -1, "${t.javaClass.simpleName}: ${t.message}", 0)
        }
        val captured: Pair<Int?, String> = try {
            coroutineScope {
                // Read before waiting: a command that fills the pipe buffer would block the child,
                // and a waitFor that comes first would then time out on a process that is merely
                // waiting for someone to drain its output.
                val stdout = async(Dispatchers.IO) {
                    ParcelFileDescriptor.AutoCloseInputStream(remote.inputStream).readCapped()
                }
                val stderr = async(Dispatchers.IO) {
                    ParcelFileDescriptor.AutoCloseInputStream(remote.errorStream).readCapped()
                }
                val finished = withContext(Dispatchers.IO) {
                    runCatching {
                        remote.waitForTimeout(secs.toLong() * 1000L, TimeUnit.MILLISECONDS.name)
                    }.getOrDefault(false)
                }
                if (!finished) runCatching { remote.destroy() }
                val out = stdout.await()
                val err = stderr.await()
                // exitValue throws "process hasn't exited" when called too early; only ask once
                // the wait said it exited.
                val code = if (finished) runCatching { remote.exitValue() }.getOrNull() else null
                code to (out + if (err.isBlank()) "" else "\n[stderr]\n$err")
            }
        } catch (t: Throwable) {
            return Probe("Shizuku", -1, "${t.javaClass.simpleName}: ${t.message}", 0)
        }
        val (exit, text) = captured
        val suffix = if (exit == null) "\n(超过 ${secs}s 还没结束，已掐断)" else ""
        return Probe("Shizuku", exit, text + suffix, System.currentTimeMillis() - started)
    }

    private fun InputStream.readCapped(): String {
        val buffer = CharArray(4096)
        val out = StringBuilder()
        this.bufferedReader().use { reader ->
            while (out.length < OUTPUT_CAP) {
                val n = reader.read(buffer)
                if (n < 0) break
                out.append(buffer, 0, n)
            }
        }
        if (out.length >= OUTPUT_CAP) out.append("\n(输出超过 ${OUTPUT_CAP} 字节，后面没有了)")
        return out.toString()
    }
}