package com.cataiyst.app

import com.cataiyst.plugin.ManifestResult
import com.cataiyst.plugin.Manifests
import java.io.File
import java.util.zip.ZipFile

/**
 * Installs a plugin zip into the app's plugins directory.
 *
 * Two rules matter more than the copying: an entry may not escape the install directory (zip slip),
 * and a zip without a readable manifest installs nothing. Replacing an existing directory of the
 * same id is how an update works — there is no merge, because half of two versions is not a plugin.
 */
object PluginInstaller {

    data class Installed(val id: String, val dir: File, val tabs: Int, val panels: Int)

    sealed interface Result {
        data class Ok(val installed: Installed) : Result
        data class Failed(val reason: String) : Result
    }

    /**
     * Reads the manifest without installing anything, so the permission prompt can name what the
     * plugin asks for before a single file lands.
     */
    fun inspect(zip: File): com.cataiyst.plugin.ManifestResult {
        if (!zip.isFile) return com.cataiyst.plugin.ManifestResult.Rejected("找不到安装包：${zip.name}")
        val text = runCatching { readManifestText(zip) }.getOrNull()
            ?: return com.cataiyst.plugin.ManifestResult.Rejected("zip 里没有可读的 plugin.json")
        return Manifests.parse(text)
    }

    private fun readManifestText(zip: File): String? = ZipFile(zip).use { archive ->
        val names = archive.entries().toList().map { it.name }
        val entryName = when {
            names.contains("plugin.json") -> "plugin.json"
            else -> {
                val top = names.map { it.substringBefore('/') }.distinct()
                if (top.size == 1 && names.contains("${top.first()}/plugin.json")) {
                    "${top.first()}/plugin.json"
                } else {
                    null
                }
            }
        } ?: return@use null
        val entry = archive.getEntry(entryName) ?: return@use null
        archive.getInputStream(entry).use { it.readBytes().decodeToString() }
    }

    fun install(zip: File, root: File): Result {
        if (!zip.isFile) return Result.Failed("找不到安装包：${zip.name}")
        root.mkdirs()

        val temp = File(root, ".install-${System.nanoTime()}").also { it.mkdirs() }
        try {
            val entries = runCatching { ZipFile(zip).use { it.entries().toList() } }.getOrNull()
                ?: return Result.Failed("不是可读的 zip 文件")

            val names = entries.map { it.name }
            val prefix = when {
                names.contains("plugin.json") -> ""
                else -> {
                    val top = names.map { it.substringBefore('/') }.distinct()
                    if (top.size == 1 && names.contains("${top.first()}/plugin.json")) "${top.first()}/"
                    else return Result.Failed("zip 里没有 plugin.json（根目录或唯一子目录）")
                }
            }

            ZipFile(zip).use { archive ->
                for (entry in archive.entries()) {
                    if (entry.isDirectory) continue
                    val name = entry.name
                    if (!name.startsWith(prefix)) continue
                    val relative = name.removePrefix(prefix)
                    if (relative.isBlank()) continue
                    if (relative.startsWith("/") || relative.contains("..") || relative.contains(':')) {
                        return Result.Failed("zip 条目越界：$name")
                    }
                    val target = File(temp, relative)
                    val canonicalRoot = temp.canonicalFile
                    if (!target.canonicalPath.startsWith(canonicalRoot.path + File.separator) &&
                        target.canonicalPath != canonicalRoot.path
                    ) {
                        return Result.Failed("zip 条目越界：$name")
                    }
                    target.parentFile?.mkdirs()
                    archive.getInputStream(entry).use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }

            val manifestFile = File(temp, "plugin.json")
            val manifestText = runCatching { manifestFile.readText() }.getOrNull()
                ?: return Result.Failed("解压后没有 plugin.json")
            val manifest = when (val parsed = Manifests.parse(manifestText)) {
                is ManifestResult.Rejected -> return Result.Failed(parsed.reason)
                is ManifestResult.Accepted -> parsed.manifest
            }

            val safeId = manifest.id.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_')
            if (safeId.isBlank()) return Result.Failed("插件 id 不合法：${manifest.id}")

            val target = File(root, safeId)
            if (target.exists() && !target.deleteRecursively()) {
                return Result.Failed("旧版本删不掉：$safeId")
            }
            if (!temp.renameTo(target)) {
                if (!temp.copyRecursively(target, overwrite = true)) {
                    return Result.Failed("安装目录写入失败")
                }
            }
            return Result.Ok(
                Installed(safeId, target, manifest.contributes.tabs.size, manifest.contributes.panels.size),
            )
        } finally {
            if (temp.exists()) temp.deleteRecursively()
        }
    }
}