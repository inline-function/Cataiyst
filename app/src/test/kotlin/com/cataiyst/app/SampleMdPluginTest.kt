package com.cataiyst.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.cataiyst.plugin.ViewSpec

/** The markdown plugin is a language contribution and a rendered tab, never a completion source. */
class SampleMdPluginTest {

    private fun tempRoot(): File =
        File(System.getProperty("java.io.tmpdir"), "cataiyst-md-${System.nanoTime()}").also { it.mkdirs() }

    @Test
    fun theMarkdownSampleLoadsAsARenderedLanguageTab() {
        val source = File("../samples/plugins/cataiyst.md")
        assertTrue("missing sample plugin at ${source.absolutePath}", source.isDirectory)

        val root = tempRoot()
        val target = File(root, "cataiyst.md").also { it.mkdirs() }
        source.listFiles()!!.filter { it.isFile }.forEach { file ->
            file.copyTo(File(target, file.name), overwrite = true)
        }

        val loaded = PluginHost(root).load()
        assertEquals(1, loaded.installed)
        assertTrue(loaded.rejected.isEmpty())
        assertEquals(1, loaded.tabs.size)
        assertEquals("cataiyst.md/preview", loaded.tabs.first().id)
        assertTrue(loaded.tabs.first().view is ViewSpec.Markdown)
        assertEquals(setOf("workspace:read", "ui:tabs"), loaded.manifests.getValue("cataiyst.md").permissions)
        assertEquals(1, loaded.languages.size)
        assertEquals(listOf(".md", ".markdown"), loaded.languages.first().extensions)
        assertNull(loaded.languages.first().lsp)
        assertTrue(loaded.manifests.getValue("cataiyst.md").contributes.commands.isEmpty())
        root.deleteRecursively()
    }
}
