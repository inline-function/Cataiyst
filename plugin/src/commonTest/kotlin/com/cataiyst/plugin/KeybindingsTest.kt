package com.cataiyst.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeybindingsTest {

    @Test
    fun `modifiers and key are parsed in any order`() {
        assertEquals(KeyChord("p", ctrl = true, shift = true), Keybindings.parse("Ctrl+Shift+P"))
        assertEquals(KeyChord("p", ctrl = true, shift = false), Keybindings.parse("control + p"))
        assertEquals(KeyChord(".", ctrl = true, shift = true), Keybindings.parse("shift+ctrl+."))
        assertEquals(KeyChord("escape", ctrl = false, shift = false), Keybindings.parse("Escape"))
    }

    @Test
    fun `unknown or bare single-key chords are refused`() {
        assertEquals(KeyChord("p", ctrl = false, shift = false, alt = true), Keybindings.parse("alt+p"))
        assertEquals(KeyChord("p", ctrl = false, shift = false, meta = true), Keybindings.parse("meta+p"))
        assertNull(Keybindings.parse("p"))
        assertNull(Keybindings.parse("f5"))
        assertNull(Keybindings.parse(""))
    }

    @Test
    fun `only manifests with ui commands contribute bindings`() {
        val allowed = manifest("a", Permissions.UI_COMMANDS, listOf(Keybinding("format", "ctrl+shift+l")))
        val denied = manifest("b", "", listOf(Keybinding("format", "ctrl+shift+k")))
        val bindings = Keybindings.of(listOf(allowed, denied))
        assertEquals(listOf(PluginKeybinding("a/format", KeyChord("l", true, true))), bindings)
    }

    @Test
    fun `the first binding for a chord wins`() {
        val bindings = listOf(
            PluginKeybinding("a/one", KeyChord("p", true, true)),
            PluginKeybinding("b/two", KeyChord("p", true, true)),
        )
        assertEquals(mapOf("ctrl+shift+p" to "a/one"), Keybindings.resolver(bindings))
    }

    @Test
    fun `built-in chords are reported as conflicts`() {
        val bindings = listOf(PluginKeybinding("a/find", KeyChord("f", true, false)))
        assertEquals(listOf("a/find"), Keybindings.conflicts(bindings, setOf("ctrl+f")))
        assertTrue(Keybindings.conflicts(bindings, emptySet()).isEmpty())
    }

    private fun manifest(id: String, permission: String?, bindings: List<Keybinding>) = PluginManifest(
        id = id,
        version = "1",
        api = Manifests.HOST_API,
        permissions = setOfNotNull(permission),
        contributes = Contributions(keybindings = bindings),
    )
}