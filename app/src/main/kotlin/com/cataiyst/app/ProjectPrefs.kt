package com.cataiyst.app

import android.content.SharedPreferences

/** The list's own preferences: which fixtures were deleted, and when each project was opened. */
internal const val LIST_PREFS = "project-list"
internal const val OPENED_PREFIX = "opened:"
private const val REMOVED_KEY = "removed"

/**
 * Fixtures are written into code, so deleting one cannot remove the project itself; remembering
 * the id is what keeps it out of the list until the user asks for it back.
 */
internal fun SharedPreferences.removedProjects(): Set<String> =
    getStringSet(REMOVED_KEY, emptySet())?.toSet() ?: emptySet()

internal fun SharedPreferences.rememberRemoved(id: String) {
    edit().putStringSet(REMOVED_KEY, removedProjects() + id).apply()
}
