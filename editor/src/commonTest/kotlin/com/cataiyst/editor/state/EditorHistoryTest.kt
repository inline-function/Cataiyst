package com.cataiyst.editor.state

import com.cataiyst.editor.model.DocumentRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditorHistoryTest {

    private fun EditorHistory.type(text: String, at: Long, start: Int) {
        record(
            applied = DocumentRange(start, start + text.length),
            removed = DocumentRange(start, start),
            before = "",
            after = text,
            source = EditSource.User,
            atNanos = at,
        )
    }

    @Test
    fun snapshotAndRestoreKeepTheUndoStack() {
        val history = EditorHistory()
        history.type("ab", at = 0, start = 0)
        val restored = EditorHistory()
        restored.restore(history.snapshot())
        assertTrue(restored.canUndo)
        assertFalse(restored.canRedo)
        assertEquals("ab", restored.undo()?.after)
    }

    @Test
    fun restoreDoesNotBringBackRedo() {
        val history = EditorHistory()
        history.type("a", at = 0, start = 0)
        history.type("b", at = 2_000_000_000, start = 1)
        history.undo()
        val restored = EditorHistory()
        restored.restore(history.snapshot())
        assertFalse(restored.canRedo)
    }

    @Test
    fun typingInOneBreathIsOneEntry() {
        val history = EditorHistory()
        history.type("a", at = 0, start = 0)
        history.type("b", at = 100_000_000, start = 1)
        history.type("c", at = 200_000_000, start = 2)

        val entry = history.undo()
        assertEquals("abc", entry?.after)
        assertEquals("", entry?.before)
        assertEquals(DocumentRange(0, 3), entry?.range)
        assertFalse(history.canUndo)
    }

    @Test
    fun aPauseSplitsTheEntry() {
        val history = EditorHistory()
        history.type("a", at = 0, start = 0)
        history.type("b", at = 2_000_000_000, start = 1)

        assertEquals("b", history.undo()?.after)
        assertEquals("a", history.undo()?.after)
    }

    @Test
    fun backspacesMergeInTheOtherDirection() {
        val history = EditorHistory()
        history.type("abc", at = 0, start = 0)
        history.record(DocumentRange(2, 2), DocumentRange(2, 3), "c", "", EditSource.User, 2_000_000_000)
        history.record(DocumentRange(1, 1), DocumentRange(1, 2), "b", "", EditSource.User, 2_100_000_000)

        val entry = history.undo()
        assertEquals("", entry?.after)
        assertEquals("bc", entry?.before)
        assertEquals(DocumentRange(1, 1), entry?.range)
    }

    @Test
    fun externalEditsAreRecordedNowhereNearTheKeyboardStack() {
        val history = EditorHistory()
        history.record(DocumentRange(0, 10), DocumentRange(0, 0), "", "external text", EditSource.External, 0)
        history.record(DocumentRange(0, 11), DocumentRange(0, 0), "", "system text", EditSource.System, 10)

        assertFalse(history.canUndo)
        assertEquals(null, history.undo())
    }

    @Test
    fun undoThenRedoRoundTrips() {
        val history = EditorHistory()
        history.type("x", at = 0, start = 0)

        val undone = history.undo()
        assertTrue(history.canRedo)
        assertEquals("x", undone?.after)

        val redone = history.redo()
        assertEquals("x", redone?.after)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test
    fun aNewEditClearsRedo() {
        val history = EditorHistory()
        history.type("x", at = 0, start = 0)
        history.undo()
        assertTrue(history.canRedo)

        history.type("y", at = 5_000_000_000, start = 0)
        assertFalse(history.canRedo)
    }

    @Test
    fun theStackIsCappedWithoutLosingTheNewest() {
        val history = EditorHistory(limit = 3)
        repeat(10) { index ->
            history.type("$index", at = index * 2_000_000_000L, start = 0)
        }
        repeat(3) { assertTrue(history.undo() != null) }
        assertFalse(history.canUndo)
    }

    @Test
    fun anAbandonedUndoStaysAvailable() {
        val history = EditorHistory()
        history.type("x", at = 0, start = 0)
        val entry = history.undo()!!
        history.abandon(entry)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)
    }
}

class EditorControllerUndoTest {

    @Test
    fun undoRestoresTextAndCaret() {
        val controller = EditorController("hello")
        controller.setCaret(5)
        controller.type("!")
        assertEquals("hello!", controller.document.text())

        assertTrue(controller.undo())
        assertEquals("hello", controller.document.text())
        assertEquals(5, controller.caret)
    }

    @Test
    fun redoPutsItBack() {
        val controller = EditorController("hello")
        controller.setCaret(0)
        controller.type("x")
        controller.undo()
        assertTrue(controller.redo())
        assertEquals("xhello", controller.document.text())
    }

    @Test
    fun aStaleEntryIsAbandonedInsteadOfSplicingIntoTheWrongPlace() {
        val controller = EditorController("abc")
        controller.setCaret(3)
        controller.type("d")
        assertEquals("abcd", controller.document.text())

        // An external writer rewrites the tail the user just typed; the old undo range no longer holds "d".
        controller.replace(DocumentRange(3, 4), "ZZ", EditSource.External)

        assertFalse(controller.undo())
        assertEquals("abcZZ", controller.document.text())
    }

    @Test
    fun undoDoesNotCrossIntoExternalEdits() {
        val controller = EditorController("abc")
        controller.setCaret(3)
        controller.type("d")
        controller.replace(DocumentRange(0, 1), "A", EditSource.External)

        assertTrue(controller.undo())
        // The external replacement of "a" is untouched; only the user's "d" went away.
        assertEquals("Abc", controller.document.text())
    }
}