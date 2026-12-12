package com.cataiyst.app

import com.cataiyst.plugin.Keybindings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutsTest {

    @Test
    fun theDefaultSetContainsTheIdeaStyleChordsEditorUses() {
        val byId = ShortcutRegistry.bindings.associateBy { it.id }
        assertEquals("ctrl+s", byId.getValue("save").chord.id)
        assertEquals("ctrl+w", byId.getValue("closeTab").chord.id)
        assertEquals("alt+up", byId.getValue("moveLineUp").chord.id)
        assertEquals("ctrl+shift+t", byId.getValue("reopenTab").chord.id)
    }

    @Test
    fun chordsAcceptAltAndMetaAsWellAsTheOlderModifiers() {
        assertEquals("alt+up", Keybindings.parse("Alt+Up")?.id)
        assertEquals("meta+shift+p", Keybindings.parse("Meta+Shift+P")?.id)
        assertEquals("ctrl+alt+l", Keybindings.parse("Ctrl+Alt+L")?.id)
    }

    @Test
    fun malformedChordsAreRefusedInsteadOfLosingAModifier() {
        assertNull(Keybindings.parse("hyper+s"))
        assertNull(Keybindings.parse("ctrl+notakey"))
    }

    @Test
    fun aShortcutCanBeLookedUpByItsCanonicalChord() {
        val save = ShortcutRegistry.bindings.first { it.id == "save" }
        assertNotNull(ShortcutRegistry.byChord(save.chord))
        assertEquals("save", ShortcutRegistry.byChord(save.chord)?.payload)
    }
}
