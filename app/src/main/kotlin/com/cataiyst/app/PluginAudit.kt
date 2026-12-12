package com.cataiyst.app

import android.content.Context
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Plugin facts that belong to the app rather than to one project.
 *
 * Written to `audit/plugins.jsonl`: installing a plugin changes what every project can do, and a
 * permission grant that exists only as a settings row is a fact nobody can audit later.
 */
object PluginAudit {

    fun installed(context: Context, id: String, version: String, permissions: Set<String>) =
        record(
            context,
            "plugin.installed",
            buildJsonObject {
                put("id", id)
                put("version", version)
                put("permissions", JsonArray(permissions.map(::JsonPrimitive)))
            },
        )

    fun uninstalled(context: Context, id: String) =
        record(context, "plugin.uninstalled", buildJsonObject { put("id", id) })

    fun enabled(context: Context, id: String, enabled: Boolean) =
        record(
            context,
            if (enabled) "plugin.enabled" else "plugin.disabled",
            buildJsonObject { put("id", id) },
        )

    fun rejected(context: Context, reason: String) =
        record(context, "plugin.rejected", buildJsonObject { put("reason", reason) })

    fun reloaded(context: Context, tabs: Int, panels: Int) = record(
        context,
        "plugin.reloaded",
        buildJsonObject {
            put("tabs", tabs)
            put("panels", panels)
        },
    )

    private fun record(context: Context, type: String, fields: JsonObject) {
        runCatching {
            val dir = File(context.filesDir, "audit").also(File::mkdirs)
            val row = JsonObject(
                linkedMapOf(
                    "type" to JsonPrimitive(type),
                    "actor" to JsonPrimitive("user"),
                    "at" to JsonPrimitive(System.currentTimeMillis()),
                    "fields" to fields,
                ),
            )
            File(dir, "plugins.jsonl").appendText(Json.encodeToString(JsonObject.serializer(), row) + "\n")
        }
    }
}
