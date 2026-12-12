package com.cataiyst.plugin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class PluginManifest(
    val id: String,
    val version: String,
    val api: Int,
    val permissions: Set<String>,
    val contributes: Contributions,
    /** One or two sentences for the plugin card; empty when the author wrote none. */
    val description: String = "",
    /**
     * Project template ids this plugin applies to. Empty means every project — the old behaviour,
     * so an existing manifest keeps working without a rewrite. A Python plugin says `["python"]`
     * and its tabs, languages and commands stay out of a blank web project.
     */
    val appliesTo: Set<String> = emptySet(),
) {
    /** True for a plugin that should be loaded into [template]'s project. */
    fun appliesToProject(template: String): Boolean =
        appliesTo.isEmpty() || template in appliesTo
}

data class Contributions(
    val tabs: List<TabContribution> = emptyList(),
    val panels: List<PanelContribution> = emptyList(),
    val commands: List<CommandContribution> = emptyList(),
    val keybindings: List<Keybinding> = emptyList(),
    val languages: List<LanguageContribution> = emptyList(),
    val templates: List<ProjectTemplateContribution> = emptyList(),
)

data class TabContribution(val id: String, val title: String, val match: String?, val view: ViewSpec)
data class PanelContribution(val id: String, val title: String, val view: ViewSpec)
data class CommandContribution(val id: String, val title: String, val run: String?)
data class Keybinding(val command: String, val key: String)
data class LanguageContribution(
    val extensions: List<String>,
    val lsp: LspServer? = null,
    /** Id of a built-in span provider the host maps to a SpanSource; null = plain text. */
    val highlight: String? = null,
)
data class LspServer(val command: String, val args: List<String> = emptyList())

/**
 * A project template a plugin brings to 创建工作区.
 *
 * Templates are the one contribution that is read regardless of [PluginManifest.appliesTo]: the
 * chooser has to show "Python" before a Python project exists. Everything else a plugin contributes
 * is scoped by the template the project was created with.
 */
data class ProjectTemplateContribution(
    val id: String,
    val title: String,
    /** Small label after the project name; empty = no badge. */
    val badge: String = "",
    /** Name of a host colour role: green / blue / violet / neutral. */
    val accent: String = "neutral",
    val description: String = "",
    /** Relative path -> initial content. Only written when the file does not already exist. */
    val seed: Map<String, String> = emptyMap(),
    val tasks: List<TemplateTask> = emptyList(),
    /** What the host should check/install on first entry; null = nothing to prepare. */
    val runtime: RuntimeSpec? = null,
)

data class TemplateTask(val id: String, val title: String, val command: String)

/**
 * A toolchain the host owns. The plugin says what to check; it never runs the check itself —
 * plugin scripts have no process access, and installation is a host decision.
 */
data class RuntimeSpec(
    val id: String,
    val version: String = "",
    val check: String = "",
    /** Reserved for a download-based install; A1 ships the runtime inside the rootfs. */
    val install: String? = null,
)

sealed interface ManifestResult {
    data class Accepted(val manifest: PluginManifest) : ManifestResult
    data class Rejected(val reason: String) : ManifestResult
}

/**
 * Reads `plugin.json`.
 *
 * The only version question asked is "will this host understand it": a manifest declaring an API
 * newer than the host is refused by name, because loading it halfway is how a plugin half-worked
 * and nobody could tell which half.
 */
object Manifests {

    const val HOST_API = 1

    fun parse(json: String, hostApi: Int = HOST_API): ManifestResult {
        val root = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull()
            ?: return ManifestResult.Rejected("不是合法的 JSON 对象。")

        val id = root.str("id")
        if (id.isBlank()) return ManifestResult.Rejected("缺少 id。")
        val api = root.str("api").toIntOrNull() ?: 1
        if (api > hostApi) {
            return ManifestResult.Rejected("需要 API $api，当前宿主只到 $hostApi。")
        }

        val contributes = root["contributes"] as? JsonObject ?: JsonObject(emptyMap())
        val tabs = contributes.array("tabs").map { element ->
            val o = element as? JsonObject ?: JsonObject(emptyMap())
            TabContribution(o.str("id"), o.str("title"), o.str("match").ifBlank { null }, viewOf(o["view"] as? JsonObject))
        }
        val panels = contributes.array("panels").map { element ->
            val o = element as? JsonObject ?: JsonObject(emptyMap())
            PanelContribution(o.str("id"), o.str("title"), viewOf(o["view"] as? JsonObject))
        }
        val commands = contributes.array("commands").map { element ->
            val o = element as? JsonObject ?: JsonObject(emptyMap())
            CommandContribution(o.str("id"), o.str("title"), o.str("run").ifBlank { null })
        }
        val keybindings = contributes.array("keybindings").mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val command = o.str("command")
            val key = o.str("key")
            if (command.isBlank() || key.isBlank()) null else Keybinding(command, key)
        }
        val languages = contributes.array("languages").mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val extensions = (o["extensions"] as? JsonArray).orEmpty()
                .mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
            val lsp = o["lsp"] as? JsonObject
            if (extensions.isEmpty()) null
            else LanguageContribution(
                extensions,
                lsp?.let { LspServer(it.str("command"), it.array("args").mapNotNull { a -> a.jsonPrimitive.contentOrNull }) },
                o.str("highlight").ifBlank { null },
            )
        }
        val templates = contributes.array("templates").mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val id = o.str("id").trim()
            if (id.isBlank()) return@mapNotNull null
            val seed = (o["seed"] as? JsonObject).orEmpty().mapNotNull { (path, value) ->
                val text = runCatching { value.jsonPrimitive.contentOrNull }.getOrNull() ?: return@mapNotNull null
                path to text
            }.toMap()
            val tasks = o.array("tasks").mapNotNull { row ->
                val t = row as? JsonObject ?: return@mapNotNull null
                val taskId = t.str("id").ifBlank { t.str("title") }
                val command = t.str("command")
                if (taskId.isBlank() || command.isBlank()) null
                else TemplateTask(taskId, t.str("title").ifBlank { taskId }, command)
            }
            val runtime = (o["runtime"] as? JsonObject)?.let { r ->
                val runtimeId = r.str("id")
                if (runtimeId.isBlank()) null
                else RuntimeSpec(
                    id = runtimeId,
                    version = r.str("version"),
                    check = r.str("check"),
                    install = r.str("install").ifBlank { null },
                )
            }
            ProjectTemplateContribution(
                id = id,
                title = o.str("title").ifBlank { id },
                badge = o.str("badge"),
                accent = o.str("accent").ifBlank { "neutral" },
                description = o.str("description"),
                seed = seed,
                tasks = tasks,
                runtime = runtime,
            )
        }

        return ManifestResult.Accepted(
            PluginManifest(
                id = id,
                version = root.str("version"),
                api = api,
                permissions = root.array("permissions").mapNotNull { it.jsonPrimitive.contentOrNull }.toSet(),
                contributes = Contributions(tabs, panels, commands, keybindings, languages, templates),
                description = root.str("description").trim(),
                appliesTo = root.array("appliesTo")
                    .mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
                    .toSet(),
            ),
        )
    }

    private fun viewOf(o: JsonObject?): ViewSpec {
        val source = o?.str("source")?.ifBlank { null }
        return when (val type = o?.str("type")) {
            "text" -> ViewSpec.Text(source)
            "markdown" -> ViewSpec.Markdown(source)
            "web" -> ViewSpec.Web(o?.str("url")?.ifBlank { null })
            "image" -> ViewSpec.Image
            "table" -> ViewSpec.Table(source)
            "tree" -> ViewSpec.Tree(source)
            "form" -> ViewSpec.Form(source)
            "script" -> ViewSpec.Script(o?.str("entry").orEmpty())
            else -> ViewSpec.Unknown(type.orEmpty())
        }
    }

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull.orEmpty() }.getOrDefault("")

    private fun JsonObject.array(key: String): List<kotlinx.serialization.json.JsonElement> =
        (this[key] as? JsonArray).orEmpty()
}