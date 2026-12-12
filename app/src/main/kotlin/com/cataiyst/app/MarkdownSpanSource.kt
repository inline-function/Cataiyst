package com.cataiyst.app

// The markdown span source now lives in :editor (com.cataiyst.editor.markdown) so the web
// shell highlights markdown with the same code. These aliases keep this package's call sites.
const val ToggleCheckboxId = com.cataiyst.editor.markdown.ToggleCheckboxId
const val SelectMentionId = com.cataiyst.editor.markdown.SelectMentionId

@androidx.compose.runtime.Composable
fun markdownSpanSource(document: com.cataiyst.editor.model.EditorDocument):
    com.cataiyst.editor.highlight.SpanSource =
    com.cataiyst.editor.markdown.markdownSpanSource(document)

@androidx.compose.runtime.Composable
fun rememberMarkdownActivations(controller: com.cataiyst.editor.state.EditorController):
    (String, com.cataiyst.editor.model.DocumentRange) -> Unit =
    com.cataiyst.editor.markdown.rememberMarkdownActivations(controller)
