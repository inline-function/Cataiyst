package com.cataiyst.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommandRegistryTest {

    @Test
    fun `a command needs ui commands and a script entry`() {
        val allowed = manifest("fmt", setOf(Permissions.UI_COMMANDS), listOf(CommandContribution("run", "格式化", "fmt.js")))
        val denied = manifest("quiet", emptySet(), listOf(CommandContribution("run", "格式化", "fmt.js")))
        val noScript = manifest("empty", setOf(Permissions.UI_COMMANDS), listOf(CommandContribution("noop", "空", null)))

        val commands = Commands.of(listOf(allowed, denied, noScript))
        assertEquals(1, commands.size)
        assertEquals("fmt/run", commands.single().id)
        assertEquals("fmt.js", commands.single().run)
        assertTrue(Permissions.UI_COMMANDS in commands.single().permissions)
    }

    @Test
    fun `command ids are namespaced by plugin`() {
        val one = manifest("a", setOf(Permissions.UI_COMMANDS), listOf(CommandContribution("x", "X", "x.js")))
        val two = manifest("b", setOf(Permissions.UI_COMMANDS), listOf(CommandContribution("x", "X", "x.js")))
        assertEquals(listOf("a/x", "b/x"), Commands.of(listOf(one, two)).map { it.id })
    }

    private fun manifest(id: String, permissions: Set<String>, commands: List<CommandContribution>) =
        PluginManifest(
            id = id,
            version = "1",
            api = Manifests.HOST_API,
            permissions = permissions,
            contributes = Contributions(commands = commands),
        )
}