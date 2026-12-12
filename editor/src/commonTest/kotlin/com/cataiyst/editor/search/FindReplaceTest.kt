package com.cataiyst.editor.search

import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.state.EditorController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FindReplaceTest {

    @Test
    fun `literal replacement ignores case by default`() {
        val controller = EditorController("alpha beta alpha\ngamma alpha")
        val count = FindReplace.replaceAll(controller, FindQuery("alpha"), "ALPHA")
        assertEquals(3, count)
        assertEquals("ALPHA beta ALPHA\ngamma ALPHA", controller.document.text())
    }

    @Test
    fun `case sensitive replacement leaves the other case alone`() {
        val controller = EditorController("Alpha alpha ALPHA")
        assertEquals(1, FindReplace.replaceAll(controller, FindQuery("alpha", caseSensitive = true), "X"))
        assertEquals("Alpha X ALPHA", controller.document.text())
    }

    @Test
    fun `regex replacement uses the match list and literal replacement`() {
        val controller = EditorController("a1 b2 c3")
        val count = FindReplace.replaceAll(
            controller,
            FindQuery("[a-z]\\d", regex = true),
            "\$1",
        )
        assertEquals(3, count)
        // The replacement is inserted as typed, not expanded as a group reference.
        assertEquals("\$1 \$1 \$1", controller.document.text())
    }

    @Test
    fun `zero length regex hits are not replacements`() {
        val controller = EditorController("abc")
        val query = FindQuery("x*", regex = true)
        assertTrue(FindMatches.of("abc", query).isEmpty())
        assertEquals(0, FindReplace.replaceAll(controller, query, "-"))
        assertEquals("abc", controller.document.text())
    }

    @Test
    fun `replace all is one undo entry`() {
        val controller = EditorController("a a a")
        FindReplace.replaceAll(controller, FindQuery("a"), "bb")
        assertEquals("bb bb bb", controller.document.text())
        assertTrue(controller.undo())
        assertEquals("a a a", controller.document.text())
        assertFalse(controller.canUndo)
    }

    @Test
    fun `replace one edits its own range and can be undone`() {
        val controller = EditorController("alpha beta")
        assertTrue(FindReplace.replaceOne(controller, DocumentRange(0, 5), "ALPHA"))
        assertEquals("ALPHA beta", controller.document.text())
        assertEquals(5, controller.caret)
        assertTrue(controller.undo())
        assertEquals("alpha beta", controller.document.text())
    }

    @Test
    fun `chinese text is replaced without touching neighbouring characters`() {
        val controller = EditorController("把 α 换成 β，再把 α 换回来")
        assertEquals(2, FindReplace.replaceAll(controller, FindQuery("α"), "β"))
        assertEquals("把 β 换成 β，再把 β 换回来", controller.document.text())
    }

    @Test
    fun `applyTo returns null when the query does not hit`() {
        assertNull(FindReplace.applyTo("abc", FindQuery("z"), "-"))
        assertNull(FindReplace.applyTo("abc", FindQuery(""), "-"))
    }
}