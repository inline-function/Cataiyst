package com.cataiyst.app

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

internal data class SavedTab(val kind: String, val target: String, val label: String)

internal data class RestoredSession(
    val tabs: List<SavedTab>,
    val active: String?,
    val carets: Map<String, Int>,
)

/**
 * The working set, on disk: which files were open, which one was in front, and where the caret sat
 * in each.
 *
 * Per project, because "the tabs I had" is a fact about a project and not about the app. Only
 * paths and offsets are stored — never text — so a stale session cannot resurrect an edit that the
 * workspace does not have; a file that no longer exists is simply skipped on the way back in.
 */
internal class OpenTabsSession(
    private val prefs: SharedPreferences,
    private val projectId: String,
) {

    private val key = "session:$projectId"

    fun save(tabs: List<SavedTab>, active: String?, carets: Map<String, Int>) {
        val root = JSONObject()
        root.put(
            "tabs",
            JSONArray().apply {
                tabs.forEach { tab ->
                    put(JSONObject().put("kind", tab.kind).put("target", tab.target).put("label", tab.label))
                }
            },
        )
        root.put("active", active ?: JSONObject.NULL)
        root.put("carets", JSONObject().apply { carets.forEach { (path, offset) -> put(path, offset) } })
        prefs.edit().putString(key, root.toString()).apply()
    }

    fun restore(): RestoredSession? {
        val raw = prefs.getString(key, null) ?: return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (root.isNull("tabs")) return null

        val tabs = runCatching {
            val array = root.optJSONArray("tabs") ?: JSONArray()
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                val kind = o.optString("kind")
                val target = o.optString("target")
                if (kind.isBlank() || target.isBlank()) null
                else SavedTab(kind, target, o.optString("label"))
            }
        }.getOrDefault(emptyList())

        val active = if (root.isNull("active")) null else root.optString("active").takeIf { it.isNotBlank() }

        val carets = runCatching {
            val o = root.optJSONObject("carets") ?: JSONObject()
            o.keys().asSequence().associateWith { path -> o.optInt(path, 0) }
        }.getOrDefault(emptyMap())

        return RestoredSession(tabs, active, carets)
    }
}