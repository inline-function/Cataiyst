package com.cataiyst.plugin

/** A page in the right-hand panel (phone) or the dock (desktop), named by contribution. */
data class PanelEntry(val id: String, val title: String, val view: ViewSpec)

class PanelRegistry(initial: List<PanelEntry> = emptyList()) {

    private val entries = LinkedHashMap<String, PanelEntry>()

    init {
        initial.forEach { register(it) }
    }

    fun register(entry: PanelEntry): Boolean {
        if (entry.id.isBlank() || entries.containsKey(entry.id)) return false
        entries[entry.id] = entry
        return true
    }

    fun unregister(id: String): PanelEntry? = entries.remove(id)

    fun byId(id: String): PanelEntry? = entries[id]

    fun all(): List<PanelEntry> = entries.values.toList()
}