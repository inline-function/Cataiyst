package com.cataiyst.plugin

/**
 * The permission names a manifest declares, and the check a shell performs before honouring a
 * contribution.
 *
 * Scope lives on the plugin, so the answer to "may this view read the workspace" is a fact in
 * `plugin.json`, not an assumption made by the renderer.
 */
object Permissions {
    const val WORKSPACE_READ = "workspace:read"
    const val UI_TABS = "ui:tabs"
    const val UI_PANELS = "ui:panels"
    const val UI_COMMANDS = "ui:commands"

    fun missing(manifest: PluginManifest, required: List<String>): List<String> =
        required.filterNot { it in manifest.permissions }
}