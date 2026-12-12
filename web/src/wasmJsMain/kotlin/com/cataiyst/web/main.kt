package com.cataiyst.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document

/**
 * The wasm entry point. ComposeViewport owns the canvas under body; everything visible is
 * drawn by App(), so the host page stays a title and a script tag.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport(document.body!!) {
        App()
    }
}
