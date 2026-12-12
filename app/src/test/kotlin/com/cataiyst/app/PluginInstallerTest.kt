package com.cataiyst.app

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginInstallerTest {

    private fun tempDir(): File = File(System.getProperty("java.io.tmpdir"), "cataiyst-test-${System.nanoTime()}").also { it.mkdirs() }

    private fun zipOf(dir: File, name: String, entries: Map<String, String>): File {
        val zip = File(dir, name)
        ZipOutputStream(zip.outputStream()).use { out ->
            entries.forEach { (path, body) ->
                out.putNextEntry(ZipEntry(path))
                out.write(body.toByteArray())
                out.closeEntry()
            }
        }
        return zip
    }

    private val manifest = """
        {
          "id": "demo.one",
          "version": "1.0.0",
          "api": 1,
          "permissions": ["ui:tabs"],
          "contributes": { "tabs": [{ "id": "t", "title": "T", "match": "**/*.x", "view": { "type": "text" } }] }
        }
    """.trimIndent()

    @Test
    fun inspectReadsTheManifestWithoutInstalling() {
        val dir = tempDir()
        val zip = zipOf(dir, "p.zip", mapOf("plugin.json" to manifest))
        val result = PluginInstaller.inspect(zip) as com.cataiyst.plugin.ManifestResult.Accepted
        assertEquals("demo.one", result.manifest.id)
        assertEquals(setOf("ui:tabs"), result.manifest.permissions)
        dir.deleteRecursively()
    }

    @Test
    fun inspectRejectsAZipWithoutAManifest() {
        val dir = tempDir()
        val zip = zipOf(dir, "p.zip", mapOf("main.js" to "1"))
        assertTrue(PluginInstaller.inspect(zip) is com.cataiyst.plugin.ManifestResult.Rejected)
        dir.deleteRecursively()
    }

    @Test
    fun aValidZipInstallsUnderItsManifestId() {
        val dir = tempDir()
        val root = File(dir, "plugins").also { it.mkdirs() }
        val zip = zipOf(dir, "p.zip", mapOf("plugin.json" to manifest, "main.js" to "1"))

        val result = PluginInstaller.install(zip, root) as PluginInstaller.Result.Ok
        assertEquals("demo.one", result.installed.id)
        assertEquals(1, result.installed.tabs)
        assertTrue(File(root, "demo.one/plugin.json").isFile)
        assertTrue(File(root, "demo.one/main.js").isFile)
        dir.deleteRecursively()
    }

    @Test
    fun aZipWithOneTopLevelDirectoryWorks() {
        val dir = tempDir()
        val root = File(dir, "plugins").also { it.mkdirs() }
        val zip = zipOf(dir, "p.zip", mapOf("demo/plugin.json" to manifest, "demo/main.js" to "1"))

        val result = PluginInstaller.install(zip, root) as PluginInstaller.Result.Ok
        assertTrue(File(root, "demo.one/main.js").isFile)
        dir.deleteRecursively()
    }

    @Test
    fun anEntryThatEscapesTheInstallDirectoryIsRefused() {
        val dir = tempDir()
        val root = File(dir, "plugins").also { it.mkdirs() }
        val zip = zipOf(dir, "p.zip", mapOf("plugin.json" to manifest, "../evil.txt" to "x"))

        val result = PluginInstaller.install(zip, root)
        assertTrue(result is PluginInstaller.Result.Failed)
        assertTrue(!File(dir, "evil.txt").exists())
        dir.deleteRecursively()
    }

    @Test
    fun aZipWithoutAManifestInstallsNothing() {
        val dir = tempDir()
        val root = File(dir, "plugins").also { it.mkdirs() }
        val zip = zipOf(dir, "p.zip", mapOf("main.js" to "1"))
        assertTrue(PluginInstaller.install(zip, root) is PluginInstaller.Result.Failed)
        dir.deleteRecursively()
    }

    @Test
    fun aManifestWithANewerApiIsRefused() {
        val dir = tempDir()
        val root = File(dir, "plugins").also { it.mkdirs() }
        val zip = zipOf(dir, "p.zip", mapOf("plugin.json" to """{"id":"x","api":99}"""))
        assertTrue(PluginInstaller.install(zip, root) is PluginInstaller.Result.Failed)
        dir.deleteRecursively()
    }
}