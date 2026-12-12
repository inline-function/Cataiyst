package com.cataiyst.app

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A file outside the workspace. It renders through the same reader as a workspace file, and only
 * offers the editing half when 设置 · 编辑器 allows writing outside the workspace.
 */
@Composable
internal fun ExternalTextTab(path: String, allowEdit: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val file = remember(path) { File(path) }
    var text by remember(path) { mutableStateOf<String?>(null) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var editing by remember(path) { mutableStateOf(false) }
    var draft by remember(path) { mutableStateOf("") }
    var notice by remember(path) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(path) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                require(file.length() <= 4 * 1024 * 1024) { "文件太大（超过 4MB）" }
                file.readText()
            }
        }
        loaded.onSuccess { text = it; draft = it }
            .onFailure { problem = it.message ?: "读不到这个文件" }
    }

    Box(Modifier.fillMaxSize()) {
        when {
            problem != null -> Text(
                problem!!,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(Ui.l),
            )
            text == null -> Text(
                "读取中…",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
            editing -> OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxSize().padding(start = Ui.s, end = Ui.s, bottom = Ui.l),
            )
            else -> ReaderSurface(
                viewOf(file.name),
                text.orEmpty(),
                Modifier.fillMaxSize(),
                file.parentFile?.let { MarkdownImageContext(Workspace(it), file.name) },
            )
        }

        Surface(
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurfaceVariant,
            shape = RoundedCornerShape(Ui.m),
            modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = Ui.l, vertical = Ui.s),
        ) {
            Row(Modifier.padding(horizontal = Ui.s, vertical = Ui.xs), verticalAlignment = Alignment.CenterVertically) {
                notice?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (allowEdit) {
                    TextButton(onClick = {
                        if (editing) {
                            val body = draft
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) { runCatching { file.writeText(body) } }
                                notice = saved.fold(onSuccess = { "已保存" }, onFailure = { "保存失败" })
                                if (saved.isSuccess) {
                                    text = body
                                    editing = false
                                }
                            }
                        } else {
                            editing = true
                        }
                    }) { Text(if (editing) "保存" else "编辑") }
                    if (editing) {
                        TextButton(onClick = { draft = text.orEmpty(); editing = false }) { Text("放弃") }
                    }
                } else {
                    Text("只读 · 非工作区", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Image, video and audio share one entry point; the kind decides which player is drawn. */
@Composable
internal fun MediaTab(file: File, kindId: String) {
    when (kindId) {
        BuiltInsKinds.IMAGE -> ImageFile(file)
        BuiltInsKinds.VIDEO -> VideoFile(file)
        BuiltInsKinds.AUDIO -> AudioFile(file)
        else -> Text("不认识的媒体类型", modifier = Modifier.padding(Ui.l))
    }
}

/* ---------------------------------------------------------------- image */

@Composable
private fun ImageFile(file: File) {
    val scheme = MaterialTheme.colorScheme
    val bitmap by produceState<android.graphics.Bitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() }
    }
    Column(
        Modifier.fillMaxSize().padding(Ui.m),
        verticalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Ui.xl))
                .background(
                    Brush.verticalGradient(
                        listOf(scheme.surfaceContainerHigh, scheme.surfaceContainerLowest, scheme.surface),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            val image = bitmap
            if (image == null) {
                Text("图片解码失败：${file.name}", color = scheme.onSurfaceVariant)
            } else {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = file.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(Ui.s),
                )
            }
        }
        MediaFooter(
            title = file.name,
            details = buildString {
                append("图片")
                bitmap?.let { append(" · ${it.width}×${it.height}") }
                append(" · ${formatSize(file.length())}")
            },
            accent = scheme.tertiary,
        )
    }
}

/* ---------------------------------------------------------------- audio */

@Composable
private fun AudioFile(file: File) {
    val scheme = MaterialTheme.colorScheme
    var player by remember(file.path) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(file.path) { mutableStateOf(false) }
    var prepared by remember(file.path) { mutableStateOf(false) }
    var durationMs by remember(file.path) { mutableIntStateOf(0) }
    var positionMs by remember(file.path) { mutableIntStateOf(0) }
    var error by remember(file.path) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.path) {
        val created = withContext(Dispatchers.IO) {
            runCatching {
                MediaPlayer().apply {
                    setDataSource(file.path)
                    setOnPreparedListener { mp ->
                        durationMs = mp.duration.coerceAtLeast(0)
                        prepared = true
                    }
                    setOnCompletionListener { playing = false; positionMs = durationMs }
                    setOnErrorListener { _, _, _ ->
                        error = "无法播放此音频"
                        playing = false
                        true
                    }
                    prepare()
                }
            }
        }
        created.onSuccess { player = it }.onFailure { error = "打不开这个音频：${it.message}" }
    }
    DisposableEffect(file.path) {
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }
    LaunchedEffect(playing) {
        while (playing) {
            positionMs = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
            delay(250)
        }
    }

    Column(
        Modifier.fillMaxSize().clipToBounds().padding(Ui.m),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        // A fixed card, not a disc scaled to whatever height is left: the chat drawer can take
        // half the tab, and a player that shrinks with it stops looking like a player.
        Surface(
            color = scheme.surfaceContainer,
            shape = RoundedCornerShape(Ui.xl),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(Ui.l),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ui.l),
            ) {
                Box(
                    Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    scheme.primaryContainer,
                                    scheme.primary.copy(alpha = 0.55f),
                                    scheme.surfaceContainerHigh,
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    MusicGlyph(modifier = Modifier.size(44.dp), tint = scheme.onPrimaryContainer)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Ui.xs)) {
                    Text(
                        file.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        error ?: "音频 · ${formatSize(file.length())}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (error == null) scheme.onSurfaceVariant else scheme.error,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Slider(
            value = positionMs.coerceIn(0, durationMs).toFloat(),
            onValueChange = { value ->
                positionMs = value.toInt()
                runCatching { player?.seekTo(positionMs) }
            },
            valueRange = 0f..(durationMs.coerceAtLeast(1)).toFloat(),
            enabled = prepared,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(clock(positionMs), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text(clock(durationMs), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = Ui.s),
            horizontalArrangement = Arrangement.spacedBy(Ui.l, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = {
                    runCatching {
                        player?.let { mp ->
                            mp.seekTo(0)
                            mp.pause()
                        }
                    }
                    playing = false
                    positionMs = 0
                },
                shape = CircleShape,
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurfaceVariant,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    StopGlyph(Modifier.size(22.dp), scheme.onSurfaceVariant)
                }
            }
            Surface(
                onClick = {
                    val mp = player ?: return@Surface
                    if (mp.isPlaying) {
                        mp.pause()
                        playing = false
                    } else {
                        mp.start()
                        playing = true
                    }
                },
                shape = CircleShape,
                color = scheme.primary,
                contentColor = scheme.onPrimary,
                modifier = Modifier.size(68.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (playing) {
                        PauseGlyph(Modifier.size(26.dp), scheme.onPrimary)
                    } else {
                        PlayGlyph(Modifier.size(28.dp), scheme.onPrimary)
                    }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- video */

@Composable
private fun VideoFile(file: File) {
    val scheme = MaterialTheme.colorScheme
    var videoView by remember(file.path) { mutableStateOf<VideoView?>(null) }
    var playing by remember(file.path) { mutableStateOf(false) }
    var prepared by remember(file.path) { mutableStateOf(false) }
    var durationMs by remember(file.path) { mutableIntStateOf(0) }
    var positionMs by remember(file.path) { mutableIntStateOf(0) }
    var error by remember(file.path) { mutableStateOf<String?>(null) }

    LaunchedEffect(playing) {
        while (playing) {
            positionMs = runCatching { videoView?.currentPosition ?: 0 }.getOrDefault(0)
            delay(300)
        }
    }
    DisposableEffect(file.path) {
        onDispose { runCatching { videoView?.stopPlayback() } }
    }

    Column(
        Modifier.fillMaxSize().padding(Ui.m),
        verticalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Ui.xl))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    VideoView(context).apply {
                        setVideoPath(file.path)
                        setOnPreparedListener { mp ->
                            durationMs = mp.duration.coerceAtLeast(0)
                            prepared = true
                        }
                        setOnCompletionListener {
                            playing = false
                            positionMs = durationMs
                        }
                        // Returning true keeps the platform from dropping its own grey
                        // "can't play this video" dialog on top of the tab.
                        setOnErrorListener { _, _, _ ->
                            error = "无法播放此视频"
                            playing = false
                            true
                        }
                        videoView = this
                    }
                },
                onRelease = { view -> runCatching { view.stopPlayback() } },
            )
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        MediaFooter(
            title = file.name,
            details = error ?: "视频 · ${formatSize(file.length())}",
            accent = scheme.primary,
        )
        Slider(
            value = positionMs.coerceIn(0, durationMs).toFloat(),
            onValueChange = { value ->
                positionMs = value.toInt()
                runCatching { videoView?.seekTo(positionMs) }
            },
            valueRange = 0f..(durationMs.coerceAtLeast(1)).toFloat(),
            enabled = prepared,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui.m),
        ) {
            Surface(
                onClick = {
                    val view = videoView ?: return@Surface
                    if (view.isPlaying) {
                        view.pause()
                        playing = false
                    } else {
                        view.start()
                        playing = true
                    }
                },
                shape = CircleShape,
                color = scheme.primary,
                contentColor = scheme.onPrimary,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (playing) PauseGlyph(Modifier.size(20.dp), scheme.onPrimary)
                    else PlayGlyph(Modifier.size(22.dp), scheme.onPrimary)
                }
            }
            Text(clock(positionMs), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text(clock(durationMs), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}

/** The caption under a still or a film: what it is, then how big it is. */
@Composable
private fun MediaFooter(title: String, details: String, accent: Color) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.m)).background(scheme.surfaceContainer).padding(Ui.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ui.s),
    ) {
        Box(Modifier.size(6.dp, 26.dp).clip(RoundedCornerShape(3.dp)).background(accent))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}

private fun clock(ms: Int): String {
    val total = (ms.coerceAtLeast(0)) / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

/* ---------------------------------------------------------------- glyphs */

/** Small hand-drawn control glyphs: text characters posing as icons were the thing to avoid. */
@Composable
private fun PlayGlyph(modifier: Modifier = Modifier, tint: Color) = Canvas(modifier) {
    val path = Path().apply {
        moveTo(size.width * 0.26f, size.height * 0.12f)
        lineTo(size.width * 0.86f, size.height * 0.5f)
        lineTo(size.width * 0.26f, size.height * 0.88f)
        close()
    }
    drawPath(path, tint)
}

@Composable
private fun PauseGlyph(modifier: Modifier = Modifier, tint: Color) = Canvas(modifier) {
    val bar = size.width * 0.22f
    drawRoundRect(
        color = tint,
        topLeft = Offset(size.width * 0.22f, size.height * 0.14f),
        size = androidx.compose.ui.geometry.Size(bar, size.height * 0.72f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(bar * 0.25f),
    )
    drawRoundRect(
        color = tint,
        topLeft = Offset(size.width * 0.56f, size.height * 0.14f),
        size = androidx.compose.ui.geometry.Size(bar, size.height * 0.72f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(bar * 0.25f),
    )
}

@Composable
private fun StopGlyph(modifier: Modifier = Modifier, tint: Color) = Canvas(modifier) {
    drawRoundRect(
        color = tint,
        topLeft = Offset(size.width * 0.22f, size.height * 0.22f),
        size = androidx.compose.ui.geometry.Size(size.width * 0.56f, size.height * 0.56f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.08f),
    )
}

@Composable
private fun MusicGlyph(modifier: Modifier = Modifier, tint: Color) = Canvas(modifier) {
    drawMusicNote(tint)
}

private fun DrawScope.drawMusicNote(tint: Color) {
    val headRadius = size.minDimension * 0.09f
    val stemX = size.width * 0.66f
    val stemTop = size.height * 0.18f
    val stemBottom = size.height * 0.74f
    drawCircle(tint, radius = headRadius, center = Offset(stemX - headRadius * 0.6f, stemBottom))
    drawLine(
        tint,
        start = Offset(stemX, stemTop),
        end = Offset(stemX, stemBottom),
        strokeWidth = size.minDimension * 0.045f,
    )
    val flag = Path().apply {
        moveTo(stemX, stemTop)
        quadraticBezierTo(size.width * 0.86f, size.height * 0.24f, size.width * 0.80f, size.height * 0.40f)
        lineTo(stemX, size.height * 0.34f)
        close()
    }
    drawPath(flag, tint)
    // A second, smaller head keeps the glyph from reading as a flag on a pole.
    drawCircle(tint, radius = headRadius * 0.75f, center = Offset(size.width * 0.40f, size.height * 0.64f))
    drawLine(
        tint,
        start = Offset(size.width * 0.40f, size.height * 0.64f),
        end = Offset(size.width * 0.40f, size.height * 0.30f),
        strokeWidth = size.minDimension * 0.035f,
    )
}

/* ---------------------------------------------------------------- web */

/**
 * A web page, rendered in-app.
 *
 * A WebView is a real child View and therefore draws above the shell's Compose chrome. The first
 * frames — constructor, first layout, first load — can hand it the whole window's bounds, which
 * covered the top bar and tab strip for a second or two. It is now created only after the tab has
 * been laid out once, and stays invisible until the page commits, so neither the chrome nor the
 * page's white first paint can show through.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WebTab(url: String) {
    val scheme = MaterialTheme.colorScheme
    var ready by remember(url) { mutableStateOf(false) }
    var created by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        withFrameNanos { }
        created = true
    }
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        if (created) AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    // Invisible, not merely dark: a view that draws at stale bounds covers the bar.
                    visibility = android.view.View.INVISIBLE
                    setBackgroundColor(scheme.surface.toArgb())
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = true
                    settings.allowFileAccessFromFileURLs = true
                    settings.allowUniversalAccessFromFileURLs = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                            ready = true
                            visibility = android.view.View.VISIBLE
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            ready = true
                            visibility = android.view.View.VISIBLE
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                            error: android.webkit.WebResourceError?,
                        ) {
                            ready = true
                            visibility = android.view.View.VISIBLE
                        }
                    }
                    loadUrl(url)
                }
            },
            onRelease = { view ->
                runCatching {
                    view.stopLoading()
                    view.destroy()
                }
            },
        )
        if (!ready) {
            Box(Modifier.fillMaxSize().background(scheme.surface), contentAlignment = Alignment.Center) {
                LoadingIndicator(color = scheme.primary)
            }
        }
    }
}

/** The text half of an address: fetched once, read like a file, no page execution. */
@Composable
internal fun UrlTextTab(url: String) {
    val scheme = MaterialTheme.colorScheme
    var text by remember(url) { mutableStateOf<String?>(null) }
    var problem by remember(url) { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 15_000
                connection.readTimeout = 20_000
                connection.instanceFollowRedirects = true
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) error("HTTP $code")
                    connection.inputStream.reader(Charsets.UTF_8).buffered().use { reader ->
                        val builder = StringBuilder()
                        val buffer = CharArray(8192)
                        while (builder.length < 2_000_000) {
                            val read = reader.read(buffer)
                            if (read < 0) break
                            builder.append(buffer, 0, read)
                        }
                        builder.toString()
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }
        loaded.onSuccess { text = it }.onFailure { problem = it.message ?: "抓取失败" }
    }
    Box(Modifier.fillMaxSize()) {
        when {
            problem != null -> Text(
                "抓取失败：${problem}",
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(Ui.l),
            )
            text == null -> Text("抓取中…", color = scheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Center))
            else -> ReaderSurface(FileView.Plain, text.orEmpty(), Modifier.fillMaxSize())
        }
    }
}

/** A workspace script run in the guest; the tab is the console, not an editor. */
@Composable
internal fun ConsoleTab(workspace: Workspace, relativePath: String) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lines = remember(relativePath) { mutableStateListOf<String>() }
    var running by remember(relativePath) { mutableStateOf(false) }
    var exit by remember(relativePath) { mutableStateOf<Int?>(null) }
    var runKey by remember(relativePath) { mutableIntStateOf(0) }

    LaunchedEffect(relativePath, runKey) {
        lines.clear()
        exit = null
        if (!LinuxConsole.ready(context)) {
            lines += "rootfs 还没解包：去 设置 → 运行环境 解一次包。"
            return@LaunchedEffect
        }
        running = true
        val script = if (relativePath.endsWith(".js") || relativePath.endsWith(".mjs")) {
            "node ${shellQuote(relativePath)}"
        } else {
            "bash ${shellQuote(relativePath)}"
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val builder = ProcessBuilder(LinuxConsole.oneShot(context, script, workspace.root))
                    .redirectErrorStream(true)
                LinuxConsole.guestEnv(context, builder.environment())
                val process = builder.start()
                process.inputStream.reader(Charsets.UTF_8).buffered().use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        // Same expected noise the terminal filters: the linker warning once per
                        // exec, and bash's no-tty complaint at start. A console that opens with
                        // them reads as broken.
                        val noisy = line.startsWith("WARNING: linker:") ||
                            line.contains("generated linker configuration") ||
                            line.contains("linkerconfig/ld.config.txt") ||
                            line.startsWith("bash: cannot set terminal process group") ||
                            line == "bash: no job control in this shell"
                        if (!noisy && line.isNotBlank()) {
                            withContext(Dispatchers.Main) {
                                if (lines.size < 4000) lines += line
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) { exit = process.waitFor() }
            }.onFailure { failure ->
                withContext(Dispatchers.Main) { lines += "启动失败：${failure.message}" }
            }
        }
        running = false
    }

    Column(Modifier.fillMaxSize().background(scheme.surface)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Ui.m, vertical = Ui.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when {
                    running -> "运行中…"
                    exit != null -> "退出码 $exit"
                    else -> "控制台"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (exit == 0) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { runKey++ }, enabled = !running) { Text("重跑") }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = Ui.m)) {
            items(lines) { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.onSurface,
                )
            }
        }
    }
}

/** Single-quote for the guest shell; a path is data, never syntax. */
private fun shellQuote(path: String): String = "'" + path.replace("'", "'\\''") + "'"

/** The three ids this file dispatches on, kept next to the dispatch. */
private object BuiltInsKinds {
    const val IMAGE = "image"
    const val VIDEO = "video"
    const val AUDIO = "audio"
}