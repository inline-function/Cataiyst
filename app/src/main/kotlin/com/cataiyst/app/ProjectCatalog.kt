package com.cataiyst.app

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A project is a directory plus the name the list shows. There is no task graph and no event log:
 * the IDE works on files, and everything a card reports comes from the filesystem.
 */
data class ProjectProfile(
    val id: String,
    val name: String,
    /** Which template the project was created from; `blank` for everything that predates templates. */
    val template: String = "blank",
    /**
     * When this project was last opened, as seen by the home list. It is a UI fact rather
     * than a fact about the work — opening a page is not something that happened to the
     * files — so it lives here and the list overwrites it in memory as soon as you tap
     * through.
     */
    val lastOpenedAt: Long,
)

object ProjectCatalog {

    /**
     * Nothing ships with the build: a fresh install opens to an empty list, and every project on
     * the screen is one the reader made. The fixtures this file used to carry made the home page
     * look populated on first launch, which is a prop — a person's first sight of their own
     * machine should not be files they never wrote.
     */
    private val fixtures = emptyList<ProjectProfile>()

    val all: List<ProjectProfile> = fixtures

    /** The files the fixtures' workspaces start with; see [Workspace.seedIfEmpty]. */
    val demoTree: Map<String, String> = emptyMap()


    /**
     * What 创建工作区 produces: a directory with no history. The id is the name, so the directory
     * under the workspace root is the thing a person typed rather than a token only this app can
     * read back.
     */
    fun fresh(name: String, taken: Set<String>, template: String = "blank"): ProjectProfile {
        val base = name.trim().replace('/', '-').replace('\\', '-').removePrefix(".").ifBlank { "工作区" }
        var id = base
        var index = 2
        while (id in taken) id = "$base ${index++}"
        return created(id, base, template)
    }

    internal fun created(
        id: String,
        name: String,
        template: String = "blank",
    ): ProjectProfile = ProjectProfile(
        id = id,
        name = name,
        template = template,
        lastOpenedAt = System.currentTimeMillis(),
    )
}

/**
 * Which projects a person created, as opposed to the three this build ships with.
 *
 * It has to be on disk: a session is built for every entry at startup, so a created project that
 * is written down nowhere vanishes at the next launch and leaves its workspace directory sitting
 * there with nothing naming it. Only id and name go in — the filesystem is the rest of the project,
 * and a second copy of it here would be a second truth.
 */
class ProjectRegistry(private val file: File) {

    fun read(): List<ProjectProfile> = runCatching {
        Json.parseToJsonElement(file.readText()).jsonArray.mapNotNull { row ->
            val fields = row as? JsonObject ?: return@mapNotNull null
            val id = fields["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = fields["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val template = fields["template"]?.jsonPrimitive?.contentOrNull ?: "blank"
            ProjectCatalog.created(id, name, template)
        }
    }.getOrDefault(emptyList())

    fun add(profile: ProjectProfile) = write(read().filterNot { it.id == profile.id } + profile)

    /** 删除: only ever called for created projects — a fixture is hidden by [rememberRemoved] instead. */
    fun remove(id: String) = write(read().filterNot { it.id == id })

    private fun write(profiles: List<ProjectProfile>) {
        val rows = JsonArray(
            profiles.map {
                JsonObject(
                    linkedMapOf(
                        "id" to JsonPrimitive(it.id),
                        "name" to JsonPrimitive(it.name),
                        "template" to JsonPrimitive(it.template),
                    ),
                )
            },
        )
        runCatching {
            file.parentFile?.mkdirs()
            // Truncate-then-write loses every created project if the process dies mid-write.
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(rows.toString())
            if (!temp.renameTo(file)) {
                file.delete()
                if (!temp.renameTo(file)) temp.delete()
            }
        }
    }
}
