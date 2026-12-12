package com.cataiyst.app.core
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GitStatusTest {

    @Test
    fun everyColumnPairIsRead() {
        val entries = GitStatus.parse(
            """
             M src/main.kt
            A  src/new.kt
             D src/gone.kt
            ?? notes.txt
            R  old/name.kt -> new/name.kt
            """.trimIndent(),
        )
        assertEquals(5, entries.size)
        assertEquals("M", entries[0].code)
        assertFalse(entries[0].staged)
        assertTrue(entries[0].modifiedInWorktree)
        assertEquals("A", entries[1].code)
        assertTrue(entries[1].staged)
        assertTrue(entries[3].untracked)
        assertEquals("new/name.kt", entries[4].path)
        assertEquals("old/name.kt", entries[4].originalPath)
    }

    @Test
    fun quotedPathsWithSpacesAndOctalBytesAreUnquoted() {
        val porcelain = "?? \"dir/a b.kt\"\n M \"caf\\303\\251.kt\"\n"
        val entries = GitStatus.parse(porcelain)
        assertEquals("dir/a b.kt", entries[0].path)
        assertEquals("café.kt", entries[1].path)
    }

    @Test
    fun blankAndShortLinesAreIgnored() {
        assertEquals(emptyList(), GitStatus.parse("\n\n"))
    }

    @Test
    fun stagedAndWorktreeChangesAreBothReportedForOnePath() {
        val entry = GitStatus.parse("MM file.kt").single()
        assertEquals("MM", entry.code)
        assertTrue(entry.staged)
        assertTrue(entry.modifiedInWorktree)
    }
}