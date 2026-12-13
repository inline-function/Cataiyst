package com.cataiyst.web

/**
 * The working set outlives a refresh, as Android's `OpenTabsSession` outlives the screen.
 *
 * Only paths are stored, never text: the file on disk may have changed while nobody was
 * looking, and resurrecting stale text would silently win over whoever wrote it. A tab whose
 * file disappeared is skipped on restore rather than re-created.
 */
internal expect object TabsStorage {
    /** The active path on the first line, then the rest, newline separated. */
    fun load(): SavedTabs?
    fun save(paths: List<String>, active: String)
}

internal data class SavedTabs(val paths: List<String>, val active: String)
