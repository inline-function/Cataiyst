package com.cataiyst.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ManifestTest {

    private val sample = """
        {
          "id": "cataiyst.markdown",
          "version": "1.0.0",
          "api": 1,
          "permissions": ["workspace:read", "ui:tabs"],
          "contributes": {
            "tabs": [
              { "id": "md-preview", "title": "预览", "match": "**/*.md", "view": { "type": "markdown" } },
              { "id": "web", "title": "网页", "match": "http*://**", "view": { "type": "web" } }
            ],
            "panels": [{ "id": "output", "title": "输出", "view": { "type": "text", "source": "exec" } }],
            "commands": [{ "id": "format", "title": "格式化", "run": "main.js#format" }],
            "keybindings": [{ "command": "format", "key": "ctrl+alt+l" }],
            "languages": [{ "extensions": ["kt"], "lsp": { "command": "kotlin-language-server", "args": ["--stdio"] } }]
          }
        }
    """.trimIndent()

    @Test
    fun aWellFormedManifestIsAcceptedWhole() {
        val accepted = Manifests.parse(sample) as ManifestResult.Accepted
        val manifest = accepted.manifest
        assertEquals("cataiyst.markdown", manifest.id)
        assertEquals(setOf("workspace:read", "ui:tabs"), manifest.permissions)
        assertEquals(2, manifest.contributes.tabs.size)
        assertEquals("预览", manifest.contributes.tabs.first().title)
        assertTrue(manifest.contributes.tabs.first().view is ViewSpec.Markdown)
        assertEquals(1, manifest.contributes.panels.size)
        assertEquals("exec", (manifest.contributes.panels.first().view as ViewSpec.Text).source)
        assertEquals(1, manifest.contributes.keybindings.size)
        assertEquals("--stdio", manifest.contributes.languages.first().lsp?.args?.first())
    }

    @Test
    fun aNewerApiIsRefusedByName() {
        val rejected = Manifests.parse("""{"id":"x","api":9}""") as ManifestResult.Rejected
        assertTrue(rejected.reason.contains("API 9"))
    }

    @Test
    fun aMissingIdIsRefused() {
        assertTrue(Manifests.parse("""{"api":1}""") is ManifestResult.Rejected)
        assertTrue(Manifests.parse("not json") is ManifestResult.Rejected)
    }

    @Test
    fun anUnknownViewTypeSurvivesAsUnknownRatherThanBecomingText() {
        val accepted = Manifests.parse(
            """{"id":"x","contributes":{"tabs":[{"id":"t","title":"T","view":{"type":"hologram"}}]}}""",
        ) as ManifestResult.Accepted
        assertEquals(ViewSpec.Unknown("hologram"), accepted.manifest.contributes.tabs.first().view)
    }

    @Test
    fun anEmptyManifestStillLoadsWithNoContributions() {
        val accepted = Manifests.parse("""{"id":"bare"}""") as ManifestResult.Accepted
        assertTrue(accepted.manifest.contributes.tabs.isEmpty())
        assertTrue(accepted.manifest.contributes.panels.isEmpty())
    }

    @Test
    fun templatesAndProjectScopeAreParsed() {
        val json = """
            {
              "id": "cataiyst.python",
              "api": 1,
              "appliesTo": ["python"],
              "contributes": {
                "templates": [{
                  "id": "python",
                  "title": "Python",
                  "badge": "Python 项目",
                  "accent": "green",
                  "seed": { "main.py": "print(1)" },
                  "tasks": [{ "id": "run", "title": "运行", "command": "python3 main.py" }],
                  "runtime": { "id": "python", "check": "python3 -V" }
                }]
              }
            }
        """.trimIndent()
        val manifest = (Manifests.parse(json) as ManifestResult.Accepted).manifest
        assertEquals(setOf("python"), manifest.appliesTo)
        assertTrue(manifest.appliesToProject("python"))
        assertFalse(manifest.appliesToProject("blank"))
        val template = manifest.contributes.templates.single()
        assertEquals("Python 项目", template.badge)
        assertEquals("print(1)", template.seed["main.py"])
        assertEquals("python3 main.py", template.tasks.single().command)
        assertEquals("python3 -V", template.runtime?.check)
    }

    @Test
    fun aPluginWithoutScopeAppliesEverywhere() {
        val manifest = (Manifests.parse(sample) as ManifestResult.Accepted).manifest
        assertTrue(manifest.appliesToProject("python"))
        assertTrue(manifest.appliesToProject("blank"))
    }
}

class RegistryTest {

    @Test
    fun duplicateIdsAreRefusedRatherThanReplacing() {
        val registry = TabKindRegistry()
        assertTrue(registry.register(DeclaredTabKind("a", "A", "**", ViewSpec.Text())))
        assertFalse(registry.register(DeclaredTabKind("a", "Replaced", "**", ViewSpec.Text())))
        assertEquals("A", registry.byId("a")?.title)
        assertNull(registry.byId("missing"))
    }

    @Test
    fun builtInsRegisterCleanly() {
        val registry = TabKindRegistry(BuiltIns.tabKinds())
        assertEquals(BuiltIns.tabKinds().size, registry.all().size)
        assertTrue(registry.byId(BuiltIns.EDITOR) != null)
        assertEquals(2, PanelRegistry(BuiltIns.panels()).all().size)
    }

    @Test
    fun targetMatchingOffersEveryWayToOpenAFile() {
        val registry = TabKindRegistry(BuiltIns.tabKinds())
        val kinds = registry.forTarget("docs/README.md").map { it.id }
        assertTrue(BuiltIns.EDITOR in kinds)
        assertTrue("markdown-preview" in kinds)

        val plain = registry.forTarget("src/main.kt").map { it.id }
        assertTrue(BuiltIns.EDITOR in plain)
        assertFalse("markdown-preview" in plain)
    }

    @Test
    fun globDistinguishesOneSegmentFromMany() {
        assertTrue(Glob.matches("**/*.md", "README.md"))
        assertTrue(Glob.matches("**/*.md", "docs/a/b/README.md"))
        assertFalse(Glob.matches("*.md", "docs/README.md"))
        assertTrue(Glob.matches("*.md", "README.md"))
        assertTrue(Glob.matches("http*://**", "https://example.com/a"))
        assertFalse(Glob.matches("http*://**", "docs/index.html"))
    }

    @Test
    fun unregisterRemovesTheContributionEntirely() {
        val registry = PanelRegistry(BuiltIns.panels())
        registry.unregister(BuiltIns.REPO)
        assertNull(registry.byId(BuiltIns.REPO))
        assertEquals(1, registry.all().size)
    }
}