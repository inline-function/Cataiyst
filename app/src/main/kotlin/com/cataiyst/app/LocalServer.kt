package com.cataiyst.app

import android.content.Context
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.net.URLDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The local HTTP door to the IDE.
 *
 * It binds loopback only, so the route from a PC is `adb forward tcp:8737 tcp:8737`; there is no
 * network listener to find. Every call carries a bearer token, and every filesystem call is
 * resolved against one project root before it is answered. UI calls mutate [ShellController], the
 * same object the screen collects, so the server cannot drift from what the person sees.
 */
internal class LocalServer private constructor(
    private val app: Context,
    private val hub: AppHub,
    private val config: ServerConfig,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: ServerSocket? = null
    private var accept: Job? = null

    /** Outbound SSE rows. Buffered so a slow browser cannot stall a write handler. */
    val events = MutableSharedFlow<JsonObject>(extraBufferCapacity = 128)

    val running: Boolean get() = socket?.isClosed == false

    fun start(): Boolean {
        if (running) return true
        return try {
            val server = ServerSocket()
            server.reuseAddress = true
            server.bind(java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), config.port))
            socket = server
            accept = scope.launch { acceptLoop(server) }
            Log.i(TAG, "listening on 127.0.0.1:${config.port}")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "could not start: ${t.message}")
            socket = null
            false
        }
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
        accept?.cancel()
        accept = null
    }

    private suspend fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (t: Throwable) {
                break
            }
            scope.launch { serve(client) }
        }
    }

    // ------------------------------------------------------------------ transport

    private class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: String,
    ) {
        val client: String get() = headers["x-cataiyst-client"]?.takeIf { it.isNotBlank() } ?: "external"
    }

    private class HttpError(val status: Int, override val message: String) : Exception(message)

    private suspend fun serve(client: Socket) {
        try {
            client.soTimeout = 20_000
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            val request = readRequest(input) ?: return
            if (request.path == "/v1/events") {
                streamEvents(client, output, request)
                return
            }
            val response = try {
                route(request)
            } catch (e: HttpError) {
                jsonError(e.status, e.message)
            } catch (t: Throwable) {
                Log.w(TAG, "request failed: ${t.message}")
                jsonError(500, t.message ?: "internal error")
            }
            writeResponse(output, response.first, Json.encodeToString(JsonElement.serializer(), response.second))
        } catch (t: Throwable) {
            Log.d(TAG, "connection closed: ${t.message}")
        } finally {
            runCatching { client.close() }
        }
    }

    private fun readRequest(input: InputStream): Request? {
        val requestLine = readLine(input) ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val rawTarget = parts[1]
        val headers = LinkedHashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 16 * 1024 * 1024) ?: 0
        val body = if (length == 0) "" else String(readExactly(input, length), Charsets.UTF_8)
        val path = rawTarget.substringBefore('?')
        val query = rawTarget.substringAfter('?', "")
            .split('&')
            .filter { it.isNotEmpty() }
            .associate { pair ->
                val key = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
                val value = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
                key to value
            }
        return Request(method, path, query, headers, body)
    }

    private fun readLine(input: InputStream): String? {
        val bytes = ArrayList<Byte>()
        while (true) {
            val b = input.read()
            if (b < 0) return if (bytes.isEmpty()) null else String(bytes.toByteArray(), Charsets.UTF_8)
            if (b == '\n'.code) break
            if (b != '\r'.code) bytes += b.toByte()
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray {
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(buffer, read, length - read)
            if (n < 0) break
            read += n
        }
        return if (read == length) buffer else buffer.copyOf(read)
    }

    private fun writeResponse(output: OutputStream, status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 $status ${reason(status)}\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, PUT, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, X-Cataiyst-Client\r\n")
            append("Access-Control-Max-Age: 600\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(head.toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private suspend fun streamEvents(client: Socket, output: OutputStream, request: Request) {
        if (!authorized(request)) {
            writeResponse(output, 401, jsonError(401, "invalid token").second.toString())
            return
        }
        client.soTimeout = 0
        val head = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/event-stream; charset=utf-8\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, X-Cataiyst-Client\r\n")
            append("Connection: keep-alive\r\n\r\n")
        }
        output.write(head.toByteArray(Charsets.US_ASCII))
        output.flush()
        // One collector per client rather than re-subscribing on every event: a SharedFlow does
        // not replay, so a gap between reads would silently drop the event in it. A client that
        // disappears is normal, not fatal: the write fails, this collector stops, and the socket
        // is closed instead of the exception escaping into the server scope and killing the app.
        val pump = scope.launch {
            try {
                events.collect { event ->
                    synchronized(output) {
                        output.write(
                            "data: ${Json.encodeToString(JsonObject.serializer(), event)}\n\n"
                                .toByteArray(Charsets.UTF_8),
                        )
                        output.flush()
                    }
                }
            } catch (t: Throwable) {
                Log.d(TAG, "sse collector ended: ${t.message}")
            } finally {
                runCatching { client.close() }
            }
        }
        try {
            while (!client.isClosed) {
                delay(15_000)
                synchronized(output) {
                    output.write(": ping\n\n".toByteArray(Charsets.US_ASCII))
                    output.flush()
                }
            }
        } catch (t: Throwable) {
            Log.d(TAG, "sse closed: ${t.message}")
        } finally {
            pump.cancel()
        }
    }

    private fun publish(event: JsonObject) {
        events.tryEmit(event)
    }

    private fun publishUi(session: IdeSession) {
        publish(
            buildJsonObject {
                put("type", "ui.state")
                putJsonObject("state") { putShell(session) }
            },
        )
    }

    // ------------------------------------------------------------------ routing

    private fun route(request: Request): Pair<Int, JsonElement> {
        if (request.method == "OPTIONS") {
            return 200 to buildJsonObject { put("ok", true) }
        }
        if (request.path == "/v1/health") {
            return 200 to buildJsonObject {
                put("ok", true)
                put("app", "cataiyst")
                put("version", BuildConfig.VERSION_NAME)
            }
        }
        if (!authorized(request)) throw HttpError(401, "missing or invalid bearer token")

        val path = request.path
        return when {
            request.method == "GET" && path == "/v1/projects" -> 200 to projectsJson()

            request.method == "POST" && path == "/v1/project/create" -> 200 to createProject(request)

            request.method == "POST" && path == "/v1/project/delete" -> 200 to deleteProject(request)

            request.method == "GET" && path == "/v1/ui/state" -> 200 to shellJson(sessionOf(request, required = true)!!)

            request.method == "GET" && path == "/v1/files" -> 200 to listJson(request)

            request.method == "GET" && path == "/v1/file" -> 200 to readJson(request)

            request.method == "PUT" && path == "/v1/file" -> 200 to writeJson(request)

            request.method == "POST" && path == "/v1/file/create" -> 200 to createEntry(request)

            request.method == "POST" && path == "/v1/file/delete" -> 200 to deleteEntry(request)

            request.method == "POST" && path == "/v1/file/rename" -> 200 to renameEntry(request)

            request.method == "POST" && path == "/v1/ui/tab" -> 200 to openTab(request)

            request.method == "POST" && path == "/v1/ui/close-tab" -> 200 to closeTab(request)

            request.method == "POST" && path == "/v1/ui/activate" -> 200 to activateTab(request)

            request.method == "POST" && path == "/v1/ui/panel" -> 200 to showPanel(request)

            request.method == "POST" && path == "/v1/ui/files" -> 200 to showFiles(request)

            request.method == "POST" && path == "/v1/ui/search" -> 200 to showSearch(request)

            request.method == "POST" && path == "/v1/editor/open" -> 200 to openEditor(request)

            request.method == "GET" && path == "/v1/git/status" -> 200 to gitStatus(request)

            request.method == "POST" && path == "/v1/exec" -> 200 to exec(request)

            request.method == "POST" && path == "/v1/exec/shizuku" -> 200 to execShizuku(request)

            request.method == "POST" && path == "/v1/script/run" -> 200 to runScript(request)

            request.method == "POST" && path == "/v1/plugin/inspect" -> 200 to inspectPlugin(request)

            request.method == "POST" && path == "/v1/plugin/install" -> 200 to installPlugin(request)

            else -> throw HttpError(404, "no route: ${request.method} $path")
        }
    }

    private fun authorized(request: Request): Boolean {
        val supplied = request.headers["authorization"]?.removePrefix("Bearer ")?.trim()
            ?: request.headers["x-cataiyst-token"]
            ?: request.query["token"]
            ?: return false
        if (supplied.length != config.token.length) return false
        var diff = 0
        for (i in supplied.indices) diff = diff or (supplied[i].code xor config.token[i].code)
        return diff == 0
    }

    // ------------------------------------------------------------------ handlers

    private fun projectsJson(): JsonElement = buildJsonObject {
        putJsonArray("projects") {
            hub.projects().forEach { session ->
                add(
                    buildJsonObject {
                        put("id", session.id)
                        put("name", session.name)
                        put("root", session.workspace.root.absolutePath)
                        put("lastOpenedAt", session.profile.lastOpenedAt)
                    },
                )
            }
        }
    }

    private fun createProject(request: Request): JsonElement {
        val body = request.bodyObject()
        val name = body["name"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "name is required")
        if (name.length > 64) throw HttpError(400, "name is too long")
        val taken = hub.projects().map { it.profile.id }.toSet()
        val session = hub.create(name, taken)
            ?: throw HttpError(409, "could not create: name is blank or taken")
        return buildJsonObject {
            put("ok", true)
            put("id", session.id)
            put("name", session.name)
            put("root", session.workspace.root.absolutePath)
        }
    }

    private fun deleteProject(request: Request): JsonElement {
        val body = request.bodyObject()
        val id = body["id"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "id is required")
        hub.forget(id)
        return buildJsonObject { put("ok", true) }
    }

    private fun shellJson(session: IdeSession): JsonElement = buildJsonObject {
        put("project", session.id)
        putJsonObject("state") { putShell(session) }
    }

    private fun JsonObjectBuilder.putShell(session: IdeSession) {
        val state = session.shell.state.value
        put("panel", state.panel)
        put("filesOpen", state.filesOpen)
        put("panelOpen", state.panelOpen)
        // The search box moved into the files drawer; the key stays for older callers.
        put("searchOpen", state.filesOpen)
        put("active", state.active?.let {
            buildJsonObject { put("kind", it.kindId); put("target", it.target) }
        } ?: kotlinx.serialization.json.JsonNull)
        putJsonArray("tabs") {
            state.tabs.forEach { tab ->
                add(
                    buildJsonObject {
                        put("kind", tab.kindId)
                        put("target", tab.target)
                        put("label", tab.label)
                    },
                )
            }
        }
    }

    private fun listJson(request: Request): JsonElement {
        val session = sessionOf(request, required = true)!!
        val target = resolve(session, request.query["path"].orEmpty())
        if (!target.isDirectory) throw HttpError(400, "not a directory: ${request.query["path"]}")
        val entries = target.listFiles().orEmpty()
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
        return buildJsonObject {
            put("project", session.id)
            put("path", relative(session, target))
            putJsonArray("entries") {
                entries.forEach { file ->
                    add(
                        buildJsonObject {
                            put("name", file.name)
                            put("path", relative(session, file))
                            put("dir", file.isDirectory)
                            put("size", if (file.isFile) file.length() else 0L)
                            put("modified", file.lastModified())
                        },
                    )
                }
            }
        }
    }

    private fun readJson(request: Request): JsonElement {
        val session = sessionOf(request, required = true)!!
        val target = resolve(session, request.query["path"].orEmpty())
        if (!target.isFile) throw HttpError(404, "no such file")
        if (target.length() > MAX_TEXT) throw HttpError(413, "file is larger than 8 MB")
        return buildJsonObject {
            put("project", session.id)
            put("path", relative(session, target))
            put("size", target.length())
            put("text", target.readText())
        }
    }

    private fun writeJson(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val path = body["path"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "path is required")
        val text = body["text"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "text is required")
        if (text.length > MAX_TEXT) throw HttpError(413, "text is larger than 8 MB")
        val target = resolve(session, path)
        if (target.isDirectory) throw HttpError(400, "path is a directory")
        target.parentFile?.mkdirs()
        target.writeText(text)
        session.workspace.notifyWrite(relative(session, target), text)
        publish(fsEvent("fs.written", session.id, relative(session, target)))
        return buildJsonObject { put("ok", true); put("path", relative(session, target)); put("size", target.length()) }
    }

    private fun createEntry(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val path = body["path"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "path is required")
        val dir = body["dir"]?.jsonPrimitive?.booleanOrNull ?: false
        val target = resolve(session, path)
        if (target.exists()) throw HttpError(409, "already exists")
        target.parentFile?.mkdirs()
        val ok = if (dir) target.mkdirs() else target.createNewFile()
        if (!ok) throw HttpError(500, "could not create")
        publish(fsEvent(if (dir) "fs.mkdir" else "fs.created", session.id, relative(session, target)))
        return buildJsonObject { put("ok", true); put("path", relative(session, target)) }
    }

    private fun deleteEntry(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val path = body["path"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "path is required")
        val target = resolve(session, path)
        if (target == session.workspace.root) throw HttpError(400, "cannot delete the project root")
        if (!target.exists()) throw HttpError(404, "no such path")
        val gone = if (target.isDirectory) target.deleteRecursively() else target.delete()
        if (!gone) throw HttpError(500, "delete failed")
        publish(fsEvent("fs.deleted", session.id, relative(session, target)))
        return buildJsonObject { put("ok", true) }
    }

    private fun renameEntry(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val path = body["path"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "path is required")
        val name = body["name"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "name is required")
        if (name.contains('/') || name.contains('\\') || name == ".." || name.isBlank()) {
            throw HttpError(400, "invalid name")
        }
        val target = resolve(session, path)
        if (target == session.workspace.root) throw HttpError(400, "cannot rename the project root")
        val to = File(target.parentFile, name)
        if (to.exists()) throw HttpError(409, "already exists")
        if (!target.renameTo(to)) throw HttpError(500, "rename failed")
        publish(fsEvent("fs.renamed", session.id, relative(session, to)))
        return buildJsonObject { put("ok", true); put("path", relative(session, to)) }
    }

    private fun openTab(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val kind = body["kind"]?.jsonPrimitive?.contentOrNull ?: com.cataiyst.plugin.BuiltIns.EDITOR
        val target = body["target"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "target is required")
        val label = body["label"]?.jsonPrimitive?.contentOrNull ?: ShellTab.shortPath(target)
        session.shell.openTab(kind, target, label, RemoteOrigin(request.client, target))
        publishUi(session)
        return shellJson(session)
    }

    private fun closeTab(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val kind = body["kind"]?.jsonPrimitive?.contentOrNull ?: com.cataiyst.plugin.BuiltIns.EDITOR
        val target = body["target"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "target is required")
        session.shell.closeTab(kind, target)
        publishUi(session)
        return shellJson(session)
    }

    private fun activateTab(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val kind = body["kind"]?.jsonPrimitive?.contentOrNull ?: com.cataiyst.plugin.BuiltIns.EDITOR
        val target = body["target"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "target is required")
        session.shell.activate(kind, target)
        session.shell.noteRemote(request.client, target)
        publishUi(session)
        return shellJson(session)
    }

    private fun showPanel(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val panel = body["panel"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "panel is required")
        val open = body["open"]?.jsonPrimitive?.booleanOrNull ?: true
        if (open) session.shell.showPanel(panel) else session.shell.setPanelOpen(false)
        session.shell.noteRemote(request.client, panel)
        publishUi(session)
        return shellJson(session)
    }

    private fun showFiles(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val open = body["open"]?.jsonPrimitive?.booleanOrNull ?: true
        session.shell.setFiles(open)
        session.shell.noteRemote(request.client, "files")
        publishUi(session)
        return shellJson(session)
    }

    private fun showSearch(request: Request): JsonElement {
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val open = body["open"]?.jsonPrimitive?.booleanOrNull ?: true
        session.shell.setSearch(open)
        session.shell.noteRemote(request.client, "search")
        publishUi(session)
        return shellJson(session)
    }

    private fun openEditor(request: Request): JsonElement {        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val path = body["path"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "path is required")
        val target = resolve(session, path)
        if (!target.isFile) throw HttpError(404, "no such file")
        if (target.length() > MAX_TEXT) throw HttpError(413, "file is larger than 8 MB")
        val rel = relative(session, target)
        session.shell.openTab(com.cataiyst.plugin.BuiltIns.EDITOR, rel, ShellTab.shortPath(rel), RemoteOrigin(request.client, rel))
        publishUi(session)
        return buildJsonObject {
            put("project", session.id)
            put("path", rel)
            put("text", target.readText())
            putJsonObject("state") { putShell(session) }
        }
    }

    private fun gitStatus(request: Request): JsonElement {
        val session = sessionOf(request, required = true)!!
        val stage = kotlinx.coroutines.runBlocking { ExecBridge.status(app, session) }
        return buildJsonObject {
            put("project", session.id)
            put("branch", stage.branch)
            put("clean", stage.entries.isEmpty())
            putJsonArray("entries") {
                stage.entries.forEach { entry ->
                    add(
                        buildJsonObject {
                            put("code", entry.code)
                            put("path", entry.path)
                            put("staged", entry.staged)
                            put("untracked", entry.untracked)
                        },
                    )
                }
            }
        }
    }

    private fun exec(request: Request): JsonElement {
        if (!config.allowExec) throw HttpError(403, "exec is disabled in Cataiyst settings")
        val body = request.bodyObject()
        val session = sessionOfValue(body["project"]?.jsonPrimitive?.contentOrNull, required = true)!!
        val command = body["command"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "command is required")
        val secs = body["secs"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 120) ?: 30
        val probe = kotlinx.coroutines.runBlocking {
            GuestExec.run(app, "http:${request.client}", session.workspace.root, command, secs)
        }
        publish(
            buildJsonObject {
                put("type", "exec.finished")
                put("project", session.id)
                put("caller", request.client)
                put("exit", probe.exit ?: -1)
            },
        )
        return buildJsonObject {
            put("project", session.id)
            put("exit", probe.exit)
            put("output", probe.output)
            put("ms", probe.ms)
            put("stopped", probe.stopped)
        }
    }

    private fun execShizuku(request: Request): JsonElement {
        if (!config.allowExec) throw HttpError(403, "exec is disabled in Cataiyst settings")
        val body = request.bodyObject()
        val command = body["command"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "command is required")
        val secs = body["secs"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 120) ?: 30
        val probe = kotlinx.coroutines.runBlocking { ShizukuExec.run(command, secs) }
        return buildJsonObject {
            put("backend", probe.label)
            put("exit", probe.exit)
            put("output", probe.output)
            put("ms", probe.ms)
        }
    }

    private fun runScript(request: Request): JsonElement {
        val body = request.bodyObject()
        val source = body["source"]?.jsonPrimitive?.contentOrNull ?: throw HttpError(400, "source is required")
        if (source.length > MAX_SCRIPT) throw HttpError(413, "script is larger than 256 KB")
        val bindings = body["bindings"]?.jsonObject?.toBindings()
            ?: throw HttpError(400, "bindings must be an object")
        val result = ScriptHost().run(source, bindings)
        return buildJsonObject {
            put("ok", result.ok)
            put("value", result.value)
            put("error", result.error?.let { JsonPrimitive(it) } ?: JsonNull)
        }
    }

    private fun JsonObject.toBindings(): Map<String, Any?> = buildMap {
        for ((key, value) in entries) {
            val safe = when (value) {
                is JsonPrimitive -> when {
                    value.isString -> value.content
                    value.booleanOrNull != null -> value.booleanOrNull
                    else -> value.contentOrNull
                }
                is JsonArray, is JsonObject -> value.toString()
                else -> return@buildMap
            }
            put(key, safe)
        }
    }

    private fun inspectPlugin(request: Request): JsonElement {
        val zip = pluginZip(request)
        return when (val result = PluginInstaller.inspect(zip)) {
            is com.cataiyst.plugin.ManifestResult.Accepted -> buildJsonObject {
                put("ok", true)
                put("id", result.manifest.id)
                put("version", result.manifest.version)
                put("api", result.manifest.api)
                putJsonArray("permissions") { result.manifest.permissions.forEach { add(JsonPrimitive(it)) } }
                put("tabs", result.manifest.contributes.tabs.size)
                put("panels", result.manifest.contributes.panels.size)
                put("languages", result.manifest.contributes.languages.size)
            }
            is com.cataiyst.plugin.ManifestResult.Rejected -> jsonError(400, result.reason).second
        }
    }

    private fun installPlugin(request: Request): JsonElement {
        val zip = pluginZip(request)
        val root = java.io.File(app.filesDir, "plugins")
        return when (val result = PluginInstaller.install(zip, root)) {
            is PluginInstaller.Result.Ok -> {
                PluginHost.reload(app)
                buildJsonObject {
                    put("ok", true)
                    put("id", result.installed.id)
                    put("dir", result.installed.dir.absolutePath)
                    put("tabs", result.installed.tabs)
                    put("panels", result.installed.panels)
                }
            }
            is PluginInstaller.Result.Failed -> jsonError(400, result.reason).second
        }
    }

    /** Decodes a plugin zip the caller handed over as base64, into a temp file it owns. */
    private fun pluginZip(request: Request): File {
        val base64 = request.bodyObject()["zip"]?.jsonPrimitive?.contentOrNull
            ?: throw HttpError(400, "zip (base64) is required")
        val bytes = runCatching { Base64.getDecoder().decode(base64) }
            .getOrNull() ?: throw HttpError(400, "zip is not valid base64")
        if (bytes.size > MAX_PLUGIN_ZIP) throw HttpError(413, "zip is larger than 32 MB")
        val file = java.io.File(java.io.File(app.cacheDir, "plugin-install"), "install-${System.nanoTime()}.zip")
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return file
    }

    // ------------------------------------------------------------------ helpers

    private fun sessionOf(request: Request, required: Boolean): IdeSession? {
        val id = request.query["project"]
        if (id.isNullOrBlank()) {
            if (required) throw HttpError(400, "project is required")
            return null
        }
        return hub.project(id) ?: throw HttpError(404, "no such project: $id")
    }

    private fun sessionOfValue(id: String?, required: Boolean): IdeSession? {
        if (id.isNullOrBlank()) {
            if (required) throw HttpError(400, "project is required")
            return null
        }
        return hub.project(id) ?: throw HttpError(404, "no such project: $id")
    }

    private fun resolve(session: IdeSession, path: String): File {
        val root = session.workspace.root.canonicalFile
        val target = when {
            path.isEmpty() -> root
            path.startsWith("/") || Regex("^[A-Za-z]:[\\\\/]").containsMatchIn(path) -> {
                if (!config.allowOutsideWorkspace) throw HttpError(403, "outside the workspace is disabled")
                File(path).canonicalFile
            }
            else -> File(root, path).canonicalFile
        }
        val inside = target == root || target.path.startsWith(root.path + File.separator)
        if (!inside && !config.allowOutsideWorkspace) throw HttpError(403, "path escapes the workspace")
        return target
    }

    private fun relative(session: IdeSession, file: File): String {
        val root = session.workspace.root.canonicalFile
        val canonical = file.canonicalFile
        return if (canonical == root) "" else canonical.path.removePrefix(root.path).removePrefix(File.separator).replace('\\', '/')
    }

    private fun fsEvent(type: String, project: String, path: String): JsonObject = buildJsonObject {
        put("type", type)
        put("project", project)
        put("path", path)
        put("at", System.currentTimeMillis())
    }

    private fun Request.bodyObject(): JsonObject {
        if (body.isBlank()) throw HttpError(400, "body is required")
        return runCatching { Json.parseToJsonElement(body).jsonObject }
            .getOrElse { throw HttpError(400, "body is not a JSON object") }
    }

    private fun jsonError(status: Int, message: String): Pair<Int, JsonElement> =
        status to buildJsonObject {
            put("error", message)
            put("status", status)
        }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        else -> "Internal Server Error"
    }

    /** The bridge from a raw file write back into the open editor buffer. */
    private object ExecBridge {
        suspend fun status(app: Context, session: IdeSession): GitService.Snapshot =
            GitService(app, session.workspace.root).snapshot()
    }

    companion object {
        private const val TAG = "CataiystServer"
        private const val MAX_TEXT = 8 * 1024 * 1024
        private const val MAX_SCRIPT = 256 * 1024
        private const val MAX_PLUGIN_ZIP = 32 * 1024 * 1024

        @Volatile
        private var instance: LocalServer? = null

        fun get(context: Context): LocalServer {
            val app = context.applicationContext
            return instance ?: synchronized(this) {
                instance ?: LocalServer(app, AppHub.get(app), ServerConfig.get(app)).also { instance = it }
            }
        }
    }
}
