package com.cataiyst.app

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.util.Collections
import org.junit.Assert.assertTrue
import org.junit.Test

class FileWatcherTest {

    /**
     * One watcher per test. Registration is asynchronous, so instead of sleeping and hoping, the
     * helper pokes the directory until an event actually arrives; only then does the interesting
     * write happen.
     */
    private fun collectUntil(
        root: File,
        interesting: () -> Unit,
        predicate: (Set<String>) -> Boolean,
    ) = runBlocking {
        val seen: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
        val job = launch { FileWatcher(root).changes().collect { batch -> seen.addAll(batch) } }
        try {
            withTimeout(20_000) {
                var poke = 0
                while (seen.isEmpty()) {
                    File(root, "poke-${poke++}.txt").writeText("x")
                    delay(500)
                }
            }
            interesting()
            awaitSeen(seen, predicate)
        } finally {
            job.cancelAndJoin()
        }
        seen.toSet()
    }

    private suspend fun awaitSeen(seen: Set<String>, predicate: (Set<String>) -> Boolean) {
        withTimeout(12_000) {
            while (!predicate(seen)) delay(50)
        }
    }

    @Test
    fun `a file created by someone else is reported`() {
        val root = Files.createTempDirectory("cataiyst-watch").toFile()
        try {
            val seen = collectUntil(
                root = root,
                interesting = { File(root, "hello.txt").writeText("hi") },
                predicate = { "hello.txt" in it },
            )
            assertTrue("seen=$seen", "hello.txt" in seen)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `metadata directories are not reported`() {
        val root = Files.createTempDirectory("cataiyst-watch").toFile()
        try {
            val meta = File(root, ".cataiyst/memory").apply { mkdirs() }
            val seen = collectUntil(
                root = root,
                interesting = {
                    File(meta, "note.md").writeText("x")
                    File(root, "real.txt").writeText("x")
                },
                predicate = { "real.txt" in it },
            )
            assertTrue("seen=$seen", "real.txt" in seen)
            assertTrue("seen=$seen", seen.none { it.startsWith(".cataiyst") })
        } finally {
            root.deleteRecursively()
        }
    }
}