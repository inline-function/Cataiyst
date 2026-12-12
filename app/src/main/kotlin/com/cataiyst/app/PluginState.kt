package com.cataiyst.app

import android.content.Context

/**
 * Which installed plugins are switched off.
 *
 * Disabling is not uninstalling: the files stay, the manifest stays readable, and the plugin page
 * can turn it back on. What changes is whether its tabs, panels and commands reach the shell.
 */
object PluginState {

    private const val PREFS = "plugin_state"
    private const val DISABLED = "disabled"

    fun disabled(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(DISABLED, emptySet())
            .orEmpty() - BuiltinPlugins.ids

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        // A built-in is part of the product; its switch is not a user preference.
        if (BuiltinPlugins.isBuiltin(id)) return
        val current = disabled(context).toMutableSet()
        if (enabled) current -= id else current += id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(DISABLED, current)
            .apply()
    }

    fun forget(context: Context, id: String) = setEnabled(context, id, true)
}