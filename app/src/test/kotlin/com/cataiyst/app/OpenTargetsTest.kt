package com.cataiyst.app

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenTargetsTest {

    private fun workspace(): Workspace {
        val root = Files.createTempDirectory("cataiyst-open").toFile()
        return Workspace(root)
    }

    @Test
    fun `relative text file opens as an editor inside the workspace`() {
        val workspace = workspace()
        File(workspace.root, "notes.txt").writeText("hello")
        val target = classifyOpen("notes.txt", workspace)
        assertTrue(target is OpenTarget.Editor)
        target as OpenTarget.Editor
        assertEquals("notes.txt", target.target)
        assertFalse(target.external)
    }

    @Test
    fun `markdown still uses the editor, whose default view is the reader`() {
        val workspace = workspace()
        File(workspace.root, "guide.md").writeText("# hi")
        val target = classifyOpen("guide.md", workspace) as OpenTarget.Editor
        assertEquals("guide.md", target.target)
    }

    @Test
    fun `html offers text and page`() {
        val workspace = workspace()
        File(workspace.root, "index.html").writeText("<html></html>")
        val target = classifyOpen("index.html", workspace)
        assertTrue(target is OpenTarget.HtmlChoice)
        assertTrue((target as OpenTarget.HtmlChoice).fileTarget!!.endsWith("index.html"))
    }

    @Test
    fun `scripts offer edit and run, and only workspace scripts are runnable`() {
        val workspace = workspace()
        File(workspace.root, "run.sh").writeText("echo hi")
        val inside = classifyOpen("run.sh", workspace) as OpenTarget.ScriptChoice
        assertEquals("run.sh", inside.consolePath)

        val outside = Files.createTempDirectory("cataiyst-ext").toFile()
        val script = File(outside, "x.sh").apply { writeText("echo hi") }
        val external = classifyOpen(script.absolutePath, workspace) as OpenTarget.ScriptChoice
        assertTrue(external.external)
        assertEquals(null, external.consolePath)
        assertTrue(external.editorTarget.startsWith("ext:"))
    }

    @Test
    fun `media extensions become media tabs`() {
        val workspace = workspace()
        File(workspace.root, "a.png").writeBytes(byteArrayOf(1, 2, 3))
        File(workspace.root, "b.mp4").writeBytes(byteArrayOf(1))
        File(workspace.root, "c.mp3").writeBytes(byteArrayOf(1))
        assertEquals("image", (classifyOpen("a.png", workspace) as OpenTarget.Media).kindId)
        assertEquals("video", (classifyOpen("b.mp4", workspace) as OpenTarget.Media).kindId)
        assertEquals("audio", (classifyOpen("c.mp3", workspace) as OpenTarget.Media).kindId)
    }

    @Test
    fun `urls are html choices without a file`() {
        val target = classifyOpen("https://example.com/a", workspace()) as OpenTarget.HtmlChoice
        assertEquals("https://example.com/a", target.url)
        assertEquals(null, target.fileTarget)
    }

    @Test
    fun `binary unknown asks before opening as an editor`() {
        val workspace = workspace()
        File(workspace.root, "blob.bin").writeBytes(byteArrayOf(0, 0, 0, 0, 1, 2))
        assertTrue(classifyOpen("blob.bin", workspace) is OpenTarget.Unknown)
    }

    @Test
    fun `a missing file is a message, not a tab`() {
        assertTrue(classifyOpen("nope.txt", workspace()) is OpenTarget.Message)
    }

    @Test
    fun `external text is read-only-by-default classification`() {
        val workspace = workspace()
        val outside = Files.createTempDirectory("cataiyst-ext-text").toFile()
        val file = File(outside, "note.txt").apply { writeText("x") }
        val target = classifyOpen(file.absolutePath, workspace) as OpenTarget.Editor
        assertTrue(target.external)
        assertTrue(target.target.startsWith("ext:"))
    }
}