package com.cataiyst.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PermissionsTest {

    private val manifest = PluginManifest(
        id = "x",
        version = "1",
        api = 1,
        permissions = setOf(Permissions.WORKSPACE_READ),
        contributes = Contributions(),
    )

    @Test
    fun declaredPermissionsAreNotReported() {
        assertTrue(Permissions.missing(manifest, listOf(Permissions.WORKSPACE_READ)).isEmpty())
    }

    @Test
    fun undeclaredPermissionsAreReportedByName() {
        assertEquals(
            listOf(Permissions.UI_TABS),
            Permissions.missing(manifest, listOf(Permissions.WORKSPACE_READ, Permissions.UI_TABS)),
        )
    }
}