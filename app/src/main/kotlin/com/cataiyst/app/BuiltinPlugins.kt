package com.cataiyst.app

import android.content.Context
import java.io.File

/**
 * Plugins the APK carries and the user cannot remove.
 *
 * They are ordinary plugins on disk: the shell reads their manifest through the same loader, and
 * their contributions are scoped by the same rules. What is special is that their files are
 * refreshed from assets on every process start and their switches are ignored — the Python
 * template and its language support are part of the product, not something an "卸载" can break.
 */
internal object BuiltinPlugins {

    /** Ids that [PluginState] refuses to disable and the plugins page refuses to uninstall. */
    val ids: Set<String> = setOf("cataiyst.python")

    fun isBuiltin(id: String): Boolean = id in ids

    fun ensure(context: Context) {
        val root = File(context.filesDir, "plugins")
        ids.forEach { id ->
            val asset = "builtin-plugins/$id/plugin.json"
            val text = runCatching { context.assets.open(asset).use { it.readBytes().decodeToString() } }
                .getOrNull() ?: return@forEach
            val dir = File(root, id).apply { mkdirs() }
            val file = File(dir, "plugin.json")
            if (!file.isFile || file.readText() != text) {
                runCatching { file.writeText(text) }
            }
        }
    }
}
