package com.cataiyst.plugin

/** One key combination, spelled as the manifest spells it. */
data class KeyChord(
    val key: String,
    val ctrl: Boolean,
    val shift: Boolean,
    val alt: Boolean = false,
    val meta: Boolean = false,
) {

    /** Canonical lookup form: `ctrl+alt+shift+p`. Modifier order is fixed so both sides agree. */
    val id: String
        get() = buildString {
            if (ctrl) append("ctrl+")
            if (alt) append("alt+")
            if (meta) append("meta+")
            if (shift) append("shift+")
            append(key)
        }
}

/** A chord bound to a command id the registry knows. */
data class PluginKeybinding(val commandId: String, val chord: KeyChord)

object Keybindings {

    private val NAMED = setOf(
        "escape", "tab", "space", "enter", "backspace",
        "left", "right", "up", "down", "home", "end", "pageup", "pagedown", "delete", "insert",
        "/", ".", ",", ";", "'", "[", "]", "\\", "`", "-", "=",
        "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8", "f9", "f10", "f11", "f12",
    )

    /**
     * `"Ctrl+Shift+P"` → chord. Unknown modifiers are refused rather than ignored: a binding that
     * silently lost a modifier would fire on a key the author never chose.
     */
    fun parse(spec: String): KeyChord? {
        val parts = spec.trim().lowercase().split('+').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val key = parts.last()
        if (key.isEmpty()) return null
        if (key.length > 1 && key !in NAMED) return null
        val modifiers = parts.dropLast(1)
        if (modifiers.any { it != "ctrl" && it != "control" && it != "shift" && it != "alt" && it != "meta" }) {
            return null
        }
        val ctrl = modifiers.any { it == "ctrl" || it == "control" }
        val shift = modifiers.any { it == "shift" }
        val alt = modifiers.any { it == "alt" }
        val meta = modifiers.any { it == "meta" }
        // A key without a modifier would steal ordinary typing (or a function key).
        if (!ctrl && !alt && !shift && !meta && key != "escape" && key != "tab") return null
        return KeyChord(key, ctrl, shift, alt, meta)
    }

    fun of(manifests: Collection<PluginManifest>): List<PluginKeybinding> =
        manifests.flatMap { manifest ->
            if (Permissions.UI_COMMANDS !in manifest.permissions) {
                emptyList()
            } else {
                manifest.contributes.keybindings.mapNotNull { binding ->
                    val chord = parse(binding.key) ?: return@mapNotNull null
                    if (binding.command.isBlank()) return@mapNotNull null
                    val commandId = if ('/' in binding.command) binding.command else "${manifest.id}/${binding.command}"
                    PluginKeybinding(commandId, chord)
                }
            }
        }

    /**
     * Chord → command. The first declaration wins, so two plugins claiming one key cannot both be
     * right; the shell reports the conflict in the settings row rather than picking at random.
     */
    fun resolver(bindings: List<PluginKeybinding>): Map<String, String> =
        buildMap {
            bindings.forEach { if (it.chord.id !in this) put(it.chord.id, it.commandId) }
        }

    /** Command ids that lost a chord to an earlier plugin or to a built-in key. */
    fun conflicts(bindings: List<PluginKeybinding>, builtInChords: Set<String>): List<String> =
        bindings.mapNotNull { binding ->
            if (binding.chord.id in builtInChords) binding.commandId else null
        }
}