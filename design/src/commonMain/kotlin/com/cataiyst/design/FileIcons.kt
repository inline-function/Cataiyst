package com.cataiyst.design

/**
 * What the drawer's file icon says. The badge word is the extension itself, uppercase,
 * so the row reads in the same letters the filename already ends with.
 *
 * Lives here, not in the Android app: the web shell draws the same row, and two copies of
 * this mapping would drift the moment one extension list is edited.
 */
enum class FileIconKind(val badge: String) {
    Markdown("MD"),
    Text("TXT"),
    Data("{}"),
    Code("CODE"),
    Web("</>"),
    Image("IMG"),
    Video("MP4"),
    Audio("MP3"),
    Archive("ZIP"),
    Plain(""),
}

/** Extensions that open straight into the markdown reader, badge and all. */
private val MARKDOWN_EXTENSIONS = setOf("md", "markdown")

/** Structured text that is data before it is prose. */
private val DATA_EXTENSIONS = setOf(
    "csv", "tsv", "json", "jsonl", "xml", "yml", "yaml", "toml", "ini", "conf", "cfg",
    "properties", "env", "sql",
)

/** Code in the languages this editor knows how to highlight or run. */
private val CODE_EXTENSIONS = setOf(
    "kt", "kts", "java", "js", "mjs", "cjs", "ts", "tsx", "jsx", "css", "scss", "less",
    "sh", "bash", "py", "rb", "go", "rs", "c", "h", "cc", "cpp", "hpp", "cs", "php",
    "gradle", "dockerfile", "makefile", "gitignore", "svg", "tex", "rst",
)

/** Compressed bundles the workspace carries around. */
private val ARCHIVE_EXTENSIONS = setOf("zip", "tar", "gz", "tgz", "xz", "bz2", "7z", "rar")

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif")
private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "3gp", "mov", "m4v")
private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus")

private val TEXT_EXTENSIONS = setOf(
    "txt", "text", "log", "csv", "tsv", "json", "jsonl", "xml", "yml", "yaml", "toml", "ini",
    "conf", "cfg", "properties", "gradle", "kts", "kt", "java", "js", "mjs", "cjs", "ts", "tsx",
    "jsx", "css", "scss", "less", "html", "htm", "sh", "bash", "zsh", "py", "rb", "go", "rs",
    "c", "h", "cc", "cpp", "hpp", "cs", "php", "sql", "svg", "md", "markdown", "rst", "tex",
    "gitignore", "env", "dockerfile", "makefile",
)

/** The icon a file row should draw for [path]. Pure so the mapping is testable off-device. */
fun fileIconKindFor(path: String): FileIconKind {
    val name = path.substringAfterLast('/').lowercase()
    val extension = name.substringAfterLast('.', "").lowercase()
    return when {
        extension in MARKDOWN_EXTENSIONS -> FileIconKind.Markdown
        extension in IMAGE_EXTENSIONS -> FileIconKind.Image
        extension in VIDEO_EXTENSIONS -> FileIconKind.Video
        extension in AUDIO_EXTENSIONS -> FileIconKind.Audio
        extension in ARCHIVE_EXTENSIONS -> FileIconKind.Archive
        extension == "html" || extension == "htm" -> FileIconKind.Web
        extension in DATA_EXTENSIONS -> FileIconKind.Data
        extension in CODE_EXTENSIONS -> FileIconKind.Code
        extension in TEXT_EXTENSIONS -> FileIconKind.Text
        else -> FileIconKind.Plain
    }
}

/** The badge word for one path: the extension itself, capped so the glyph stays legible. */
fun fileIconBadgeFor(path: String): String {
    val extension = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
    return when (fileIconKindFor(path)) {
        FileIconKind.Code -> extension.uppercase().take(4)
        FileIconKind.Data -> if (extension == "json" || extension == "jsonl") "{}" else extension.uppercase().take(4)
        FileIconKind.Web -> "</>"
        FileIconKind.Markdown -> "MD"
        FileIconKind.Text -> if (extension == "log") "LOG" else "TXT"
        FileIconKind.Image -> "IMG"
        FileIconKind.Video -> "MP4"
        FileIconKind.Audio -> "MP3"
        FileIconKind.Archive -> "ZIP"
        FileIconKind.Plain -> ""
    }
}
