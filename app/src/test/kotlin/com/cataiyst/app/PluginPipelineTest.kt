package com.cataiyst.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The whole plugin path, minus Android: a real plugin directory is loaded into the registry, the
 * declared script is resolved, and that script renders a real CSV through Rhino.
 */
class PluginPipelineTest {

    private fun tempRoot(): File =
        File(System.getProperty("java.io.tmpdir"), "cataiyst-plugins-${System.nanoTime()}").also { it.mkdirs() }

    private fun copySample(into: File) {
        val source = File("../samples/plugins/cataiyst.csv")
        assertTrue("missing sample plugin at ${source.absolutePath}", source.isDirectory)
        val target = File(into, "cataiyst.csv").also { it.mkdirs() }
        source.listFiles()!!.filter { it.isFile }.forEach { file -> file.copyTo(File(target, file.name), overwrite = true) }
    }

    @Test
    fun theSamplePluginLoadsRegistersAndRenders() {
        val root = tempRoot()
        copySample(root)

        val host = PluginHost(root)
        val loaded = host.load()

        assertEquals(1, loaded.installed)
        assertTrue(loaded.rejected.isEmpty())
        assertEquals(1, loaded.tabs.size)
        assertEquals(1, loaded.panels.size)
        assertEquals("cataiyst.csv/table", loaded.tabs.first().id)
        assertEquals(setOf("workspace:read", "ui:tabs", "ui:panels"), loaded.manifests["cataiyst.csv"]!!.permissions)

        val script = host.scriptSource("cataiyst.csv", "table.js")
        assertTrue(script != null)

        val rendered = ScriptHost(1_000).run(
            script!!,
            mapOf("text" to "name,qty\nsmall,3\nlonger,412\n", "target" to "data.csv", "name" to "data.csv"),
        )
        assertTrue(rendered.error, rendered.ok)
        assertTrue(rendered.value.contains("name  "))
        assertTrue(rendered.value.contains("| qty"))
        root.deleteRecursively()
    }

    @Test
    fun aScriptCannotWalkOutOfItsPluginDirectory() {
        val root = tempRoot()
        copySample(root)
        val host = PluginHost(root)
        assertTrue(host.scriptSource("cataiyst.csv", "../cataiyst.csv/table.js") == null)
        assertTrue(host.scriptSource("cataiyst.csv", "/etc/passwd") == null)
        root.deleteRecursively()
    }
}