package com.cataiyst.app

import com.cataiyst.plugin.BuiltIns
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The controller is the one object both a tap and an HTTP request write, so its invariants are
 * worth pinning down without a screen: a tab opens once, closing the active one falls back to the
 * last tab, and a drawer opening closes the others.
 */
class ShellControllerTest {

    @Test
    fun openingTheSameFileTwiceKeepsOneTabAndActivatesIt() {
        val shell = ShellController()
        shell.openTab(BuiltIns.EDITOR, "a.kt", "a.kt")
        shell.openTab(BuiltIns.EDITOR, "b.kt", "b.kt")
        shell.openTab(BuiltIns.EDITOR, "a.kt", "a.kt")

        val state = shell.state.value
        assertEquals(listOf("a.kt", "b.kt"), state.tabs.map { it.target })
        assertEquals("a.kt", state.active?.target)
    }

    @Test
    fun aLoneFileShowsOnlyItsName() {
        val shell = ShellController()
        shell.openTab(BuiltIns.EDITOR, "a/b.txt", "a/b.txt")

        assertEquals("b.txt", shell.state.value.tabs.single().label)
    }

    @Test
    fun duplicateFileNamesGainTheirParentsAndLoseThemWhenAloneAgain() {
        val shell = ShellController()
        shell.openTab(BuiltIns.EDITOR, "a/b.txt", "a/b.txt")
        shell.openTab(BuiltIns.EDITOR, "c/b.txt", "c/b.txt")

        assertEquals(
            listOf("a/b.txt", "c/b.txt"),
            shell.state.value.tabs.map { it.label },
        )

        shell.closeTab(BuiltIns.EDITOR, "c/b.txt")
        assertEquals("b.txt", shell.state.value.tabs.single().label)
    }

    @Test
    fun rootFileAndNestedFileWithTheSameNameStayDistinguishable() {
        val shell = ShellController()
        shell.openTab(BuiltIns.EDITOR, "b.txt", "b.txt")
        shell.openTab(BuiltIns.EDITOR, "a/b.txt", "a/b.txt")

        assertEquals(listOf("b.txt", "a/b.txt"), shell.state.value.tabs.map { it.label })
    }

    @Test
    fun closingTheActiveTabFallsBackToTheLastRemaining() {
        val shell = ShellController()
        shell.openTab(BuiltIns.EDITOR, "a.kt", "a.kt")
        shell.openTab(BuiltIns.EDITOR, "b.kt", "b.kt")
        shell.closeTab(BuiltIns.EDITOR, "b.kt")

        val state = shell.state.value
        assertEquals(listOf("a.kt"), state.tabs.map { it.target })
        assertEquals("a.kt", state.active?.target)
    }

    @Test
    fun closingTheLastTabClearsTheActiveOne() {
        val shell = ShellController()
        shell.openTab(BuiltIns.EDITOR, "a.kt", "a.kt")
        shell.closeTab(BuiltIns.EDITOR, "a.kt")

        val state = shell.state.value
        assertTrue(state.tabs.isEmpty())
        assertNull(state.active)
    }

    @Test
    fun openingADrawerClosesTheOthers() {
        val shell = ShellController()
        shell.setFiles(true)
        assertTrue(shell.state.value.filesOpen)

        shell.showPanel(BuiltIns.OUTPUT)
        val state = shell.state.value
        assertTrue(state.panelOpen)
        assertTrue(!state.filesOpen)
    }

    @Test
    fun theSearchVerbIsTheFilesDrawerNow() {
        val shell = ShellController()
        shell.setSearch(true)

        val state = shell.state.value
        assertTrue(state.filesOpen)
        assertTrue(!state.panelOpen)

        shell.setSearch(false)
        assertTrue(!shell.state.value.filesOpen)
    }

    @Test
    fun movingATabClampsAtTheEdges() {
        val shell = ShellController()
        shell.openTab(BuiltIns.EDITOR, "a.kt", "a.kt")
        shell.openTab(BuiltIns.EDITOR, "b.kt", "b.kt")

        shell.moveTab(0, -1)
        assertEquals(listOf("a.kt", "b.kt"), shell.state.value.tabs.map { it.target })

        shell.moveTab(0, 1)
        assertEquals(listOf("b.kt", "a.kt"), shell.state.value.tabs.map { it.target })
    }

    @Test
    fun aRemoteOriginSurvivesTheActionAndClearsOnDemand() {
        val shell = ShellController()
        shell.openTab(BuiltIns.EDITOR, "a.kt", "a.kt", RemoteOrigin("desktop", "a.kt"))

        assertEquals("desktop", shell.state.value.origin?.client)
        shell.clearOrigin()
        assertNull(shell.state.value.origin)
    }
}
