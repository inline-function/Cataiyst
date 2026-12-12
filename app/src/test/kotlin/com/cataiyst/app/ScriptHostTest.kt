package com.cataiyst.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptHostTest {

    private val host = ScriptHost(budgetMillis = 200)

    @Test
    fun aScriptReturnsAStringBuiltFromItsBindings() {
        val result = host.run(
            "title.toUpperCase() + ':' + count",
            mapOf("title" to "hello", "count" to 3),
        )
        assertTrue(result.ok)
        assertEquals("HELLO:3", result.value)
    }

    @Test
    fun javaRuntimeIsNotReachableByName() {
        val result = host.run("java.lang.System.exit(1)")
        assertFalse(result.ok)
        assertTrue(result.error!!.contains("not defined") || result.error!!.contains("Cannot"))
    }

    @Test
    fun aRunawayLoopStopsAtTheBudget() {
        val started = System.currentTimeMillis()
        val result = host.run("while (true) {}")
        val elapsed = System.currentTimeMillis() - started
        assertFalse(result.ok)
        assertTrue("took $elapsed ms", elapsed < 5_000)
    }

    @Test
    fun aJavaObjectPassedInArrivesAsTextNotAsAHandle() {
        val result = host.run("typeof payload", mapOf("payload" to object {}))
        assertTrue(result.ok)
        assertEquals("string", result.value)
    }
}