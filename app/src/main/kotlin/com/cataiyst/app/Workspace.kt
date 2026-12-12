package com.cataiyst.app

import java.io.File

/**
 * The workspace is a real directory, so the file page can say what is actually there rather than
 * what a task once declared. A task's `owns` pattern stays the thing the gate checks writes
 * against; this is the listing underneath it.
 *
 * Every path here is workspace-relative and comes out of [list], never out of a text field. Names a
 * person types go through [isValidName] before they reach the filesystem, because a name carrying a
 * separator is a path, and a path carrying `..` leaves the workspace.
 */
class Workspace(val root: File, private val demoTree: Map<String, String> = emptyMap()) {

    private val writeListeners = mutableListOf<(String, String) -> Unit>()

    /**
     * Every write that lands, announced to whoever is showing that file.
     *
     * One workspace instance per project is shared by the file page and the engine, so this is the
     * seam that lets an external edit reach an open buffer instead of only the disk. The listener
     * sees the text that was written, not the edit that produced it: the file page's job is to
     * show what the file now says.
     */
    fun onWrite(listener: (path: String, text: String) -> Unit) {
        writeListeners += listener
    }

    fun offWrite(listener: (path: String, text: String) -> Unit) {
        writeListeners -= listener
    }

    /** Announces a write that landed through a path other than [writeText], e.g. the local server. */
    fun notifyWrite(path: String, text: String) {
        writeListeners.toList().forEach { listener -> runCatching { listener(path, text) } }
    }

    /**
     * The tree the three fixture projects start with, so their pages have something true to show on
     * first open. A workspace you create gets an empty map and stays empty — a caller that finds a
     * README it never wrote has been shown a prop, not a fact.
     */
    fun seedIfEmpty() {
        root.mkdirs()
        if (demoTree.isEmpty() || root.list()?.isNotEmpty() == true) return
        demoTree.forEach { (path, body) ->
            val file = File(root, path)
            file.parentFile?.mkdirs()
            runCatching { file.writeText(body) }
        }
    }

    fun file(path: String): File = if (path.isEmpty()) root else File(root, path)

    fun isDir(path: String): Boolean = path.isEmpty() || file(path).isDirectory

    /** Directories first, then names, both case-folded: the order a file manager is expected to use. */
    fun list(dir: File): List<WorkspaceEntry> =
        dir.listFiles()?.asSequence()
            ?.map {
                WorkspaceEntry(
                    name = it.name,
                    isDir = it.isDirectory,
                    sizeBytes = if (it.isFile) it.length() else 0L,
                    modifiedAt = it.lastModified(),
                )
            }
            ?.sortedWith(compareByDescending<WorkspaceEntry> { it.isDir }.thenBy { it.name.lowercase() })
            ?.toList()
            ?: emptyList()

    /** Null when the file is gone, or too large to hand a renderer that lays out every line. */
    fun readText(path: String): String? {
        val target = file(path)
        if (!target.isFile || target.length() > MAX_TEXT_BYTES) return null
        return runCatching { target.readText() }.getOrNull()
    }

    fun writeText(path: String, text: String): Outcome {
        val target = file(path)
        if (target.isDirectory) return Outcome.Failed("这是一条目录，不能直接写入。")
        return runCatching {
            target.parentFile?.mkdirs()
            target.writeText(text)
        }.fold(
            onSuccess = {
                notifyWrite(path, text)
                Outcome.Done("已写回 " + target.name)
            },
            onFailure = { Outcome.Failed("写入失败：" + (it.message ?: "未知原因")) },
        )
    }

    /**
     * Deleting is the one operation here with no undo, so it says how much it took. A path already
     * gone is not a failure: the caller wanted it absent.
     */
    fun delete(paths: List<String>): Outcome {
        val targets = paths.map(::file).filter { it != root }
        if (targets.isEmpty()) return Outcome.Failed("没有可删除的条目。")
        val failed = targets.filterNot { it.deleteRecursively() }
        val deleted = targets.size - failed.size
        if (deleted == 0) return Outcome.Failed("删除失败：" + failed.joinToString { it.name })
        val tail = if (failed.isEmpty()) "" else "，" + failed.size + " 项失败"
        return Outcome.Done("已删除 $deleted 项$tail")
    }

    fun rename(path: String, newName: String): Outcome {
        val target = file(path)
        // The workspace directory is the project; renaming it is renaming the project, which is a
        // catalog operation, not a file one.
        if (target == root) return Outcome.Failed("工作区根目录不能重命名。")
        if (!target.exists()) return Outcome.Failed("条目已经不在了。")
        if (!isValidName(newName)) return Outcome.Failed(NAME_REJECTED)
        if (target.name == newName) return Outcome.Failed("名称没有变化。")
        if (File(target.parentFile, newName).exists()) return Outcome.Failed("同级已经有叫「$newName」的条目。")
        return target.renameTo(File(target.parentFile, newName))
            .outcome("已重命名为「$newName」", "重命名失败：" + target.name)
    }

    fun copyTo(paths: List<String>, destDir: String): Outcome {
        val dest = file(destDir)
        if (!dest.isDirectory) return Outcome.Failed("目标目录不存在。")
        val sources = paths.map(::file).filter { it.exists() && it.parentFile != dest && it != root }
        if (sources.isEmpty()) return Outcome.Failed("没有可复制的条目。")
        val copied = sources.count { copyRecursively(it, File(dest, uniqueName(dest, it.name))) }
        return if (copied == 0) Outcome.Failed("复制失败。")
        else Outcome.Done("已复制 $copied 项到 ${labelOf(destDir)}")
    }

    /**
     * A move is a rename when it changes directory, and a copy-then-delete when the rename is
     * refused across a boundary. Sources already in the target and a directory aimed at its own
     * subtree are skipped rather than deleted underneath the caller.
     */
    fun moveTo(paths: List<String>, destDir: String): Outcome {
        val dest = file(destDir)
        val sources = paths.map(::file).filter { it.exists() && it != dest && it.parentFile != dest && it != root }
        if (sources.isEmpty()) return Outcome.Failed("没有可移动的条目：要么已经在目标里，要么不能放进自己的子树。")
        val moved = sources.count { source ->
            if (source.isDirectory && dest.absolutePath.startsWith(source.absolutePath + File.separator)) {
                false
            } else {
                val target = File(dest, uniqueName(dest, source.name))
                source.renameTo(target) || (copyRecursively(source, target) && source.deleteRecursively())
            }
        }
        return if (moved == 0) Outcome.Failed("移动失败：目标与来源相同，或目录不能放进自己的子树。")
        else Outcome.Done("已移动 $moved 项到 ${labelOf(destDir)}")
    }

    fun createDir(dir: String, name: String): Outcome = create(dir, name) { File(it.parentFile, it.name).mkdir() }

    fun createFile(dir: String, name: String): Outcome = create(dir, name) { File(it.parentFile, it.name).createNewFile() }

    private fun create(dir: String, name: String, make: (File) -> Boolean): Outcome {
        val parent = file(dir)
        if (!parent.isDirectory) return Outcome.Failed("目标目录不存在。")
        if (!isValidName(name)) return Outcome.Failed(NAME_REJECTED)
        val target = File(parent, name)
        if (target.exists()) return Outcome.Failed("同级已经有叫「$name」的条目。")
        return make(target).outcome("已创建「$name」", "创建失败：$name")
    }

    private fun copyRecursively(source: File, target: File): Boolean = runCatching {
        if (source.isDirectory) {
            target.mkdirs() && (source.listFiles()?.all { copyRecursively(it, File(target, it.name)) } ?: true)
        } else {
            source.copyTo(target, overwrite = false)
            target.exists()
        }
    }.getOrDefault(false)
}

data class WorkspaceEntry(
    val name: String,
    val isDir: Boolean,
    val sizeBytes: Long,
    val modifiedAt: Long,
)

/** An operation answered in the words the page shows, so nothing is translated twice. */
sealed class Outcome {
    abstract val message: String

    data class Done(override val message: String) : Outcome()
    data class Failed(override val message: String) : Outcome()
}

private fun Boolean.outcome(onTrue: String, onFalse: String): Outcome =
    if (this) Outcome.Done(onTrue) else Outcome.Failed(onFalse)

/** A name is only a name if it cannot also be a path. */
private fun isValidName(name: String): Boolean =
    name.isNotBlank() && name != "." && name != ".." && !name.contains('/') && !name.contains('\\')

private fun uniqueName(dir: File, name: String): String {
    if (!File(dir, name).exists()) return name
    val stem = name.substringBeforeLast('.', name)
    val extension = if (stem == name) "" else name.substringAfterLast('.')
    var index = 2
    while (File(dir, if (extension.isEmpty()) "$stem $index" else "$stem $index.$extension").exists()) index++
    return if (extension.isEmpty()) "$stem $index" else "$stem $index.$extension"
}

/** The last two segments: a workspace file is identified by what it is and where it sits. */
private fun labelOf(path: String): String =
    if (path.isEmpty()) "根目录" else path.split('/').takeLast(2).joinToString("/")

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)} MB"
}

/**
 * Past this a file is not something a person meant to open in a text tab. The old 512 KB ceiling
 * existed because the editor laid out every line; the viewport-scrolled editor composes only the
 * visible rows, so the bound now guards memory, not layout.
 */
private const val MAX_TEXT_BYTES = 4L * 1024 * 1024

private const val NAME_REJECTED = "名称不能为空，也不能含「/」或「..」。"
