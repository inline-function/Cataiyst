package com.cataiyst.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Editor preferences that are not per project: how code is drawn is a property of the reader, not
 * of the repository.
 *
 * Ligatures default to on because they are what the font was designed for; turning them off is for
 * the reader who wants `!=` to look like two characters while they type.
 */
object EditorSettings {

    private const val PREFS = "editor_prefs"
    private var prefs: SharedPreferences? = null

    var ligatures by mutableStateOf(true)
        private set

    /** Off by default: a file outside the workspace opens read-only until this is switched on. */
    var allowExternalEdit by mutableStateOf(false)
        private set

    /**
     * On by default: the caret settles on its target with a spring instead of a fixed-duration tween,
     * so a long jump reads as a flick and a short one as a step. Turning it off restores the
     * plain move for readers who find the overshoot distracting.
     */
    var elasticCaret by mutableStateOf(true)
        private set

    /**
     * Off by default: the symbol bar under the editor keeps one scrolling lane, which is all a
     * phone's thumb needs. On, the symbols wrap onto as many rows as they ask for.
     */
    var symbolBarFull by mutableStateOf(false)
        private set

    /** Off by default: the control keys (tab, caret moves) are rare enough to be a tap away. */
    var symbolControls by mutableStateOf(false)
        private set

    /** On by default: a sticky Ctrl/Alt/Shift opens the shortcut list above the control row. */
    var shortcutOverlay by mutableStateOf(true)
        private set

    fun attach(context: Context) {
        val loaded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = loaded
        ligatures = loaded.getBoolean("ligatures", true)
        allowExternalEdit = loaded.getBoolean("allowExternalEdit", false)
        elasticCaret = loaded.getBoolean("elasticCaret", true)
        symbolBarFull = loaded.getBoolean("symbolBarFull", false)
        symbolControls = loaded.getBoolean("symbolControls", false)
        shortcutOverlay = loaded.getBoolean("shortcutOverlay", true)
    }

    fun updateLigatures(on: Boolean) {
        ligatures = on
        prefs?.edit()?.putBoolean("ligatures", on)?.apply()
    }

    fun updateAllowExternalEdit(on: Boolean) {
        allowExternalEdit = on
        prefs?.edit()?.putBoolean("allowExternalEdit", on)?.apply()
    }

    fun updateElasticCaret(on: Boolean) {
        elasticCaret = on
        prefs?.edit()?.putBoolean("elasticCaret", on)?.apply()
    }

    fun updateSymbolBarFull(on: Boolean) {
        symbolBarFull = on
        prefs?.edit()?.putBoolean("symbolBarFull", on)?.apply()
    }

    fun updateSymbolControls(on: Boolean) {
        symbolControls = on
        prefs?.edit()?.putBoolean("symbolControls", on)?.apply()
    }

    fun updateShortcutOverlay(on: Boolean) {
        shortcutOverlay = on
        prefs?.edit()?.putBoolean("shortcutOverlay", on)?.apply()
    }
}