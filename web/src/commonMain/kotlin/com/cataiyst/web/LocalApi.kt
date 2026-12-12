package com.cataiyst.web

/**
 * The shell's door to the app's loopback HTTP service (notes/local-server-api.md).
 *
 * The contract is common code; the fetch implementation lives in the wasmJs source set.
 * Every call reports failure as null data rather than throwing into a composition, so the
 * shell falls back to the sample project when no phone is attached.
 */
internal interface LocalApi {
    suspend fun projects(): List<ProjectEntry>?
    suspend fun files(projectId: String, path: String = ""): List<FileNode>?
    suspend fun text(projectId: String, path: String): String?
    suspend fun gitStatus(projectId: String): GitSnapshot?
    suspend fun uiState(projectId: String): UiShellState?
    suspend fun exec(projectId: String, command: String): ExecResult?
    suspend fun writeText(projectId: String, path: String, text: String): Boolean
}

internal data class UiTab(val kind: String, val target: String, val label: String)
internal data class UiShellState(val panel: String, val filesOpen: Boolean, val panelOpen: Boolean, val tabs: List<UiTab>)
internal data class ExecResult(val exit: Int?, val output: String, val ms: Long)


/** Creates the platform client; the wasm target is the only one this module ships for. */
internal expect fun createLocalApi(baseUrl: String, token: String): LocalApi
