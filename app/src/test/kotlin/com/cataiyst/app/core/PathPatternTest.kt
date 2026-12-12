package com.cataiyst.app.core
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PathPatternTest {

    @Test
    fun `star matches one segment only`() {
        val pattern = PathPattern("src/*.kt")
        assertTrue(pattern.matches("src/App.kt"))
        assertFalse(pattern.matches("src/deep/App.kt"))
        assertFalse(pattern.matches("src/App.kts"))
    }

    @Test
    fun `double star spans directories`() {
        val pattern = PathPattern("domain/**/Ids.kt")
        assertTrue(pattern.matches("domain/Ids.kt"))
        assertTrue(pattern.matches("domain/src/commonMain/kotlin/com/cataiyst/domain/Ids.kt"))
        assertFalse(pattern.matches("domain/src/Other.kt"))
    }

    @Test
    fun `double star alone swallows everything`() {
        assertTrue(PathPattern("**").matches("a/b/c"))
    }

    @Test
    fun `ownership overlap is detected across wildcards`() {
        assertTrue(PathPattern("src/**").overlaps(PathPattern("src/main/App.kt")))
        assertTrue(PathPattern("**/network/**").overlaps(PathPattern("app/ui/network.kt")))
        assertFalse(PathPattern("src/**").overlaps(PathPattern("docs/**")))
    }

    @Test
    fun `overlap errs toward reporting overlap`() {
        // Genuinely disjoint, but conservatively flagged so the manager must order them.
        assertTrue(PathPattern("src/a*").overlaps(PathPattern("src/b*")))
    }

    @Test
    fun `redundant consecutive double star is rejected`() {
        assertFalse(runCatching { PathPattern("a/**/**/b") }.isSuccess)
    }
}
