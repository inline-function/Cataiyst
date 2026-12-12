package com.cataiyst.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sample plugin's script, executed by the same engine and with the same bindings the app
 * supplies. Node was used while writing it; this is the check that matters, because Rhino is what
 * ships.
 */
class SamplePluginScriptTest {

    @Test
    fun theCsvSampleRendersAlignedColumnsUnderRhino() {
        val script = File("../samples/plugins/cataiyst.csv/table.js")
        assertTrue("missing sample script: ${script.absolutePath}", script.isFile)

        val result = ScriptHost(budgetMillis = 1_000).run(
            script.readText(),
            mapOf(
                "text" to "a,bb\nccc,d\n",
                "target" to "data.csv",
                "name" to "data.csv",
            ),
        )
        assertTrue(result.error, result.ok)
        assertEquals("a   | bb\nccc | d ", result.value)
    }

    @Test
    fun theCsvSampleCannotReachTheJavaRuntime() {
        val script = File("../samples/plugins/cataiyst.csv/table.js")
        val result = ScriptHost(budgetMillis = 1_000).run(
            script.readText() + "\njava.lang.System.exit(1);",
            mapOf("text" to "a\n", "target" to "x", "name" to "x"),
        )
        assertTrue(!result.ok)
    }
}