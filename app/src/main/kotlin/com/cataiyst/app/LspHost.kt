package com.cataiyst.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cataiyst.editor.completion.CompletionEntry
import com.cataiyst.plugin.LspServer
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** One problem the language server reported for a file. Lines and characters are 0-based. */
internal data class Diagnostic(
    val line: Int,
    val start: Int,
    val end: Int,
    val severity: Int,
    val message: String,
)

/**
 * The first completion pays for Jedi importing and parsing the standard library; on this phone
 * that is around ten seconds. Later answers are a couple of seconds, so the budget shrinks once
 * the server has answered at least once.
 */
private const val COLD_TIMEOUT_MS = 20_000L
private const val WARM_TIMEOUT_MS = 6_000L

/**
 * A language server held open for one project.
 *
 * The process lives in the same proot as the terminal, so `python3 -m …` resolves against the
 * bundled prefix. Traffic is JSON-RPC with `Content-Length` framing on stdin/stdout — the LSP base
 * protocol, not a bespoke format. Diagnostics are kept as Compose state because the editor draws
 * them as squiggles while the file is open.
 */
internal class LspHost(
    private val context: android.content.Context,
    private val workspace: Workspace,
    private val server: LspServer,
) {
    enum class Status { Idle, Starting, Ready, Failed, Stopped }

    var status by mutableStateOf(Status.Idle)
        private set
    var lastError by mutableStateOf<String?>(null)
        private set
    var diagnostics by mutableStateOf<Map<String, List<Diagnostic>>>(emptyMap())
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val pending = ConcurrentHashMap<Int, kotlinx.coroutines.CompletableDeferred<JsonElement?>>()
    private val versions = ConcurrentHashMap<String, Int>()
    private val openDocs = ConcurrentHashMap<String, String>()
    private val sentOpen = ConcurrentHashMap.newKeySet<String>()
    private val changeJobs = ConcurrentHashMap<String, Job>()

    @Volatile private var process: Process? = null
    @Volatile private var writer: OutputStream? = null
    @Volatile private var nextId = 1
    /** The completion request the server may still be working on, so a newer one can cancel it. */
    @Volatile private var inFlight: Int? = null
    /** Jedi's first completion parses the standard library and can take ten seconds on a phone. */
    @Volatile private var warmed = false
    private var initializeId = -1
    private var initialized = false
    private var rootUri = ""

    fun start() {
        if (status == Status.Starting || status == Status.Ready) return
        status = Status.Starting
        rootUri = uriFor(GUEST_WORK)
        scope.launch {
            val started = try {
                val builder = LinuxConsole.serverBuilder(context, workspace.root, server.command, server.args)
                builder.start().also { android.util.Log.i("CataiystLsp", "started ${server.command}") }
            } catch (t: Throwable) {
                android.util.Log.e("CataiystLsp", "start failed: ${server.command}", t)
                null
            }
            if (started == null) {
                status = Status.Failed
                lastError = "语言服务器没有启动：${server.command}"
                return@launch
            }
            process = started
            writer = started.outputStream
            // stderr is not protocol traffic; keep it in the log where a failed import can be read.
            launch {
                runCatching {
                    started.errorStream.bufferedReader().forEachLine {
                        if (it.isNotBlank()) android.util.Log.w("CataiystLsp", it)
                    }
                }
            }
            // The reader has to be running before initialize awaits its response.
            launch { readLoop(started.inputStream) }
            requestInitialize()
        }
    }

    /** Called when a file is opened. The URI uses the guest path, which is what the server sees. */
    fun open(path: String, text: String) {
        val previous = openDocs.put(path, text)
        if (previous != null) {
            change(path, text)
            return
        }
        versions[path] = 1
        if (status == Status.Ready) sendOpen(path, text)
    }

    private fun sendOpen(path: String, text: String) {
        if (!sentOpen.add(path)) return
        notify(
            "textDocument/didOpen",
            buildJsonObject {
                putJsonObject("textDocument") {
                    put("uri", uriFor(path))
                    put("languageId", languageId(path))
                    put("version", versions[path] ?: 1)
                    put("text", text)
                }
            },
        )
    }

    /** Full-text sync with a short debounce: one didChange per pause, not per keystroke. */
    fun change(path: String, text: String) {
        val previous = openDocs.put(path, text)
        if (previous == null) return
        changeJobs[path]?.cancel()
        changeJobs[path] = scope.launch {
            delay(350)
            if (status != Status.Ready || path !in sentOpen) return@launch
            val version = (versions[path] ?: 1) + 1
            versions[path] = version
            notify(
                "textDocument/didChange",
                buildJsonObject {
                    putJsonObject("textDocument") {
                        put("uri", uriFor(path))
                        put("version", version)
                    }
                    putJsonArray("contentChanges") {
                        add(buildJsonObject { put("text", text) })
                    }
                },
            )
        }
    }

    fun close(path: String) {
        changeJobs.remove(path)?.cancel()
        if (openDocs.remove(path) == null) return
        versions.remove(path)
        if (sentOpen.remove(path) && status == Status.Ready) {
            notify(
                "textDocument/didClose",
                buildJsonObject { putJsonObject("textDocument") { put("uri", uriFor(path)) } },
            )
        }
        diagnostics = diagnostics - path
    }

    fun diagnosticsFor(path: String): List<Diagnostic> = diagnostics[path].orEmpty()

    /** True when this file's extension is one the declared language server speaks for. */
    fun supports(path: String): Boolean = languageId(path) != "plaintext"

    /**
     * One completion request against the running server.
     *
     * The editor restarts this coroutine on every caret move, so the short delay is the debounce:
     * only the pause after the last keystroke reaches the server. A slow or wedged server must not
     * keep the popup waiting forever, so a missing answer is simply "no suggestions".
     */
    suspend fun complete(path: String, line: Int, column: Int): List<CompletionEntry> {
        if (status != Status.Ready || path !in sentOpen || !supports(path)) return emptyList()
        delay(250)
        if (status != Status.Ready || path !in sentOpen) return emptyList()
        // The debounced didChange may still be waiting; the server has to see the text the caret
        // is in, not the one from before the last keystroke.
        flushChange(path)
        val id = synchronized(this) { nextId++ }
        synchronized(this) {
            inFlight?.let { previous ->
                notify("$/cancelRequest", buildJsonObject { put("id", previous) })
            }
            inFlight = id
        }
        val deferred = kotlinx.coroutines.CompletableDeferred<JsonElement?>()
        pending[id] = deferred
        send(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", id)
                put("method", "textDocument/completion")
                putJsonObject("params") {
                    putJsonObject("textDocument") { put("uri", uriFor(path)) }
                    putJsonObject("position") {
                        put("line", line)
                        put("character", column)
                    }
                }
            },
        )
        val budget = if (warmed) WARM_TIMEOUT_MS else COLD_TIMEOUT_MS
        val result = try {
            withTimeoutOrNull(budget) { deferred.await() }
        } catch (cancelled: kotlin.coroutines.cancellation.CancellationException) {
            notify("$/cancelRequest", buildJsonObject { put("id", id) })
            throw cancelled
        } finally {
            pending.remove(id)
            synchronized(this) { if (inFlight == id) inFlight = null }
        }
        if (deferred.isCompleted) warmed = true
        if (result == null) return emptyList()
        return completionEntries(result)
    }

    /** Sends the text the buffer has now, instead of waiting for the debounced didChange. */
    private fun flushChange(path: String) {
        val waiting = changeJobs.remove(path) ?: return
        waiting.cancel()
        val text = openDocs[path] ?: return
        if (path !in sentOpen) return
        val version = (versions[path] ?: 1) + 1
        versions[path] = version
        notify(
            "textDocument/didChange",
            buildJsonObject {
                putJsonObject("textDocument") {
                    put("uri", uriFor(path))
                    put("version", version)
                }
                putJsonArray("contentChanges") {
                    add(buildJsonObject { put("text", text) })
                }
            },
        )
    }

    private fun completionEntries(result: JsonElement): List<CompletionEntry> {
        val array = when (result) {
            is JsonArray -> result
            is JsonObject -> result["items"] as? JsonArray ?: return emptyList()
            else -> return emptyList()
        }
        return array.asSequence()
            .mapNotNull { element ->
                val item = element as? JsonObject ?: return@mapNotNull null
                val label = item["label"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val insert = item["insertText"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: label
                val detail = item["detail"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: completionKind(item["kind"]?.jsonPrimitive?.intOrNull)
                CompletionEntry(label = label, detail = detail, insertText = insert)
            }
            .distinctBy { it.label to it.insertText }
            .take(40)
            .toList()
    }

    /** LSP CompletionItemKind -> the one-line reason shown under a candidate. */
    private fun completionKind(kind: Int?): String = when (kind) {
        2, 3 -> "函数"
        4 -> "构造"
        5, 10 -> "属性"
        6 -> "变量"
        7 -> "类"
        9 -> "模块"
        13 -> "枚举"
        14 -> "关键字"
        21 -> "常量"
        else -> "语言服务"
    }

    fun close() {
        scope.cancel()
        runCatching { writer?.close() }
        runCatching { process?.destroyForcibly() }
        process = null
        writer = null
        status = Status.Stopped
    }

    private suspend fun requestInitialize() {
        initializeId = nextId++
        val id = initializeId
        val deferred = kotlinx.coroutines.CompletableDeferred<JsonElement?>()
        pending[id] = deferred
        send(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", id)
                put("method", "initialize")
                put("params", initializeParams())
            },
        )
        val result = runCatching { deferred.await() }.getOrNull()
        if (result == null || result is JsonNull) {
            status = Status.Failed
            lastError = "语言服务器没有响应 initialize"
            android.util.Log.e("CataiystLsp", "initialize timed out")
            return
        }
        initialized = true
        // Tell the server the handshake is complete, then replay every document already on screen.
        notify("initialized", buildJsonObject {})
        status = Status.Ready
        android.util.Log.i("CataiystLsp", "ready, replay ${openDocs.size} docs")
        openDocs.forEach { (path, text) -> sendOpen(path, text) }
    }

    private fun initializeParams(): JsonObject = buildJsonObject {
        put("processId", JsonNull)
        put("clientInfo", buildJsonObject { put("name", "Cataiyst") })
        put("rootUri", rootUri)
        put("rootPath", GUEST_WORK)
        putJsonObject("capabilities") {
            putJsonObject("textDocument") {
                putJsonObject("synchronization") {
                    put("dynamicRegistration", false)
                    put("didSave", false)
                }
                putJsonObject("publishDiagnostics") {
                    put("relatedInformation", false)
                }
                // The popup inserts plain text into the buffer, so no snippet syntax and no
                // server-side item resolution: what arrives is what gets inserted.
                putJsonObject("completion") {
                    putJsonObject("completionItem") {
                        put("snippetSupport", false)
                        put("documentationFormat", kotlinx.serialization.json.buildJsonArray {
                            add(JsonPrimitive("plaintext"))
                        })
                    }
                }
            }
            putJsonObject("workspace") {
                put("workspaceFolders", true)
            }
        }
        putJsonArray("workspaceFolders") {
            add(
                buildJsonObject {
                    put("uri", rootUri)
                    put("name", workspace.root.name)
                },
            )
        }
    }

    private fun readLoop(input: InputStream) {
        val stream = BufferedInputStream(input, 1 shl 16)
        try {
            while (true) {
                var length = -1
                while (true) {
                    val line = readHeaderLine(stream) ?: return
                    if (line.isEmpty()) break
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        length = line.substringAfter(':').trim().toIntOrNull() ?: -1
                    }
                }
                if (length <= 0) continue
                val body = ByteArray(length)
                var read = 0
                while (read < length) {
                    val n = stream.read(body, read, length - read)
                    if (n < 0) return
                    read += n
                }
                handle(body.decodeToString())
            }
        } finally {
            if (status == Status.Ready) status = Status.Stopped
        }
    }

    private fun handle(raw: String) {
        val message = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        val id = message["id"]?.jsonPrimitive?.intOrNull
        val method = message["method"]?.jsonPrimitive?.contentOrNull
        if (id != null && method == null) {
            pending.remove(id)?.complete(message["result"])
            return
        }
        when (method) {
            "textDocument/publishDiagnostics" -> publish(message["params"]?.jsonObject)
            "window/showMessage", "window/logMessage" -> {
                val text = message["params"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                if (!text.isNullOrBlank()) android.util.Log.i("CataiystLsp", text)
            }
        }
    }

    private fun publish(params: JsonObject?) {
        val uri = params?.get("uri")?.jsonPrimitive?.contentOrNull ?: return
        val path = pathOf(uri) ?: return
        val list = (params["diagnostics"] as? JsonArray).orEmpty().mapNotNull { element ->
            val d = element as? JsonObject ?: return@mapNotNull null
            val range = d["range"]?.jsonObject ?: return@mapNotNull null
            val start = range["start"]?.jsonObject ?: return@mapNotNull null
            val end = range["end"]?.jsonObject ?: return@mapNotNull null
            Diagnostic(
                line = start["line"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null,
                start = start["character"]?.jsonPrimitive?.intOrNull ?: 0,
                end = end["character"]?.jsonPrimitive?.intOrNull ?: 0,
                severity = d["severity"]?.jsonPrimitive?.intOrNull ?: 1,
                message = d["message"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }
        diagnostics = diagnostics + (path to list)
        android.util.Log.i("CataiystLsp", "diagnostics $path = ${list.size}")
    }

    private fun notify(method: String, params: JsonObject) {
        send(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("method", method)
                put("params", params)
            },
        )
    }

    @Synchronized
    private fun send(body: JsonObject) {
        val out = writer ?: return
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        runCatching {
            out.write("Content-Length: ${bytes.size}\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.write(bytes)
            out.flush()
        }.onFailure {
            lastError = it.message
            status = Status.Failed
        }
    }

    private fun readHeaderLine(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (bytes.size() == 0) null else bytes.toString("US-ASCII")
            if (b == '\n'.code) break
            if (b != '\r'.code) bytes.write(b)
        }
        return bytes.toString("US-ASCII")
    }

    private fun languageId(path: String): String = when (path.substringAfterLast('.', "")) {
        "py", "pyw" -> "python"
        else -> "plaintext"
    }

    /** A URI the guest can resolve: the server runs with GUEST_WORK as its root. */
    private fun uriFor(path: String): String {
        val guest = if (path.startsWith("/")) path else "$GUEST_WORK/$path"
        return "file://" + guest.split('/').joinToString("/") { segment ->
            if (segment.isEmpty()) "" else URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
    }

    /** Guest URI -> project-relative path. */
    private fun pathOf(uri: String): String? {
        val raw = uri.removePrefix("file://")
        val decoded = raw.split('/').joinToString("/") { segment ->
            if (segment.isEmpty()) "" else runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)
        }
        if (!decoded.startsWith(GUEST_WORK)) return null
        return decoded.removePrefix(GUEST_WORK).trimStart('/')
    }
}
