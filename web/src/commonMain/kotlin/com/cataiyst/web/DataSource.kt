package com.cataiyst.web

/**
 * Where the web shell's files come from.
 *
 * The Android app already serves its workspaces over loopback HTTP (notes/local-server-api.md,
 * port 8737, bearer token). The web shell talks to that same service when a base URL and token
 * are supplied, and falls back to the in-memory sample project otherwise, so the shell is
 * always openable — a demo with no phone attached is still a demo.
 */
internal sealed interface DataSource {
    data class LocalApi(val baseUrl: String, val token: String) : DataSource
    data object Sample : DataSource
}

internal data class ProjectEntry(val id: String, val name: String, val lastOpened: String = "")

internal data class FileNode(val path: String, val isDir: Boolean, val content: String = "")

internal data class GitEntry(val code: String, val path: String, val staged: Boolean, val untracked: Boolean)
internal data class GitSnapshot(val branch: String, val clean: Boolean, val entries: List<GitEntry>)

/** The sample project the shell opens with no server configured. */
internal val sampleFiles: List<FileNode> = listOf(
    FileNode("src", true),
    FileNode("Main.kt", false, "package com.example\n\nfun main() {\n    println(\"hello\")\n}\n"),
    FileNode(
        "README.md", false,
        "# Cataiyst\n\n- [x] 设计系统迁移\n- [ ] wasm 外壳\n\n> 同一段文字，在两端长得一样。\n\n```kotlin\nfun main() = println(\"hi\")\n```\n",
    ),
    FileNode("notes.md", false, "# 笔记\n\n普通段落。\n\n## 小节\n\n- 列表项\n- 另一项\n"),
)

internal val sampleProjects: List<ProjectEntry> = listOf(
    ProjectEntry("cataiyst", "Cataiyst", "刚刚打开"),
    ProjectEntry("notes", "随手记", "昨天"),
)

/**
 * The shell's view of one project, whatever the source.
 *
 * [fromServer] decides whether rows are placeholders that refresh in place or the only copy:
 * with the sample source the list is static, with the local service it is replaced by
 * whatever /v1/files returned, and an empty answer means an empty project, not a sample one.
 */
internal data class ProjectData(
    val files: List<FileNode>,
    val fromServer: Boolean,
    val git: GitSnapshot? = null,
)
