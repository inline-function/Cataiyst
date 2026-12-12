package com.cataiyst.editor.search

import com.cataiyst.editor.model.DocumentRange
import kotlin.test.Test
import kotlin.test.assertEquals

class FindMatchesTest {

    private fun ranges(text: String, query: String, caseSensitive: Boolean = false, regex: Boolean = false) =
        FindMatches.of(text, FindQuery(query, caseSensitive, regex))

    @Test
    fun literalHitsAreFoundInOrderAndDoNotOverlap() {
        assertEquals(
            listOf(DocumentRange(0, 3), DocumentRange(8, 11)),
            ranges("abc xyz abc", "abc"),
        )
    }

    @Test
    fun caseIsIgnoredByDefaultAndHonouredOnRequest() {
        assertEquals(2, ranges("Abc abc", "abc").size)
        assertEquals(1, ranges("Abc abc", "abc", caseSensitive = true).size)
    }

    @Test
    fun anEmptyQueryFindsNothing() {
        assertEquals(emptyList(), ranges("anything", ""))
    }

    @Test
    fun regexModeMatchesAndAnIncompletePatternIsJustEmpty() {
        assertEquals(listOf(DocumentRange(0, 6)), ranges("foo123", """foo\d+""", regex = true))
        assertEquals(emptyList<DocumentRange>(), ranges("foo", "[", regex = true))
    }

    @Test
    fun overlappingOccurrencesAreNotDoubleCounted() {
        assertEquals(listOf(DocumentRange(0, 3)), ranges("aaaa", "aaa"))
    }
}