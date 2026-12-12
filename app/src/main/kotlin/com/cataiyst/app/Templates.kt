package com.cataiyst.app

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.plugin.BuiltIns
import com.cataiyst.plugin.PluginManifest
import com.cataiyst.plugin.ProjectTemplateContribution
import com.cataiyst.plugin.TemplateTask
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The tasks file is a project file, not app state: edit it with the editor like any other. */
internal const val TASKS_PATH = ".cataiyst/tasks.json"

/** Mirrors the template into the project so an outside tool can tell what it is looking at. */
internal const val TEMPLATE_MARKER_PATH = ".cataiyst/project.json"

/**
 * The templates the create dialog can offer: the host's blank template first, then whatever the
 * installed plugins declare. Template contributions are read from every plugin regardless of
 * `appliesTo` — the chooser has to show "Python" before a Python project exists.
 */
internal object Templates {

    fun all(context: Context): List<ProjectTemplateContribution> {
        val loaded = PluginHost.get(context)
        val seen = LinkedHashSet<String>()
        val merged = ArrayList<ProjectTemplateContribution>()
        (BuiltIns.templates() + loaded.templates).forEach { template ->
            if (seen.add(template.id)) merged += template
        }
        return merged
    }

    fun find(context: Context, id: String): ProjectTemplateContribution? =
        all(context).firstOrNull { it.id == id }

    /**
     * Writes the template's starting files. Existing files always win: importing a folder that
     * already has `main.py` must not replace it with a starter.
     */
    fun apply(directory: File, template: ProjectTemplateContribution, projectName: String) {
        directory.mkdirs()
        template.seed.forEach { (path, content) ->
            val target = safeChild(directory, path) ?: return@forEach
            if (target.exists()) return@forEach
            target.parentFile?.mkdirs()
            runCatching { target.writeText(content) }
        }
        if (template.tasks.isNotEmpty()) {
            val tasks = safeChild(directory, TASKS_PATH) ?: return
            if (!tasks.exists()) {
                tasks.parentFile?.mkdirs()
                runCatching { tasks.writeText(tasksJson(template.tasks)) }
            }
        }
        val marker = safeChild(directory, TEMPLATE_MARKER_PATH) ?: return
        marker.parentFile?.mkdirs()
        runCatching {
            marker.writeText(
                JsonObject(
                    linkedMapOf(
                        "template" to JsonPrimitive(template.id),
                        "name" to JsonPrimitive(projectName),
                    ),
                ).toString(),
            )
        }
    }

    /** Reads the project's task list back; a malformed file yields no tasks instead of crashing. */
    fun tasks(directory: File): List<TemplateTask> = runCatching {
        val file = File(directory, TASKS_PATH)
        if (!file.isFile) return emptyList()
        val root = Json.parseToJsonElement(file.readText()).jsonObject
        (root["tasks"] as? JsonArray).orEmpty().mapNotNull { row ->
            val o = row as? JsonObject ?: return@mapNotNull null
            val id = o["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val title = o["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val command = o["command"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (id.isBlank() || command.isBlank()) null
            else TemplateTask(id, title.ifBlank { id }, command)
        }
    }.getOrDefault(emptyList())

    fun hasTasks(directory: File): Boolean = tasks(directory).isNotEmpty()

    private fun tasksJson(tasks: List<TemplateTask>): String = JsonObject(
        mapOf(
            "tasks" to JsonArray(
                tasks.map { task ->
                    JsonObject(
                        linkedMapOf(
                            "id" to JsonPrimitive(task.id),
                            "title" to JsonPrimitive(task.title),
                            "command" to JsonPrimitive(task.command),
                        ),
                    )
                },
            ),
        ),
    ).toString()

    /** A relative path inside the project, or null when it would escape it. */
    private fun safeChild(root: File, path: String): File? {
        val cleaned = path.trim().replace('\\', '/').removePrefix("/")
        if (cleaned.isEmpty() || cleaned.split('/').any { it == ".." }) return null
        return File(root, cleaned)
    }
}

/** The colour a template names by role; every hex still lives in [Visuals]. */
@Composable
internal fun templateAccent(accent: String): Color = when (accent.lowercase()) {
    "green" -> diffAddedColor()
    "blue" -> pluginStateColor(true)
    "violet" -> MaterialTheme.colorScheme.tertiary
    "rose" -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Small coloured label after a project name, e.g. `Python 项目`. */
@Composable
internal fun TemplateBadge(text: String, accent: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    val color = templateAccent(accent)
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Collects template metadata for the home list without re-reading plugins per card. */
internal fun manifestsOf(context: Context): Map<String, PluginManifest> =
    PluginHost.get(context).manifests
