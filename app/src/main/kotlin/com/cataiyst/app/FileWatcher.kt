package com.cataiyst.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.WatchKey
import java.util.concurrent.TimeUnit

/**
 * Changes to a workspace made by someone else — adb, a guest process, another editor.
 *
 * The page already hears about its own writes through [Workspace.onWrite]; this covers the paths
 * that never pass through that object. Events are coalesced by watching for a quiet poll: three
 * hundred milliseconds with nothing new is one refresh, not thirty.
 *
 * Only alive while collected. A watcher that outlived the page would be a battery story with no
 * reader, and on this platform a suspended background process stops draining it anyway.
 */
class FileWatcher(private val root: File) {

    fun changes(): Flow<Set<String>> = callbackFlow {
        val service = FileSystems.getDefault().newWatchService()
        val rootPath = root.toPath()
        val registered = mutableSetOf<Path>()

        fun register(dir: Path) {
            if (!Files.isDirectory(dir) || !registered.add(dir)) return
            runCatching {
                dir.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY)
            }.onFailure {
                registered.remove(dir)
                if (BuildConfig.DEBUG) android.util.Log.w("CataiystWatch", "register $dir failed: ${it.message}")
            }
        }

        fun registerTree(start: Path) {
            runCatching {
                Files.walk(start, MAX_DEPTH).use { stream ->
                    stream.filter { Files.isDirectory(it) }.forEach(::register)
                }
            }
        }

        val worker = launch(Dispatchers.IO) {
            registerTree(rootPath)
            if (BuildConfig.DEBUG) android.util.Log.i("CataiystWatch", "watching $rootPath dirs=${registered.size}")
            val pending = mutableSetOf<String>()
            while (isActive) {
                val key: WatchKey? = runCatching { service.poll(POLL_MS, TimeUnit.MILLISECONDS) }.getOrNull()
                if (key != null) {
                    for (event in key.pollEvents()) {
                        val context = event.context() as? Path ?: continue
                        val changed = (key.watchable() as Path).resolve(context)
                        if (event.kind() == ENTRY_CREATE) {
                            runCatching { if (Files.isDirectory(changed)) registerTree(changed) }
                        }
                        val relative = runCatching { rootPath.relativize(changed) }.getOrNull() ?: continue
                        val path = relative.toString().replace('\\', '/')
                        // The engine's own metadata is not the user's file tree.
                        if (path.isEmpty() || path.startsWith(".cataiyst")) continue
                        pending += path
                    }
                    key.reset()
                } else if (pending.isNotEmpty()) {
                    trySend(pending.toSet())
                    pending.clear()
                }
            }
        }

        awaitClose {
            worker.cancel()
            runCatching { service.close() }
        }
    }

    private companion object {
        const val POLL_MS = 300L
        const val MAX_DEPTH = 12
    }
}