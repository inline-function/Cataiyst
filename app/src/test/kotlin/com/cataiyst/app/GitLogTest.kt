package com.cataiyst.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitLogTest {

    private val line = { hash: String, author: String, whenText: String, subject: String ->
        listOf(hash, author, whenText, subject).joinToString("\u001f")
    }

    @Test
    fun `four fields become one commit`() {
        val commits = GitLog.parse(line("a1b2c3", "Ada", "2 hours ago", "add the gate"))
        assertEquals(1, commits.size)
        assertEquals(GitCommit("a1b2c3", "Ada", "2 hours ago", "add the gate"), commits.single())
    }

    @Test
    fun `commas in a subject are not separators`() {
        val commits = GitLog.parse(line("d4e5f6", "Bob", "1 day ago", "fix: a, b and c"))
        assertEquals("fix: a, b and c", commits.single().subject)
    }

    @Test
    fun `blank and malformed lines are dropped`() {
        val text = listOf(
            "",
            "not enough\u001ffields",
            line("aa", "A", "now", "ok"),
        ).joinToString("\n")
        assertEquals(listOf("ok"), GitLog.parse(text).map { it.subject })
    }

    @Test
    fun `the list is capped`() {
        val text = (1..40).joinToString("\n") { line("h$it", "A", "now", "s$it") }
        assertEquals(30, GitLog.parse(text).size)
        assertEquals(5, GitLog.parse(text, limit = 5).size)
    }

    @Test
    fun `carriage returns survive a windows one-shot`() {
        val commits = GitLog.parse(line("aa", "A", "now", "ok") + "\r")
        assertEquals("aa", commits.single().hash)
        assertTrue(commits.single().subject.endsWith("ok"))
    }
}