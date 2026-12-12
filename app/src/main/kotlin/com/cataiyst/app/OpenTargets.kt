package com.cataiyst.app

import com.cataiyst.plugin.BuiltIns
import java.io.File

/**
 * What the file page's path box was asked to open, decided from the string alone.
 *
 * The drawer turns most of these straight into tabs; the three "choice" cases are the ones the
 * user has to answer, because the same bytes have two honest openings.
 */
internal sealed interface OpenTarget {
    val label: String

    /** A text file. [external] targets are outside the workspace and open read-only by default. */
    data class Editor(
        override val label: String,
        val target: String,
        val external: Boolean,
    ) : OpenTarget

    data class Web(override val label: String, val url: String) : OpenTarget

    data class UrlText(override val label: String, val url: String) : OpenTarget

    data class Media(override val label: String, val kindId: String, val file: File) : OpenTarget

    data class Console(override val label: String, val relativePath: String) : OpenTarget

    /** A web address or an HTML file: text or rendered page. */
    data class HtmlChoice(
        override val label: String,
        val url: String?,
        val fileTarget: String?,
        val external: Boolean,
    ) : OpenTarget

    /** A script: edit it, or run it and read the console. */
    data class ScriptChoice(
        override val label: String,
        val editorTarget: String,
        val consolePath: String?,
        val external: Boolean,
    ) : OpenTarget

    data class Unknown(override val label: String, val target: String, val external: Boolean) : OpenTarget

    data class Message(override val label: String) : OpenTarget
}

private val TEXT_EXTENSIONS = setOf(
    "txt", "text", "log", "csv", "tsv", "json", "jsonl", "xml", "yml", "yaml", "toml", "ini",
    "conf", "cfg", "properties", "gradle", "kts", "kt", "java", "js", "mjs", "cjs", "ts", "tsx",
    "jsx", "css", "scss", "less", "html", "htm", "sh", "bash", "zsh", "py", "rb", "go", "rs",
    "c", "h", "cc", "cpp", "hpp", "cs", "php", "sql", "svg", "md", "markdown", "rst", "tex",
    "gitignore", "env", "dockerfile", "makefile",
)

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif")
private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "3gp", "mov", "m4v")
private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus")

/** The in-app tab a media path belongs to, or null when it is not media. */
internal fun mediaKindFor(path: String): String? {
    val extension = path.substringAfterLast('.', "").lowercase()
    return when (extension) {
        in IMAGE_EXTENSIONS -> BuiltIns.IMAGE
        in VIDEO_EXTENSIONS -> BuiltIns.VIDEO
        in AUDIO_EXTENSIONS -> BuiltIns.AUDIO
        else -> null
    }
}

/** HTML has two honest in-app openings: the editor or the built-in web tab. */
internal fun isHtmlPath(path: String): Boolean {
    val extension = path.substringAfterLast('.', "").lowercase()
    return extension == "html" || extension == "htm"
}

// File-icon classification lives in :design so the Android shell and the wasm shell draw
// the same badge for the same path. These aliases keep this package's existing call sites.
internal typealias FileIconKind = com.cataiyst.design.FileIconKind

internal fun fileIconKindFor(path: String): FileIconKind = com.cataiyst.design.fileIconKindFor(path)
internal fun fileIconBadgeFor(path: String): String = com.cataiyst.design.fileIconBadgeFor(path)

internal fun isWebUrl(raw: String): Boolean {
    val value = raw.trim()
    return value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)
}

/**
 * Classify one path or address.
 *
 * Relative paths resolve under the workspace; anything absolute is an outside file. A file whose
 * extension is unknown is still opened as text when the first kilobytes read as text — the
 * dialog is for the genuinely opaque ones.
 */
internal fun classifyOpen(raw: String, workspace: Workspace): OpenTarget {
    val input = raw.trim()
    if (input.isEmpty()) return OpenTarget.Message("先输入一个路径或网址。")
    if (isWebUrl(input)) {
        return OpenTarget.HtmlChoice(label = hostOf(input), url = input, fileTarget = null, external = false)
    }

    val root = runCatching { workspace.root.canonicalFile }.getOrDefault(workspace.root)
    val typed = File(input)
    val file = if (typed.isAbsolute) typed else File(workspace.root, input)
    val canonical = runCatching { file.canonicalFile }.getOrDefault(file)
    val inside = runCatching {
        canonical == root || canonical.path.startsWith(root.path + File.separator)
    }.getOrDefault(false)
    val external = !inside
    val relative = runCatching { canonical.relativeTo(root).path.replace(File.separatorChar, '/') }
        .getOrDefault(file.name)
    val label = file.name.ifBlank { canonical.name }

    if (!file.exists()) return OpenTarget.Message("找不到：$input")
    if (file.isDirectory) return OpenTarget.Message("$input 是一个目录。")

    val editorTarget = if (external) "ext:${canonical.path}" else relative
    val extension = file.extension.lowercase()

    return when {
        extension == "html" || extension == "htm" -> OpenTarget.HtmlChoice(
            label = label,
            url = null,
            fileTarget = canonical.path,
            external = external,
        )

        extension == "js" || extension == "mjs" || extension == "sh" || extension == "bash" ->
            OpenTarget.ScriptChoice(
                label = label,
                editorTarget = editorTarget,
                // Only files the guest can see (inside the workspace) are runnable.
                consolePath = relative.takeUnless { external },
                external = external,
            )

        extension in IMAGE_EXTENSIONS ->
            OpenTarget.Media(label, BuiltIns.IMAGE, canonical)

        extension in VIDEO_EXTENSIONS ->
            OpenTarget.Media(label, BuiltIns.VIDEO, canonical)

        extension in AUDIO_EXTENSIONS ->
            OpenTarget.Media(label, BuiltIns.AUDIO, canonical)

        extension in TEXT_EXTENSIONS || extension == "md" || extension == "markdown" || looksTextual(file) ->
            OpenTarget.Editor(label = label, target = editorTarget, external = external)

        else -> OpenTarget.Unknown(label = label, target = editorTarget, external = external)
    }
}

/** A file whose first page decodes as text is a text file, whatever its name. */
internal fun looksTextual(file: File): Boolean = runCatching {
    if (file.length() == 0L) return@runCatching true
    file.inputStream().use { stream ->
        val buffer = ByteArray(4096)
        val read = stream.read(buffer)
        if (read <= 0) return@runCatching true
        var suspicious = 0
        for (i in 0 until read) {
            val byte = buffer[i].toInt() and 0xFF
            if (byte == 0) return@runCatching false
            val printable = byte == 9 || byte == 10 || byte == 13 || byte in 32..126 ||
                byte >= 0xC0 // UTF-8 continuation/lead bytes; the decoder below is the real check
            if (!printable) suspicious++
        }
        suspicious * 10 < read
    }
}.getOrDefault(false)

private fun hostOf(url: String): String =
    runCatching { java.net.URI(url).host ?: url }.getOrNull()?.removePrefix("www.").orEmpty().ifBlank { url }

/** Kind ids duplicated here would drift from the registry; these must stay equal to BuiltIns'. */
internal object BuiltInsIds {
    const val IMAGE = "image"
    const val VIDEO = "video"
    const val AUDIO = "audio"
}