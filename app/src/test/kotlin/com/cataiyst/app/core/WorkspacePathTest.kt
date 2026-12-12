package com.cataiyst.app.core
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorkspacePathTest {

    private fun valid(path: String, rules: PathRules = PlatformPaths.Posix): String {
        val check = WorkspacePath.check(path, rules)
        assertTrue(check is PathCheck.Valid, "expected valid: $path, got $check")
        return check.path
    }

    private fun invalid(path: String, rules: PathRules = PlatformPaths.Posix) {
        assertTrue(WorkspacePath.check(path, rules) is PathCheck.Invalid, "expected invalid: $path")
    }

    @Test
    fun plainRelativePathsPassAndAreNormalised() {
        assertEquals("src/main.kt", valid("src/main.kt"))
        assertEquals("a/b/c", valid("a/b/c"))
    }

    @Test
    fun absoluteAndDrivePathsAreRefused() {
        invalid("/etc/passwd")
        invalid("\\Windows\\system32")
        invalid("C:/Windows/system.ini")
    }

    @Test
    fun traversalAndEmptySegmentsAreRefused() {
        invalid("../outside.txt")
        invalid("a/../../b")
        invalid("a//b")
        invalid("a/./b")
        invalid(".")
        invalid("")
    }

    @Test
    fun backslashesAreRefusedSoOneCanonicalSpellingExists() {
        invalid("src\\main.kt")
    }

    @Test
    fun colonsAreRefusedForWindowsDataStreams() {
        invalid("notes.txt:stream")
    }

    @Test
    fun windowsReservedNamesAndTrailingDotsAreRefusedOnlyOnWindows() {
        valid("con/notes.txt") // legal on posix
        invalid("con/notes.txt", PlatformPaths.Windows)
        invalid("aux.txt", PlatformPaths.Windows)
        invalid("dir/name.", PlatformPaths.Windows)
        invalid("dir/name ", PlatformPaths.Windows)
    }

    @Test
    fun longPathsAreRefused() {
        invalid("a".repeat(300))
    }
}