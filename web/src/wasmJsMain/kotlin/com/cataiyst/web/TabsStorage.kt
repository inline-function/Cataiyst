package com.cataiyst.web

/**
 * The working set outlives a refresh, as Android's `OpenTabsSession` outlives the screen.
 *
 * Only paths are stored, never text: the file on disk may have changed while nobody was
 * looking, and resurrecting stale text would silently win over whoever wrote it. A tab whose
 * file disappeared is skipped on restore rather than re-created.
 */
internal actual object TabsStorage {
    actual fun load(): SavedTabs? {
        val raw = storageGet(KEY)?.toString() ?: return null
        val lines = raw.split('\n')
        if (lines.isEmpty()) return null
        val active = lines.first()
        val paths = lines.drop(1).filter { it.isNotEmpty() }
        return SavedTabs(paths, active)
    }

    actual fun save(paths: List<String>, active: String) {
        storageSet(KEY, (listOf(active) + paths).joinToString("\n"))
    }

    private const val KEY = "cataiyst.openTabs.v1"
}

/** `js(code)` must be a single top-level expression on Kotlin/Wasm, so the object delegates
 *  its storage calls out to these and unwraps the JsAny itself. */
private fun storageGet(key: String): JsAny? = js("localStorage.getItem(key)")

private fun storageSet(key: String, value: String): Unit = js("localStorage.setItem(key, value)")
