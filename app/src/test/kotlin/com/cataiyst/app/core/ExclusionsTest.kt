package com.cataiyst.app.core
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExclusionsTest {

    @Test
    fun baseSetIsSharedByEveryPlatform() {
        for (kind in PlatformKind.entries) {
            val rules = Exclusions.defaults(kind)
            assertTrue(".git" in rules, "missing .git on $kind")
            assertTrue("node_modules" in rules, "missing node_modules on $kind")
            assertTrue("build" in rules, "missing build on $kind")
        }
    }

    @Test
    fun platformAdditionsDoNotLeakAcrossPlatforms() {
        assertTrue("Android/data" in Exclusions.defaults(PlatformKind.Android))
        assertFalse("Android/data" in Exclusions.defaults(PlatformKind.Windows))
        assertTrue("AppData" in Exclusions.defaults(PlatformKind.Windows))
        assertFalse("AppData" in Exclusions.defaults(PlatformKind.Android))
    }

    @Test
    fun projectEntriesAreMergedNotReplacingDefaults() {
        val rules = Exclusions.merge(listOf("dist", "/vendor/", "  "), PlatformKind.Linux)
        assertTrue("dist" in rules)
        assertTrue("vendor" in rules)
        assertTrue(".git" in rules)
        assertFalse("" in rules)
    }

    @Test
    fun aNestedNameOnlyMatchesTheWholeSegment() {
        val rules = Exclusions.defaults(PlatformKind.Linux)
        assertTrue(Exclusions.isExcluded("build/out.txt", rules))
        assertTrue(Exclusions.isExcluded("src/build/out.txt", rules))
        assertFalse(Exclusions.isExcluded("src/builder/out.txt", rules))
    }

    @Test
    fun pathLikeRulesMatchTheSubtree() {
        val rules = Exclusions.defaults(PlatformKind.Android)
        assertTrue(Exclusions.isExcluded("Android/data/com.x/files", rules))
        assertFalse(Exclusions.isExcluded("Android/app/src", rules))
    }

    @Test
    fun windowsRulesCanBeCaseInsensitive() {
        val rules = Exclusions.defaults(PlatformKind.Windows)
        assertTrue(Exclusions.isExcluded("appdata/local", rules, caseInsensitive = true))
        assertFalse(Exclusions.isExcluded("appdata/local", rules))
    }

    @Test
    fun projectRulesCanExcludeAWholeSubtree() {
        val rules = Exclusions.merge(listOf("docs/archive"), PlatformKind.Linux)
        assertTrue(Exclusions.isExcluded("docs/archive/old.md", rules))
        assertFalse(Exclusions.isExcluded("docs/archive-old.md", rules))
    }
}