package com.cataiyst.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cataiyst.plugin.DeclaredTabKind
import com.cataiyst.plugin.LanguageContribution
import com.cataiyst.plugin.ManifestResult
import com.cataiyst.plugin.Manifests
import com.cataiyst.plugin.PanelEntry
import com.cataiyst.plugin.TabKind
import java.io.File

/**
 * Reads installed plugins from `<app data>/plugins/<id>/plugin.json`.
 *
 * A plugin that cannot be read is reported, not skipped: a manifest with a newer API is a fact the
 * user has to see, because the alternative — the plugin silently doing half its job — is the
 * failure mode this report exists for.
 */
internal class PluginHost(private val pluginsDir: File) {

    data class Loaded(
        val tabs: List<TabKind> = emptyList(),
        val panels: List<PanelEntry> = emptyList(),
        val languages: List<LanguageContribution> = emptyList(),
        val rejected: List<String> = emptyList(),
        val installed: Int = 0,
        val manifests: Map<String, com.cataiyst.plugin.PluginManifest> = emptyMap(),
        /** Installed but switched off: its files stay, its contributions do not. */
        val disabled: Set<String> = emptySet(),
        /** Templates every installed plugin offers, regardless of its own `appliesTo`. */
        val templates: List<com.cataiyst.plugin.ProjectTemplateContribution> = emptyList(),
    ) {
        /**
         * The same plugin set, narrowed to one project's template. A plugin with no `appliesTo`
         * keeps contributing everywhere; one that named templates disappears from the projects it
         * did not name — tabs, panels, languages and the manifest map used to resolve scripts.
         */
        fun forProject(template: String): Loaded {
            if (manifests.values.all { it.appliesToProject(template) }) return this
            val allowed = manifests.values
                .filter { it.appliesToProject(template) }
                .map { it.id }
                .toSet()
            return copy(
                tabs = tabs.filter { it.id.substringBeforeLast('/') in allowed },
                panels = panels.filter { it.id.substringBeforeLast('/') in allowed },
                languages = allowed.flatMap { manifests[it]?.contributes?.languages.orEmpty() },
                manifests = manifests.filterKeys { it in allowed },
            )
        }
    }

    val root: File get() = pluginsDir

    /** Reads a script a plugin declared, refusing paths that would leave its own directory. */
    fun scriptSource(pluginId: String, entry: String): String? {
        val safe = entry.trim().removePrefix("./")
        if (safe.isEmpty() || safe.startsWith("/") || safe.contains("..")) return null
        return runCatching { File(File(root, pluginId), safe).readText() }.getOrNull()
    }

    companion object {
        @Volatile
        private var cached: Loaded? = null

        /** Bumped on reload so a page that already composed rebuilds against the new plugins. */
        var generation by mutableStateOf(0)
            private set

        /** One read per process: every project page and the settings row share the same result. */
        fun get(context: Context): Loaded = cached ?: synchronized(this) {
            cached ?: PluginHost(File(context.filesDir, "plugins"))
                .also { BuiltinPlugins.ensure(context) }
                .load(PluginState.disabled(context))
                .also { cached = it }
        }

        /** Drops the cache so the next [get] re-reads the plugins directory. */
        fun reload(context: Context): Loaded = synchronized(this) {
            cached = null
            generation++
            BuiltinPlugins.ensure(context)
            PluginHost(File(context.filesDir, "plugins")).load(PluginState.disabled(context))
                .also { cached = it }
        }
    }

    fun load(disabled: Set<String> = emptySet()): Loaded {
        root.mkdirs()
        val directories = root.listFiles()?.filter { it.isDirectory }.orEmpty()
        val tabs = ArrayList<TabKind>()
        val panels = ArrayList<PanelEntry>()
        val languages = ArrayList<LanguageContribution>()
        val templates = ArrayList<com.cataiyst.plugin.ProjectTemplateContribution>()
        val rejected = ArrayList<String>()
        val manifests = LinkedHashMap<String, com.cataiyst.plugin.PluginManifest>()
        val off = LinkedHashSet<String>()

        directories.forEach { dir ->
            val manifestFile = File(dir, "plugin.json")
            if (!manifestFile.isFile) {
                rejected += "${dir.name}：缺少 plugin.json"
                return@forEach
            }
            val text = runCatching { manifestFile.readText() }.getOrNull()
            if (text == null) {
                rejected += "${dir.name}：plugin.json 读不出来"
                return@forEach
            }
            when (val result = Manifests.parse(text)) {
                is ManifestResult.Rejected -> rejected += "${dir.name}：${result.reason}"
                is ManifestResult.Accepted -> {
                    val manifest = result.manifest
                    manifests[manifest.id] = manifest
                    // Switched off: keep the manifest so the plugin page can list and re-enable
                    // it, but contribute nothing to the shell.
                    if (manifest.id in disabled) {
                        off += manifest.id
                        return@forEach
                    }
                    manifest.contributes.tabs.forEach { tab ->
                        tabs += DeclaredTabKind(
                            id = "${manifest.id}/${tab.id}",
                            title = tab.title.ifBlank { tab.id },
                            match = tab.match,
                            view = tab.view,
                        )
                    }
                    manifest.contributes.panels.forEach { panel ->
                        panels += PanelEntry(
                            id = "${manifest.id}/${panel.id}",
                            title = panel.title.ifBlank { panel.id },
                            view = panel.view,
                        )
                    }
                    manifest.contributes.languages.forEach { language ->
                        languages += language
                    }
                    // Templates are global by nature: the chooser needs them before a project
                    // exists, so `appliesTo` is not consulted here.
                    templates += manifest.contributes.templates
                }
            }
        }

        android.util.Log.i(
            "CataiystPlugins",
            "installed=${directories.size} tabs=${tabs.size} panels=${panels.size} languages=${languages.size} rejected=$rejected",
        )
        return Loaded(tabs, panels, languages, rejected, directories.size, manifests, off, templates)
    }
}