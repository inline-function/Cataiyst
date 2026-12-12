package com.cataiyst.app

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginHostTest {

    private fun plugin(id: String): File {
        val root = Files.createTempDirectory("plugins").toFile()
        val dir = File(root, "p").apply { mkdirs() }
        File(dir, "plugin.json").writeText(
            """
            {
              "id": "$id",
              "version": "1.0.0",
              "api": 1,
              "permissions": ["ui:tabs"],
              "contributes": {
                "tabs": [{ "id": "t", "title": "T", "match": "**/*.txt", "view": { "type": "text" } }],
                "panels": [{ "id": "p", "title": "P", "view": { "type": "text" } }]
              }
            }
            """.trimIndent(),
        )
        return root
    }

    @Test
    fun `a disabled plugin keeps its manifest but contributes nothing`() {
        val root = plugin("demo")
        try {
            val on = PluginHost(root).load()
            assertEquals(1, on.tabs.size)
            assertEquals(1, on.panels.size)
            assertTrue(on.disabled.isEmpty())

            val off = PluginHost(root).load(setOf("demo"))
            assertTrue(off.tabs.isEmpty())
            assertTrue(off.panels.isEmpty())
            assertTrue("demo" in off.manifests)
            assertEquals(setOf("demo"), off.disabled)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `a disabled plugin is still counted as installed`() {
        val root = plugin("demo")
        try {
            val off = PluginHost(root).load(setOf("demo"))
            assertEquals(1, off.installed)
        } finally {
            root.deleteRecursively()
        }
    }
}