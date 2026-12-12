package com.cataiyst.web

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.cataiyst.editor.highlight.SpanSource
import com.cataiyst.editor.markdown.markdownSpanSource
import com.cataiyst.editor.render.EditorSurface
import com.cataiyst.editor.render.EditorVScroll
import com.cataiyst.editor.state.EditorController

/**
 * The code surface, and it is the same surface the phone runs: the Android editor engine
 * moved to :editor's commonMain and draws its own rows here too. That is what makes markdown
 * highlighting identical on both sides instead of a web-only approximation.
 *
 * The only web-specific parts are the font (JetBrains Mono with a CJK fallback) and the span
 * source choice, which comes from the path exactly as the Android file page decides it.
 */
@Composable
internal fun CodeEditor(
    controller: EditorController,
    readOnly: Boolean,
    revision: Int,
    path: String = "Main.kt",
) {
    val style = com.cataiyst.design.editorStyle(fontFamily = editorFontFamily())
    val isMarkdown = path.endsWith(".md", ignoreCase = true) || path.endsWith(".markdown", ignoreCase = true)
    val spanSource: SpanSource = if (isMarkdown) {
        markdownSpanSource(controller.document)
    } else {
        SpanSource.None
    }
    val zoom: MutableState<Float> = remember { androidx.compose.runtime.mutableStateOf(1f) }
    val vertical = remember { EditorVScroll() }

    EditorSurface(
        controller = controller,
        style = style,
        modifier = Modifier.fillMaxSize(),
        spanSource = spanSource,
        acceptsInput = !readOnly,
        zoomState = zoom,
        vertical = vertical,
    )
}
