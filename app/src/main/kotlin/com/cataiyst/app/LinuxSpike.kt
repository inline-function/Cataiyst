package com.cataiyst.app

import android.content.Context
import android.system.Os
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The spike behind "we ship our own Linux userland".
 *
 * The archive is a merge of Termux's prebuilt aarch64 debs, and their tree is laid out at the
 * absolute prefix the binaries were compiled against — `/data/data/com.termux/files/usr`, which is
 * also what `DT_RUNPATH` inside each ELF points at. That path cannot exist under our own package
 * name, so the copy on device keeps the layout verbatim and proot is what makes the baked paths
 * resolve.
 *
 * The checks are ordered by how much they cost to believe: a bare `exec` first (does SELinux let an
 * app run a binary out of its own data dir at all), then bash with its readline chain, then proot,
 * then the two things the guest is actually here for — git, and the workspace seen as the same
 * bytes the editor sees.
 */
internal const val BAKED_PREFIX = "/data/data/com.termux/files/usr"
internal const val BAKED_PREFIX_BIN = "$BAKED_PREFIX/bin"

/**
 * Where a single project's tree appears when the caller is outside the app. It hangs under Termux's
 * own `files` because that parent really exists in the unpacked rootfs — a bind whose whole chain
 * is missing leaves proot nothing to attach the leaf to. The workspace root is deliberately not
 * reused as the guest path: that spelling would carry the sibling projects along with it.
 */
internal const val GUEST_WORK = "/data/data/com.termux/files/work"

internal object LinuxRootfs {
    /**
     * The archive ships in the APK; a rebuild of `tools/build-rootfs.mjs` changes its contents, so
     * this string is bumped with it. An already unpacked tree carrying another stamp is replaced
     * on first use instead of silently running last month's binaries.
     */
    const val REVISION = "termux-2026-12-04-python2"

    private const val ASSET = "linux.tar"
    private const val STAMP = ".cataiyst-rootfs"

    /**
     * Development override: an adb-pushed archive next to the app's external files wins over the
     * bundled one, so a hand-built rootfs can be tried without rebuilding the APK.
     */
    fun source(context: Context): File =
        File(context.getExternalFilesDir(null), "linux.tar").also { it.parentFile?.mkdirs() }

    fun root(context: Context): File = File(context.filesDir, "linux")

    /** The prefix inside the rootfs — the guest path and the host path share their tail. */
    fun prefix(context: Context): File = File(root(context), BAKED_PREFIX)

    fun isUnpacked(context: Context): Boolean = File(prefix(context), "bin/bash").canExecute()

    /** Unpacked *and* from the archive this build expects, not merely "something is there". */
    fun isReady(context: Context): Boolean =
        isUnpacked(context) &&
            File(root(context), STAMP).takeIf { it.isFile }?.readText()?.trim() == REVISION

    /** Where the bytes come from this time, for the settings row. */
    fun archiveLabel(context: Context): String =
        source(context).takeIf { it.isFile }?.absolutePath ?: "APK 内置 assets/$ASSET"

    private fun archive(context: Context): InputStream {
        val local = source(context)
        return BufferedInputStream(
            if (local.isFile) FileInputStream(local) else context.assets.open(ASSET),
            1 shl 16,
        )
    }

    /**
     * Unpack into internal storage: external storage is mounted noexec, so a binary that lives
     * under `/storage` can be read but never run.
     *
     * Extraction goes to a sibling directory and is renamed into place only after the archive has
     * been read to the end: a process killed halfway must not leave a tree that looks installed.
     */
    suspend fun unpack(context: Context, onCount: (Int) -> Unit): Outcome =
        withContext(Dispatchers.IO) {
            val next = File(context.filesDir, "linux.next")
            next.deleteRecursively()
            next.mkdirs()
            var count = 0
            val failure = runCatching {
                archive(context).use { stream ->
                    readTar(stream, next) { n ->
                        count = n
                        if (n % 200 == 0) onCount(n)
                    }
                }
                File(next, STAMP).writeText(REVISION)
            }.exceptionOrNull()
            if (failure != null) {
                next.deleteRecursively()
                return@withContext Outcome.Failed(
                    "解包失败：${failure.message ?: failure.javaClass.simpleName}",
                )
            }
            val bash = File(next, "$BAKED_PREFIX/bin/bash")
            if (!bash.canExecute()) {
                next.deleteRecursively()
                return@withContext Outcome.Failed("解包完成，但 bash 没有执行位。")
            }
            val dest = root(context)
            dest.deleteRecursively()
            if (!next.renameTo(dest)) {
                next.deleteRecursively()
                return@withContext Outcome.Failed("无法替换已解包的运行环境。")
            }
            onCount(count)
            Outcome.Done("解出 $count 项 · $REVISION")
        }
}

/** One rung of the ladder, already phrased for the screen. */
internal data class Probe(
    val label: String,
    val exit: Int?,
    val output: String,
    val ms: Long,
    /** Set when nobody's clock ran out: the process was killed from outside, so `exit` is not its own. */
    val stopped: Boolean = false,
) {
    val passed: Boolean get() = exit == 0
}

internal object LinuxProbe {
    /**
     * L0 — the only directory the *installer* fills, and therefore the only candidate for a build
     * that ships: `nativeLibraryDir` is where `useLegacyPackaging` unpacks the guest `gzip` ELF
     * (shipped as `libgzip.so` so the packer treats it as a native lib), and exec from there has
     * historically been allowed because that is what a `.so` is for. If this fails, the embedded
     * userland only exists in sideload builds.
     */
    fun libDirExec(context: Context): Probe {
        val dir = File(context.applicationInfo.nativeLibraryDir)
        val binary = File(dir, "libgzip.so")
        // The ELF's DT_RUNPATH is baked to Termux's home, and that is where its libs actually sit —
        // inside our data dir, where mmap+PROT_EXEC is still granted at targetSdk 35. run() exports
        // that directory as LD_LIBRARY_PATH, which is what lets the RUNPATH be overridden.
        val probe = LinuxRun.run(context, "L0 exec nativeLibraryDir", listOf(binary.absolutePath, "--version"))
        return probe.copy(output = "dir=$dir ${binary.length()} bytes canExec=${binary.canExecute()}\n${probe.output}")
    }

    /** L1 — does an app get to exec a binary from its own data dir? */
    fun directExec(context: Context): Probe =
        LinuxRun.run(context, "L1 直接 exec gzip", listOf(File(prefix(context), "bin/gzip").absolutePath, "--version"))

    /** L2 — the readline/ncurses/libiconv chain, still without proot. */
    fun directBash(context: Context): Probe =
        LinuxRun.run(
            context,
            "L2 直接 bash",
            listOf(
                File(prefix(context), "bin/bash").absolutePath,
                "--noediting",
                "-c",
                "echo \$0; echo \$PREFIX; ls \$PREFIX/bin | wc -l",
            ),
        ) { env ->
            // Without proot the baked prefix is another app's home, so this run has to be told
            // where the tree actually is.
            val here = prefix(context)
            env["HOME"] = here.absolutePath
            env["PREFIX"] = here.absolutePath
        }

    /** L3 — proot makes the baked prefix exist; only the rootfs is visible. */
    fun prootBash(context: Context): Probe =
        proot(
            context,
            "L3 proot + bash",
            "echo \$0; uname; id -u; ls / | head -6; ls $BAKED_PREFIX/bin | wc -l; touch /tmp/probe && echo 写入 /tmp 成功",
        )

    /** L4 — git, and the workspace as the same bytes the editor reads. */
    fun prootGitAndWorkspace(context: Context): Probe {
        val workspace = workspacesRoot(context)
        val readme = File(workspace, "core/README.md")
        val probe = proot(
            context,
            "L4 proot + git + 工作区",
            "git --version; cd ${workspace.absolutePath} && sha256sum core/README.md && " +
                "git init -q /tmp/spike && cd /tmp/spike && " +
                "git -c user.email=spike@cataiyst -c user.name=spike commit -q --allow-empty -m ok && git log --oneline",
        )
        val ours = readme.takeIf { it.isFile }?.let { sha256(it) } ?: "读不到 $readme"
        return probe.copy(output = probe.output + "\napp 侧 sha256：$ours")
    }

    /** L5 — the other direction: the guest writes, the app reads the same bytes back. */
    fun prootWritesBack(context: Context): Probe {
        val written = File(workspacesRoot(context), "spike-roundtrip.txt")
        val probe = proot(
            context,
            "L5 proot 写文件 + app 读回",
            "echo '来自 guest' > ${written.absolutePath} && cat ${written.absolutePath}",
        )
        val back = written.takeIf { it.isFile }?.readText()?.trim()
        written.delete()
        return probe.copy(output = probe.output + "\napp 读回：${back ?: "没有这个文件"}")
    }

    private fun prefix(context: Context): File = LinuxRootfs.prefix(context)

    /**
     * L6 — the shippable shape, if it exists. L0 showed the installer's own directory is still
     * exec-able at targetSdk 35, so the question becomes whether a whole userland can be built on
     * that: every ELF the guest has to exec ships as a fake native library and is bound over its
     * baked path, while the shared libraries and the rest of the tree stay in the data dir, which
     * is still readable and still grants `execute` (mmap PROT_EXEC) to our own uid.
     */
    fun prootFromNativeLibs(context: Context): Probe {
        val native = File(context.applicationInfo.nativeLibraryDir)
        val workspace = workspacesRoot(context)
        val overlays = listOf("bash", "git", "gzip", "proot").map {
            "${File(native, "lib$it.so").absolutePath}:$BAKED_PREFIX/bin/$it"
        }
        return prootRun(
            context,
            "L6 proot，ELF 全部来自 nativeLibraryDir",
            // No coreutils in the overlay on purpose: everything here is a bash builtin or one of
            // the bound ELFs, so a pass means the native directory really carried every exec. No
            // pipelines either — the right-hand side would fork and exec /usr/bin/head from the data
            // dir, which is exactly what L1 shows is denied.
            "echo \$0; echo \"bash \$BASH_VERSION \$OSTYPE\"; git --version; " +
                "cd ${workspace.absolutePath} && set -- * && echo \"\$PWD 下 \$1 … 共 \$# 项\"; " +
                "git init -q /tmp/native-\$RANDOM && cd \$_ && echo 来自 native > f.txt && git add f.txt && " +
                "git -c user.email=spike@cataiyst -c user.name=spike commit -q -m ok && git log --oneline -1",
            binary = { File(native, "lib$it.so") },
            loader = File(native, "libprootloader.so"),
            binds = overlays,
        )
    }

    /** L7 — the optional JDK. Red just means it was never provisioned, not that the runtime broke. */
    fun prootJava(context: Context): Probe {
        val native = File(context.applicationInfo.nativeLibraryDir)
        val overlays = listOf("bash", "proot").map {
            "${File(native, "lib$it.so").absolutePath}:$BAKED_PREFIX/bin/$it"
        }
        return prootRun(
            context,
            "L7 proot + java（可选）",
            "$BAKED_PREFIX/bin/java -version",
            binary = { File(native, "lib$it.so") },
            loader = File(native, "libprootloader.so"),
            binds = overlays,
        )
    }

    private fun proot(context: Context, label: String, script: String): Probe {
        val prefix = prefix(context)
        return prootRun(
            context,
            label,
            script,
            binary = { File(prefix, "bin/$it") },
            loader = File(prefix, "libexec/proot/loader"),
            binds = emptyList(),
        )
    }

    /**
     * @param binary resolves one of proot's own ELFs on the host side — same for `loader`, which is
     *   exec'd without path translation.
     * @param binds host:guest overlays applied on top of the unpacked tree.
     */
    private fun prootRun(
        context: Context,
        label: String,
        script: String,
        binary: (String) -> File,
        loader: File,
        binds: List<String>,
    ): Probe = LinuxRun.run(context, label, prootCommand(context, script, binary, binds)) { env ->
        prootEnv(env, loader, LinuxRootfs.root(context))
    }
}

/**
 * One proot invocation. Behind the wall is the unpacked rootfs, plus the host partitions an Android
 * ELF needs its interpreter from. Of our own data only the workspace comes along — not the event
 * log, not the registry. That bind list is how the guest's reach gets set.
 *
 * @param binary resolves one of proot's own ELFs on the host side.
 * @param binds host:guest overlays applied on top of the unpacked tree.
 */
internal fun prootCommand(
    context: Context,
    script: String,
    binary: (String) -> File,
    binds: List<String>,
): List<String> = prootInvocation(context, binary, binds) + listOf(
    // proot resolves the program it launches as a *guest* path, and the rootfs keeps the baked
    // layout, so the guest name is the one that exists behind the wall.
    "$BAKED_PREFIX/bin/bash",
    "--noediting",
    "-lc",
    script,
)

/**
 * Everything proot needs before its final args: the actual program and whatever it is told to run
 * are left to the caller, so the one-shot ladder and the interactive console share this and only
 * this. `binds` are on top of the rootfs, which always carries the host partitions an Android ELF
 * needs its interpreter from.
 *
 * @param project when non-null, only that one project directory is exposed, and at [GUEST_WORK];
 *   the default hands over the whole workspace root, which is what the terminal and the spike see.
 *   An outside caller gets the tree it was named for and no sibling project with it.
 */
internal fun prootInvocation(
    context: Context,
    binary: (String) -> File,
    binds: List<String>,
    project: File? = null,
): List<String> {
    val root = LinuxRootfs.root(context)
    val workspace = workspacesRoot(context)
    // proot builds its "glue" node in a temp dir *before* it starts translating paths, so that
    // directory has to exist on this side of the wall. Its default is the baked prefix, which is
    // somebody else's home here.
    val tmp = File(root, "tmp").apply { mkdirs() }
    // These binaries are Android ELFs: their PT_INTERP is /system/bin/linker64, which is not part of
    // the rootfs. Without the host partitions bound in, the guest has no interpreter and every exec
    // fails with ENOENT rather than a permission error.
    val host = listOf("/system", "/vendor", "/apex", "/linkerconfig").filter { File(it).isDirectory }
    val command = mutableListOf(
        binary("proot").absolutePath,
        "-r", root.absolutePath,
        "-0",
        "-b", "/dev",
        "-b", "/proc",
        "-b", "/sys",
    )
    command += host.flatMap { listOf("-b", it) }
    command += binds.flatMap { listOf("-b", it) }
    command += listOf("-b", "${tmp.absolutePath}:/tmp")
    // Without a workspace bind the guest cannot see the code at all: `-r` made the rootfs the
    // guest's `/`, and the workspace is a sibling of it, not a child. Bound under the spelling
    // Context returns (`/data/user/0/…`) and not the canonical one (`/data/data/…`) — the guest only
    // ever sees the string that matches what our own File calls use, so the two must agree.
    command += if (project == null) listOf("-b", workspace.absolutePath)
    else listOf("-b", "${project.absolutePath}:$GUEST_WORK", "-w", GUEST_WORK)
    return command
}

/**
 * proot's own knobs, plus the guest's idea of a shell environment.
 *
 * @param loader the second-stage helper, looked up by proot at the prefix it was built for — another
 *   app's home here — so it has to be handed over as a host path.
 */
internal fun prootEnv(env: MutableMap<String, String>, loader: File, root: File) {
    env["PROOT_TMP_DIR"] = File(root, "tmp").absolutePath
    env["PROOT_LOADER"] = loader.absolutePath
    env["HOME"] = "/tmp"
    env["TMPDIR"] = "/tmp"
    env["PATH"] = BAKED_PREFIX_BIN
}

/**
 * Runs one command on the host side and reports what came back, because every verdict on the ladder
 * is read against what the app itself could and could not do.
 */
internal object LinuxRun {
    fun run(
        context: Context,
        label: String,
        command: List<String>,
        env: (MutableMap<String, String>) -> Unit = { _ -> },
    ): Probe {
        val started = System.currentTimeMillis()
        return try {
            val builder = ProcessBuilder(command)
                .redirectErrorStream(true)
            val environment = builder.environment()
            environment["LD_LIBRARY_PATH"] = File(LinuxRootfs.prefix(context), "lib").absolutePath
            env(environment)
            val process = builder.start()
            // One line per exec, and it is the Android linker complaining about a config file the
            // guest has no business reading. It buries the verdicts.
            val output = process.inputStream.bufferedReader().readText()
                .lines().filterNot { it.startsWith("WARNING: linker:") }.joinToString("\n")
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                Probe(label, null, output, System.currentTimeMillis() - started)
            } else {
                Probe(label, process.exitValue(), output, System.currentTimeMillis() - started)
            }
        } catch (t: Throwable) {
            Probe(label, -1, "${t.javaClass.simpleName}: ${t.message}", System.currentTimeMillis() - started)
        }
    }
}

private fun sha256(file: File): String =
    MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

/**
 * Tar is read by hand, not handed to a tool: the packages' symlinks and permission bits are the
 * whole point, and a filesystem that cannot express them would silently turn `lib/libz.so` into a
 * text file holding a path.
 */
private fun readTar(input: InputStream, dest: File, onCount: (Int) -> Unit) {
    val header = ByteArray(512)
    var longName: String? = null
    var count = 0
    while (true) {
        if (!fill(input, header)) break
        if (header[0] == 0.toByte()) break
        val size = octal(header, 124, 12)
        val type = header[156].toInt().toChar()
        if (type == 'L') {
            longName = readString(input, size)
            skip(input, pad(size))
            continue
        }
        if (type == 'x' || type == 'g' || type == 'K') {
            skip(input, size + pad(size))
            continue
        }
        val raw = cstr(header, 0, 100)
        val prefix = cstr(header, 345, 155)
        val name = longName ?: if (prefix.isEmpty()) raw else "$prefix/$raw"
        longName = null
        val target = File(dest, name)
        when (type) {
            '5' -> {
                // A wheel can carry a symlink and a directory under one name (Windows materialises
                // the link as a copy). Whatever came first, a directory entry wins.
                if (target.isFile) target.delete()
                target.mkdirs()
            }
            '2' -> link(cstr(header, 157, 100), target)
            else -> {
                if (target.isDirectory) {
                    // Same collision in the other order: the file half cannot be written over a
                    // directory, and the directory's contents are the useful half.
                    skip(input, size)
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { copyN(input, it, size) }
                    Os.chmod(target.absolutePath, octal(header, 100, 8).toInt())
                }
                skip(input, pad(size))
            }
        }
        count++
        onCount(count)
    }
}

private fun link(target: String, at: File) {
    at.parentFile?.mkdirs()
    if (at.isDirectory) at.deleteRecursively() else at.delete()
    try {
        Os.symlink(target, at.absolutePath)
    } catch (t: Throwable) {
        // A filesystem without symlinks still has to yield something an ELF loader can be blamed for.
        at.writeBytes(target.toByteArray())
    }
}

private fun fill(stream: InputStream, buffer: ByteArray): Boolean {
    var read = 0
    while (read < buffer.size) {
        val n = stream.read(buffer, read, buffer.size - read)
        if (n < 0) return read == buffer.size
        read += n
    }
    return true
}

private fun readString(stream: InputStream, size: Long): String {
    val buffer = ByteArray(size.toInt())
    fill(stream, buffer)
    return cstr(buffer, 0, buffer.size)
}

/**
 * Consume exactly [bytes], by reading rather than leaning on `skip`. A compressed asset stream is
 * free to report zero skipped bytes; treating that as end-of-stream would leave the tar cursor in
 * the middle of a header and turn the rest of the archive into garbage.
 */
private fun skip(stream: InputStream, bytes: Long) {
    val scratch = ByteArray(8 * 1024)
    var left = bytes
    while (left > 0) {
        val n = stream.read(scratch, 0, minOf(scratch.size.toLong(), left).toInt())
        if (n < 0) break
        left -= n
    }
}

private fun copyN(stream: InputStream, out: OutputStream, limit: Long) {
    val buffer = ByteArray(1 shl 16)
    var left = limit
    while (left > 0) {
        val n = stream.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
        if (n < 0) break
        out.write(buffer, 0, n)
        left -= n
    }
}

private fun pad(size: Long): Long = if (size % 512 == 0L) 0L else 512L - size % 512

private fun octal(buffer: ByteArray, offset: Int, length: Int): Long =
    cstr(buffer, offset, length).trim().toLongOrNull(8) ?: 0L

private fun cstr(buffer: ByteArray, offset: Int, length: Int): String {
    var end = offset
    while (end < offset + length && buffer[end] != 0.toByte()) end++
    return String(buffer, offset, end - offset, Charsets.ISO_8859_1)
}

/** The spike's face: unpack, then walk the ladder and read where it broke. */
@Composable
internal fun LinuxSpikeSection() {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var probes by remember { mutableStateOf(listOf<Probe>()) }
    val env = RuntimeEnv.state

    Column(Modifier.fillMaxWidth().padding(horizontal = Ui.l, vertical = Ui.s), verticalArrangement = Arrangement.spacedBy(Ui.s)) {
        Text(
            // L1–L5 only go green at targetSdk 28 and L6 only at 29+: without the number on screen,
            // a red rung reads as a regression instead of the other half of the answer.
            "targetSdk=${context.applicationInfo.targetSdkVersion} · " +
                if (LinuxRootfs.isReady(context)) "运行环境已就绪" else "运行环境未解包",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        Text(
            "内置包 ${LinuxRootfs.REVISION} · ${LinuxRootfs.archiveLabel(context)}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            LinuxRootfs.root(context).absolutePath,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
            TextButton(onClick = {
                busy = true
                status = null
                scope.launch {
                    val ok = if (LinuxRootfs.isReady(context)) {
                        RuntimeEnv.reinstall(context)
                    } else {
                        RuntimeEnv.ensure(context)
                    }
                    status = when (val s = RuntimeEnv.state) {
                        is RuntimeEnv.State.Failed -> s.message
                        else -> if (ok) "解包完成" else "解包失败"
                    }
                    probes = emptyList()
                    busy = false
                }
            }, enabled = !busy) { Text(if (LinuxRootfs.isReady(context)) "重新解包" else "解包") }
            TextButton(onClick = {
                busy = true
                probes = emptyList()
                scope.launch {
                    probes = withContext(Dispatchers.IO) {
                        listOf(
                            LinuxProbe.libDirExec(context),
                            LinuxProbe.directExec(context),
                            LinuxProbe.directBash(context),
                            LinuxProbe.prootBash(context),
                            LinuxProbe.prootGitAndWorkspace(context),
                            LinuxProbe.prootWritesBack(context),
                            LinuxProbe.prootFromNativeLibs(context),
                            LinuxProbe.prootJava(context),
                        )
                    }
                    busy = false
                }
            }, enabled = !busy && LinuxRootfs.isReady(context)) { Text("跑自检") }
            if (busy) Text(
                when (env) {
                    is RuntimeEnv.State.Working -> "count=${env.count}"
                    else -> "处理中…"
                },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
        status?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = scheme.primary, modifier = Modifier.fillMaxWidth())
        }
        probes.forEach { probe ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${if (probe.passed) "✓" else "✗"} ${probe.label} · exit=${probe.exit ?: "超时"} · ${probe.ms}ms",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (probe.passed) scheme.primary else scheme.error,
                )
                Text(
                    probe.output.trimEnd().lines().take(10).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
