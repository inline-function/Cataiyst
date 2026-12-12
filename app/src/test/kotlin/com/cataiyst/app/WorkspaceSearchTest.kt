package com.cataiyst.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceSearchTest {

    private val files = listOf(
        "src/Game.kt" to "class TetrisGame\nfun rotate() {}\n",
        "README.md" to "# Tetris\nrotate and drop\n",
        "src/util.kt" to "fun helper() = Unit\n",
    )

    @Test
    fun matchesAreCaseInsensitiveAndCarryLineNumbers() {
        val hits = WorkspaceSearch.find(files, "tetris")
        assertEquals(
            listOf("src/Game.kt:1: class TetrisGame", "README.md:1: # Tetris"),
            hits.map { it.render() },
        )
    }

    @Test
    fun globLimitsTheSearch() {
        val hits = WorkspaceSearch.find(files, "tetris", glob = "*.md")
        assertEquals(listOf("README.md:1: # Tetris"), hits.map { it.render() })
    }

    @Test
    fun theHitCapIsEnforced() {
        val crowded = listOf("big.txt" to (1..100).joinToString("\n") { "hit $it" })
        assertEquals(3, WorkspaceSearch.find(crowded, "hit", maxHits = 3).size)
    }

    @Test
    fun anInvalidPatternFindsNothingInsteadOfThrowing() {
        val hits = WorkspaceSearch.find(files, "([")
        assertTrue(hits.isEmpty())
    }

    @Test
    fun contextLinesSurroundTheHit() {
        val files = listOf("a.txt" to (1..5).joinToString("\n") { "l$it" })
        val hit = WorkspaceSearch.find(files, "l3", context = 1).single()
        assertEquals(
            "a.txt:3: l3\na.txt:2-: l2\na.txt:4-: l4",
            hit.render(),
        )
    }

    @Test
    fun renderSaysWhenNothingMatched() {
        assertEquals("没有匹配「zzz」。", WorkspaceSearch.render(emptyList(), "zzz"))
    }

    @Test
    fun renderWarnsWhenTheCapWasHit() {
        val files = listOf("a.txt" to (1..50).joinToString("\n") { "hit $it" })
        val hits = WorkspaceSearch.find(files, "hit", maxHits = 5)
        val text = WorkspaceSearch.render(hits, "hit", maxHits = 5)
        assertTrue(text.contains("已到 5 条上限"))
        assertEquals(5, text.lines().count { it.startsWith("a.txt:") })
    }

    @Test
    fun aPathPrefixNarrowsTheSearch() {
        val hits = WorkspaceSearch.find(files, "tetris", prefix = "src")
        assertEquals(listOf("src/Game.kt:1: class TetrisGame"), hits.map { it.render() })
    }
}
