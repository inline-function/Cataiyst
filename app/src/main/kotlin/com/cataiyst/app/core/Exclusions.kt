package com.cataiyst.app.core

/**
 * Folders no walker should descend into, in one place because three consumers ask the same
 * question: project search, the file watcher, and the directory listing handed to the local server.
 *
 * The base set is what every platform shares. The platform additions are the places where walking
 * is not merely wasteful but dangerous or meaningless — a recycle bin, a system directory, another
 * app's private data. A project may add its own through `.cataiyst/exclude`, and may not remove the
 * base set: "excluded" is a property of the workspace, not a preference.
 */
object Exclusions {

    val base: Set<String> = setOf(".git", ".gradle", "node_modules", "build", ".cataiyst/tmp")

    private val android = setOf("Android/data", "Android/obb")

    private val windows = setOf(
        "AppData", "Windows", "\$RECYCLE.BIN", "System Volume Information",
    )

    private val mac = setOf(".Trash", "Library/Caches")

    fun defaults(kind: PlatformKind): Set<String> = base + when (kind) {
        PlatformKind.Android -> android
        PlatformKind.Windows -> windows
        PlatformKind.Mac -> mac
        PlatformKind.Linux -> emptySet()
    }

    /** Project additions are merged, never subtracted; blank and malformed entries are dropped. */
    fun merge(project: Iterable<String>, kind: PlatformKind): Set<String> {
        val extra = project.asSequence()
            .map { it.trim().replace('\\', '/').trim('/') }
            .filter { it.isNotEmpty() && it != "." && it != ".." && !it.startsWith("/") }
            .toSet()
        return defaults(kind) + extra
    }

    fun isExcluded(relativePath: String, rules: Set<String>, caseInsensitive: Boolean = false): Boolean {
        val path = relativePath.replace('\\', '/').trim('/')
        if (path.isEmpty()) return false
        val segments = path.split('/')
        return rules.any { rule ->
            val clean = rule.trim('/')
            if (clean.isEmpty()) return@any false
            if (clean.contains('/')) {
                path == clean || path.startsWith("$clean/")
            } else {
                segments.any { it.equals(clean, ignoreCase = caseInsensitive) }
            }
        }
    }
}