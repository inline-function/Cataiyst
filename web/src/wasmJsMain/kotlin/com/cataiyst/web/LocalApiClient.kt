package com.cataiyst.web

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.Promise

/**
 * The web shell's client for the app's loopback HTTP service (notes/local-server-api.md).
 *
 * The service binds 127.0.0.1 on the phone and is reached from a PC through `adb forward`,
 * so the browser talks to the same URLs the curl examples use. The token rides in the query
 * string because that is a form the server's own authorization accepts on every route
 * (`request.query["token"]`), and it keeps this client free of hand-built request headers.
 * A failure (no phone, no server, wrong token) is reported as null, never thrown into the
 * composition, so the shell falls back to the sample project instead of a blank page.
 */
internal actual fun createLocalApi(baseUrl: String, token: String): LocalApi = LocalApiClient(baseUrl, token)

internal class LocalApiClient(private val baseUrl: String, private val token: String) : LocalApi {

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun get(path: String, query: Map<String, String>): JsonObject? {
        val params = buildList {
            query.forEach { (key, value) -> add("$key=${encode(value)}") }
            if (token.isNotEmpty()) add("token=${encode(token)}")
        }.joinToString("&")
        val url = if (params.isEmpty()) "$baseUrl$path" else "$baseUrl$path?$params"
        val response = runCatching { fetch(url).await() }.getOrNull() ?: return null
        if (!response.ok) return null
        val text = runCatching { response.text().await().toString() }.getOrNull() ?: return null
        return runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
    }

    override suspend fun projects(): List<ProjectEntry>? {
        val root = get("/v1/projects", emptyMap()) ?: return null
        val array: JsonArray = root["projects"]?.jsonArray ?: return null
        return array.mapNotNull { element ->
            val obj = element.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: id
            ProjectEntry(id = id, name = name, lastOpened = "来自本地服务")
        }
    }

    override suspend fun files(projectId: String, path: String): List<FileNode>? {
        val root = get("/v1/files", mapOf("project" to projectId, "path" to path)) ?: return null
        val array: JsonArray = root["entries"]?.jsonArray ?: return null
        return array.mapNotNull { element ->
            val obj = element.jsonObject
            val entryPath = obj["path"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val isDir = obj["dir"]?.jsonPrimitive?.booleanOrNull ?: false
            FileNode(path = entryPath, isDir = isDir)
        }
    }

    override suspend fun text(projectId: String, path: String): String? {
        val root = get("/v1/file", mapOf("project" to projectId, "path" to path)) ?: return null
        return root["text"]?.jsonPrimitive?.contentOrNull
    }

    override suspend fun uiState(projectId: String): UiShellState? {
        val root = get("/v1/ui/state", mapOf("project" to projectId)) ?: return null
        val state = root["state"]?.jsonObject ?: return null
        val tabs = state["tabs"]?.jsonArray.orEmpty().mapNotNull { element ->
            val obj = element.jsonObject
            UiTab(
                kind = obj["kind"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                target = obj["target"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                label = obj["label"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }
        return UiShellState(
            panel = state["panel"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            filesOpen = state["filesOpen"]?.jsonPrimitive?.booleanOrNull ?: false,
            panelOpen = state["panelOpen"]?.jsonPrimitive?.booleanOrNull ?: false,
            tabs = tabs,
        )
    }

    override suspend fun exec(projectId: String, command: String): ExecResult? {
        val body = postJson("/v1/exec", buildJsonObject {
            put("project", projectId); put("command", command)
        }) ?: return null
        return ExecResult(
            exit = body["exit"]?.jsonPrimitive?.intOrNull,
            output = body["output"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            ms = body["ms"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }

    override suspend fun writeText(projectId: String, path: String, text: String): Boolean {
        val body = putJson("/v1/file", buildJsonObject {
            put("project", projectId); put("path", path); put("text", text)
        }) ?: return false
        return body["ok"]?.jsonPrimitive?.booleanOrNull ?: false
    }

    override suspend fun createEntry(projectId: String, path: String, dir: Boolean): Boolean {
        val body = postJson("/v1/file/create", buildJsonObject {
            put("project", projectId); put("path", path); if (dir) put("dir", true)
        }) ?: return false
        return body["ok"]?.jsonPrimitive?.booleanOrNull ?: true
    }

    override suspend fun deleteEntry(projectId: String, path: String): Boolean {
        val body = postJson("/v1/file/delete", buildJsonObject {
            put("project", projectId); put("path", path)
        }) ?: return false
        return body["ok"]?.jsonPrimitive?.booleanOrNull ?: true
    }

    override suspend fun renameEntry(projectId: String, path: String, name: String): Boolean {
        val body = postJson("/v1/file/rename", buildJsonObject {
            put("project", projectId); put("path", path); put("name", name)
        }) ?: return false
        return body["ok"]?.jsonPrimitive?.booleanOrNull ?: true
    }

    override suspend fun runScript(source: String): String? {
        val body = postJson("/v1/script/run", buildJsonObject {
            put("source", source)
        }) ?: return null
        return body["ok"]?.takeIf { it.jsonPrimitive.booleanOrNull == true }
            ?.let { body["value"]?.jsonPrimitive?.contentOrNull }
    }

    private suspend fun postJson(path: String, payload: JsonObject): JsonObject? {
        val url = if (token.isEmpty()) "$baseUrl$path" else "$baseUrl$path?token=${encode(token)}"
        val response = runCatching { post(url, payload.toString()).await() }.getOrNull() ?: return null
        if (!response.ok) return null
        val text = runCatching { response.text().await().toString() }.getOrNull() ?: return null
        return runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
    }

    private suspend fun putJson(path: String, payload: JsonObject): JsonObject? {
        val url = if (token.isEmpty()) "$baseUrl$path" else "$baseUrl$path?token=${encode(token)}"
        val response = runCatching { put(url, payload.toString()).await() }.getOrNull() ?: return null
        if (!response.ok) return null
        val text = runCatching { response.text().await().toString() }.getOrNull() ?: return null
        return runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
    }

    override suspend fun gitStatus(projectId: String): GitSnapshot? {
        val root = get("/v1/git/status", mapOf("project" to projectId)) ?: return null
        val branch = root["branch"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val entries = root["entries"]?.jsonArray.orEmpty().mapNotNull { element ->
            val obj = element.jsonObject
            val entryPath = obj["path"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            GitEntry(
                code = obj["code"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                path = entryPath,
                staged = obj["staged"]?.jsonPrimitive?.booleanOrNull ?: false,
                untracked = obj["untracked"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }
        val clean = root["clean"]?.jsonPrimitive?.booleanOrNull ?: entries.isEmpty()
        return GitSnapshot(branch = branch, clean = clean, entries = entries)
    }

    /** Paths and tokens are query values here; keep them from breaking the URL. */
    private fun encode(raw: String): String =
        raw.replace("%", "%25").replace("&", "%26").replace("=", "%3D")
            .replace("?", "%3F").replace("#", "%23").replace("+", "%2B").replace(" ", "%20")
            .replace("/", "%2F")
}

/** The DOM `fetch` calls, declared here so their shape does not depend on stdlib versions. */
private fun fetch(url: String): Promise<org.w3c.fetch.Response> = js("fetch(url)")

private fun post(url: String, body: String): Promise<org.w3c.fetch.Response> =
    js("fetch(url, {method: 'POST', headers: {'Content-Type': 'application/json'}, body: body})")

private fun put(url: String, body: String): Promise<org.w3c.fetch.Response> =
    js("fetch(url, {method: 'PUT', headers: {'Content-Type': 'application/json'}, body: body})")

/**
 * `await` for a DOM promise on wasm. kotlinx-coroutines ships no Promise bridge for this
 * target, and the DOM's own `.then` callback is the only completion signal there is.
 */
private suspend fun <T : JsAny?> Promise<T>.await(): T = suspendCancellableCoroutine { continuation ->
    val onFulfilled: (T) -> Unit = { value ->
        if (continuation.isActive) continuation.resume(value)
    }
    val onRejected: (JsAny?) -> Unit = { error ->
        if (continuation.isActive) {
            val throwable = (error as? JsException)?.let { it } ?: IllegalStateException(error.toString())
            continuation.resumeWithException(throwable as Throwable)
        }
    }
    attach(this, onFulfilled, onRejected)
}

private fun <T : JsAny?> attach(promise: Promise<T>, onFulfilled: (T) -> Unit, onRejected: (JsAny?) -> Unit): Unit =
    js("promise.then(onFulfilled, onRejected)")
