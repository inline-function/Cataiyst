package com.cataiyst.plugin

/**
 * The built-ins, registered through the same door a plugin uses.
 *
 * That is the point of this file: there is no "internal path" a built-in takes that a plugin
 * cannot. If the editor tab needs something the extension API does not express, the API is wrong
 * and this file is where that shows up first.
 */
object BuiltIns {

    const val EDITOR = "editor"
    const val WEB = "web"
    const val URL_TEXT = "url-text"
    const val IMAGE = "image"
    const val VIDEO = "video"
    const val AUDIO = "audio"
    const val CONSOLE = "console"

    const val OUTPUT = "output"
    const val REPO = "repo"
    const val TERMINAL = "terminal"
    const val TASKS = "tasks"
    const val DIAGNOSTICS = "diagnostics"
    const val BUILD = "build"
    const val RUN = "run"
    const val ASSISTANT = "assistant"
    const val OUTLINE = "outline"

    fun tabKinds(): List<TabKind> = listOf(
        DeclaredTabKind(EDITOR, "编辑", "**", ViewSpec.Native(EDITOR)),
        DeclaredTabKind("markdown-preview", "预览", "**/*.md", ViewSpec.Markdown()),
        DeclaredTabKind(WEB, "网页", "http*://**", ViewSpec.Web()),
        // Opened deliberately by the file page, never claimed by a path pattern.
        DeclaredTabKind(URL_TEXT, "网页文本", null, ViewSpec.Text()),
        DeclaredTabKind(IMAGE, "图片", null, ViewSpec.Image),
        DeclaredTabKind(VIDEO, "视频", null, ViewSpec.Unknown("video")),
        DeclaredTabKind(AUDIO, "音频", null, ViewSpec.Unknown("audio")),
        DeclaredTabKind(CONSOLE, "控制台", null, ViewSpec.Unknown("console")),
    )

    fun panels(): List<PanelEntry> = listOf(
        PanelEntry(DIAGNOSTICS, "诊断", ViewSpec.Native(DIAGNOSTICS)),
        PanelEntry(BUILD, "编译", ViewSpec.Native(BUILD)),
        PanelEntry(RUN, "运行", ViewSpec.Native(RUN)),
        PanelEntry(ASSISTANT, "助手", ViewSpec.Native(ASSISTANT)),
        PanelEntry(TERMINAL, "终端", ViewSpec.Native(TERMINAL)),
        PanelEntry(REPO, "仓库", ViewSpec.Native(REPO)),
        PanelEntry(OUTLINE, "大纲", ViewSpec.Native(OUTLINE)),
    )

    /**
     * The template that has to exist even with no plugins: a directory and nothing else. Every
     * other template comes from a manifest, so "Python" is a plugin's answer, not a host constant.
     */
    fun templates(): List<ProjectTemplateContribution> = listOf(
        ProjectTemplateContribution(
            id = BLANK,
            title = "空白",
            description = "只建一个空目录。",
            accent = "neutral",
        ),
    )

    const val BLANK = "blank"

    /**
     * The built-in language contributions: markdown is highlighted through the host's own span
     * provider, everything else renders plain until a plugin teaches the host more. A zip plugin
     * can declare the same `highlight` id, or a new one the host learns to resolve.
     */
    fun languages(): List<LanguageContribution> = listOf(
        LanguageContribution(
            extensions = listOf(".md", ".markdown"),
            highlight = "markdown",
        ),
    )
}