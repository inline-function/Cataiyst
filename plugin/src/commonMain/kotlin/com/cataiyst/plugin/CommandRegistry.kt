package com.cataiyst.plugin

/**
 * A command a plugin contributes, with the manifest's permissions attached.
 *
 * [run] is the script entry the host executes. There is no built-in command path here: the shell's
 * own commands already exist as editor actions, and inventing a second executor for plugins is how
 * two behaviour entries appear where the product promises one.
 */
data class CommandEntry(
    val id: String,
    val title: String,
    val pluginId: String,
    val run: String,
    val permissions: Set<String>,
)

object Commands {

    /**
     * Only manifests that asked for `ui:commands` contribute. Parsing a command is not permission
     * to run it — the same rule the tab and panel registries already follow.
     */
    fun of(manifests: Collection<PluginManifest>): List<CommandEntry> =
        manifests.flatMap { manifest ->
            if (Permissions.UI_COMMANDS !in manifest.permissions) {
                emptyList()
            } else {
                manifest.contributes.commands.mapNotNull { command ->
                    val run = command.run
                    if (command.id.isBlank() || run.isNullOrBlank()) {
                        null
                    } else {
                        CommandEntry(
                            id = "${manifest.id}/${command.id}",
                            title = command.title.ifBlank { command.id },
                            pluginId = manifest.id,
                            run = run,
                            permissions = manifest.permissions,
                        )
                    }
                }
            }
        }
}