package com.cataiyst.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.cataiyst.app.core.PathCheck
import com.cataiyst.app.core.WorkspacePath
import java.io.File
import java.net.URL
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Where a markdown image may come from.
 *
 * The context is nullable because not every reader has a workspace behind it: a markdown bubble in
 * the chat has text but no document path, and a relative image there has no honest answer. Remote and
 * data URIs still work; a relative path falls back to its alt text.
 */
internal data class MarkdownImageContext(val workspace: Workspace, val documentPath: String)

/** What an image row can draw right now. */
internal sealed interface MarkdownImageState {
    data object Loading : MarkdownImageState
    data class Loaded(val bitmap: Bitmap) : MarkdownImageState
    data object Failed : MarkdownImageState
}

/**
 * A small process-wide cache, keyed by the resolved source rather than the markdown destination:
 * two documents linking the same `logo.png` should share the decode, and a remote URL should not be
 * downloaded again on every scroll pass.
 */
private object MarkdownImageCache {
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) = cache.put(key, bitmap)
}

/**
 * Loads one image off the main thread and remembers the outcome for as long as the destination and
 * its document stay the same.
 */
@Composable
internal fun rememberMarkdownImage(
    destination: String,
    context: MarkdownImageContext?,
): MarkdownImageState {
    val documentPath = context?.documentPath
    val root = context?.workspace?.root
    val resolved = remember(destination, documentPath, root) {
        resolveImage(destination, context)
    }
    val key = resolved?.key
    var state by remember(key) {
        mutableStateOf(
            if (key == null) {
                MarkdownImageState.Failed
            } else {
                MarkdownImageCache.get(key)?.let(MarkdownImageState::Loaded)
                    ?: MarkdownImageState.Loading
            },
        )
    }
    LaunchedEffect(key) {
        val source = resolved ?: return@LaunchedEffect
        val cacheKey = key ?: return@LaunchedEffect
        if (state is MarkdownImageState.Loaded) return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) { decode(source) }
        state = if (bitmap == null) {
            MarkdownImageState.Failed
        } else {
            MarkdownImageCache.put(cacheKey, bitmap)
            MarkdownImageState.Loaded(bitmap)
        }
    }
    return state
}

private sealed interface ImageSource {
    val key: String
}

private data class LocalImage(val file: File, val cacheKey: String) : ImageSource {
    override val key: String get() = cacheKey
}

private data class RemoteImage(val url: String) : ImageSource {
    override val key: String get() = url
}

private data class DataImage(val bytes: ByteArray) : ImageSource {
    override val key: String get() = "data:${bytes.size}:${bytes.contentHashCode()}"
}

private fun resolveImage(destination: String, context: MarkdownImageContext?): ImageSource? {
    val raw = destination.trim()
    if (raw.isEmpty()) return null

    if (raw.startsWith("data:", ignoreCase = true)) {
        val comma = raw.indexOf(',')
        if (comma < 0) return null
        val header = raw.substring(0, comma)
        if (!header.contains(";base64", ignoreCase = true)) return null
        val bytes = runCatching { Base64.getDecoder().decode(raw.substring(comma + 1)) }.getOrNull()
        return bytes?.takeIf { it.size in 1..MAX_BYTES }?.let(::DataImage)
    }

    if (raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)) {
        return RemoteImage(raw)
    }

    // Any other scheme is not a file in this workspace. `file:` is deliberately refused: a document
    // should not be able to name a path outside the project it lives in.
    if (SCHEME.matches(raw)) return null

    val workspace = context?.workspace ?: return null
    val clean = raw.substringBefore('#').substringBefore('?')
    val decoded = runCatching { Uri.decode(clean) }.getOrElse { clean }
    val relative = normalise(context.documentPath, decoded) ?: return null
    val checked = WorkspacePath.check(relative)
    if (checked !is PathCheck.Valid) return null

    val file = workspace.file(checked.path)
    if (!file.isFile) return null
    val rootFile = runCatching { workspace.root.canonicalFile }.getOrElse { workspace.root }
    val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return null
    if (canonical != rootFile &&
        !canonical.path.startsWith(rootFile.path + File.separator)
    ) {
        return null
    }
    if (canonical.length() !in 1..MAX_BYTES) return null
    return LocalImage(canonical, "${canonical.path}:${canonical.lastModified()}:${canonical.length()}")
}

/**
 * Resolves a markdown destination against the document's directory.
 *
 * `..` is handled here rather than left to the filesystem: a path that climbs past the workspace
 * root is refused, and one that climbs to the root and back down is normalised before the canonical
 * check sees it.
 */
private fun normalise(documentPath: String, destination: String): String? {
    // A leading slash means the workspace root, not the filesystem root; the latter is refused by
    // WorkspacePath/ the canonical check below.
    val rooted = destination.startsWith('/')
    val base = if (rooted) "" else documentPath.substringBeforeLast('/', "")
    val combined = if (base.isEmpty()) destination else "$base/$destination"
    val out = ArrayDeque<String>()
    combined.replace('\\', '/').split('/').forEach { segment ->
        when {
            segment.isEmpty() || segment == "." -> Unit
            segment == ".." -> if (out.isEmpty()) return null else out.removeLast()
            else -> out.addLast(segment)
        }
    }
    return out.joinToString("/").takeIf { it.isNotEmpty() }
}

private fun decode(source: ImageSource): Bitmap? = runCatching {
    val bytes = when (source) {
        is DataImage -> source.bytes
        is LocalImage -> source.file.readBytes().takeIf { it.size <= MAX_BYTES }
        is RemoteImage -> download(source.url)
    } ?: return null
    if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (bounds.outWidth / (sample * 2) >= MAX_WIDTH && bounds.outHeight / (sample * 2) >= 1) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}.getOrNull()

private fun download(url: String): ByteArray? = runCatching {
    val connection = URL(url).openConnection().apply {
        connectTimeout = 6_000
        readTimeout = 8_000
        setRequestProperty("User-Agent", "Cataiyst")
    }
    connection.getInputStream().use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > MAX_BYTES) return null
        }
        out.toByteArray()
    }
}.getOrNull()

private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

/** 12 MB is enough for a screenshot and small enough that a bad link cannot exhaust the heap. */
private const val MAX_BYTES = 12 * 1024 * 1024

/** Decoding at this width keeps a phone-sized viewport sharp without holding a 4000px bitmap. */
private const val MAX_WIDTH = 1600
