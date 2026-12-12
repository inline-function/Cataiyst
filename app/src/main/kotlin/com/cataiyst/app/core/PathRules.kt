package com.cataiyst.app.core

/** The OS a shell runs on. Not "Android vs not": desktop has three genuinely different rule sets. */
enum class PlatformKind { Android, Windows, Mac, Linux }

/**
 * How paths behave on this platform, kept as data rather than as `if (isWindows)` calls scattered
 * through the workspace layer.
 *
 * [maxLength] is deliberately shorter than any platform's real limit: a path that only fits on one
 * machine is not a workspace path, and leaving room is cheaper than a write that fails after the
 * caller has already spent a minute producing its content.
 */
data class PathRules(
    val caseInsensitive: Boolean = false,
    val reservedNames: Set<String> = emptySet(),
    val forbidTrailingDotOrSpace: Boolean = false,
    val maxLength: Int = 240,
)

object PlatformPaths {

    private val windowsReserved = buildSet {
        addAll(listOf("con", "prn", "aux", "nul"))
        (1..9).forEach {
            add("com$it")
            add("lpt$it")
        }
    }

    val Posix = PathRules()

    val Windows = PathRules(
        caseInsensitive = true,
        reservedNames = windowsReserved,
        forbidTrailingDotOrSpace = true,
    )

    fun rulesFor(kind: PlatformKind): PathRules = when (kind) {
        PlatformKind.Windows -> Windows
        PlatformKind.Android, PlatformKind.Mac, PlatformKind.Linux -> Posix
    }
}

sealed interface PathCheck {
    data class Valid(val path: String) : PathCheck
    data class Invalid(val reason: String) : PathCheck
}

/**
 * The one gate every workspace-relative path goes through: files the page opens, paths the caller
 * writes, paths git is handed. A path that is only checked by whoever happened to remember is a
 * path that eventually escapes the workspace.
 */
object WorkspacePath {

    fun check(raw: String, rules: PathRules = PlatformPaths.Posix): PathCheck {
        if (raw.isEmpty()) return PathCheck.Invalid("路径为空。")
        // Leading or trailing whitespace is refused rather than trimmed: on Windows it is illegal
        // anyway, and on POSIX "name " and "name" are two different files, so silently picking one
        // is how a write lands somewhere the caller did not name.
        if (raw != raw.trim()) return PathCheck.Invalid("路径首尾不能有空白。")
        val trimmed = raw
        if (trimmed.startsWith("/") || trimmed.startsWith("\\")) {
            return PathCheck.Invalid("路径必须相对工作区，不能以分隔符开头。")
        }
        if (trimmed.length >= 2 && trimmed[1] == ':' && trimmed[0].isLetter()) {
            return PathCheck.Invalid("路径不能带盘符。")
        }
        if (trimmed.contains('\\')) {
            return PathCheck.Invalid("路径分隔符统一用 /。")
        }
        if (trimmed.length > rules.maxLength) {
            return PathCheck.Invalid("路径太长（上限 ${rules.maxLength} 字符）。")
        }

        val segments = trimmed.split('/')
        for (segment in segments) {
            if (segment.isEmpty()) return PathCheck.Invalid("路径里有空段。")
            if (segment == "." || segment == "..") return PathCheck.Invalid("路径不能含 . 或 ..。")
            if (segment.any { it < ' ' }) return PathCheck.Invalid("路径里有控制字符。")
            if (segment.contains(':')) return PathCheck.Invalid("路径不能含冒号（Windows 数据流）。")
            if (rules.forbidTrailingDotOrSpace && (segment.endsWith('.') || segment.endsWith(' '))) {
                return PathCheck.Invalid("Windows 不接受以点或空格结尾的名字。")
            }
            val stem = segment.substringBefore('.').lowercase()
            if (rules.caseInsensitive && stem in rules.reservedNames) {
                return PathCheck.Invalid("${segment} 是 Windows 保留名。")
            }
        }
        return PathCheck.Valid(segments.joinToString("/"))
    }
}