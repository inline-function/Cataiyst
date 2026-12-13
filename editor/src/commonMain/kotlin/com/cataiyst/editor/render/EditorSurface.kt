package com.cataiyst.editor.render

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cataiyst.editor.EditorStyle
import com.cataiyst.editor.completion.CompletionContext
import com.cataiyst.editor.completion.CompletionEntry
import com.cataiyst.editor.completion.CompletionSession
import com.cataiyst.editor.completion.CompletionSource
import com.cataiyst.editor.highlight.Chip
import com.cataiyst.editor.highlight.Icon
import com.cataiyst.editor.highlight.InlineGlyph
import com.cataiyst.editor.highlight.SpanSource
import com.cataiyst.editor.highlight.Squiggle
import com.cataiyst.editor.layout.RowLayout
import com.cataiyst.editor.layout.RowLayoutCache
import com.cataiyst.editor.layout.RowMetrics
import com.cataiyst.editor.model.DocumentRange
import com.cataiyst.editor.model.EditorDocument
import com.cataiyst.editor.state.EditSource
import com.cataiyst.editor.state.EditorController
import com.cataiyst.editor.structure.BlockSource
import com.cataiyst.editor.structure.FoldRegion
import com.cataiyst.editor.ui.CompletionPopup
import com.cataiyst.editor.ui.EditorAction
import com.cataiyst.editor.ui.EditorMenuRequest
import com.cataiyst.editor.ui.SelectionToolbar
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The editor surface: the kernel owns the document view, and the only thing borrowed from
 * Compose's text field is the connection to the input method.
 *
 * That is a deliberate split. Rendering is per-row and virtualised, which is what makes a
 * five-thousand-line file affordable and what lets a row carry a suggestion or a fold marker
 * that is not in the buffer. The hidden field holds exactly one line — the caret's — because
 * an input method composes inside a line anyway, and giving it the whole document would lay
 * the document out a second time behind my back.
 *
 * Four layers go over one grid of rows, in this order: selection, plates, text, rules. A plate is
 * a background and belongs under the glyphs; a rule is a shape the engine cannot make room for and
 * belongs over them. Get that order wrong and a checkbox eats its own label.
 */
@Composable
fun EditorSurface(
    controller: EditorController,
    style: EditorStyle,
    modifier: Modifier = Modifier,
    spanSource: SpanSource = SpanSource.None,
    completionSource: CompletionSource = CompletionSource.None,
    blockSource: BlockSource = BlockSource.None,
    selectionActions: List<EditorAction> = emptyList(),
    onLongPress: ((Offset) -> Unit)? = null,
    /** Entries for the long-press menu. Empty means the host has nothing to offer. */
    onMenuRequest: (EditorMenuRequest) -> List<EditorAction> = { emptyList() },
    /** Called when a long press produced no entries, so the page can say so. */
    onMenuUnavailable: () -> Unit = {},
    onAction: ((com.cataiyst.editor.action.EditorAction) -> Boolean)? = null,
    /** Plugin key lookup, consulted only after the built-in map declines the key. */
    commandForKey: (androidx.compose.ui.input.key.KeyEvent) -> String? = { null },
    /** App-level configurable shortcuts, consulted before the fixed navigation map. */
    onShortcut: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { false },
    /**
     * A single character typed through the IME while a sticky modifier is active. Returning true
     * means the character was a shortcut and must not reach the buffer.
     */
    onImeShortcut: (Char) -> Boolean = { false },
    onActivate: (id: String, range: DocumentRange) -> Unit = { _, _ -> },
    /** False while another field on the page owns the keyboard - the find bar, for instance. The
     * hidden field below is the editor's only IME client; leaving it composed while a second field
     * asks for focus is what made Android keep feeding keystrokes to the document.
     */
    acceptsInput: Boolean = true,
    /** Spring the caret to its target (overshoot and settle) instead of a plain tween. */
    elasticCaret: Boolean = false,
    /**
     * Hoisted so a page that swaps this surface for a reader and back keeps the size the reader
     * chose. Defaults to a saveable state for callers that only ever show one surface.
     */
    zoomState: MutableState<Float> = rememberSaveable { mutableStateOf(1f) },
    /**
     * Hoisted for the same reason as [zoomState]: scroll position is page state, not surface state,
     * and a mode switch must not send the editor back to line one.
     */
    vertical: EditorVScroll = remember { EditorVScroll() },
) {
    val measurer = rememberTextMeasurer()
    val cache = remember { RowLayoutCache() }
    val density = LocalDensity.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val zoom = zoomState.value
    val shown = style.zoomedBy(zoom)
    val textStyle = shown.textStyle
    val document = controller.document
    val revision = document.revision
    // Each line asks for its own scale. A heading is taller than a paragraph, and making every row
    // pay for the tallest heading pushed the gutter numbers away from the lines they numbered.
    val rowScales = remember(revision, spanSource) {
        FloatArray(document.lineCount) { spanSource.lineScale(it, document.lineText(it)) }
    }
    // The base height is still useful as a fallback (a folded caret row, a layer with no line), but
    // the geometry below uses the row's own height.
    val lineHeight = with(density) { shown.lineHeight.toPx() }
    val rowHeights = remember(rowScales, shown, density) {
        with(density) { FloatArray(rowScales.size) { (shown.lineHeight * rowScales[it]).toPx() } }
    }
    val caretLine = controller.caretLine

    // Only a scaled row gets the larger number; ordinary rows keep the original gutter size and
    // position. The large number is also nudged up a little so it reads against the heading's
    // taller stroke instead of the baseline alone.
    val numberStyle = textStyle.copy(
        color = shown.gutterColor,
        fontSize = (11f * shown.fontSize.value / style.fontSize.value).sp,
    )
    val largeNumberStyle = numberStyle.copy(
        fontSize = (13f * shown.fontSize.value / style.fontSize.value).sp,
    )
    // Centre the number's line box in the row. A baseline offset is correct in points but the
    // number's line-height does not scale with the text zoom in the same way, so it drifted as
    // soon as the editor was enlarged. Two boxes of the same height have no drift to accumulate.
    val numberHeight = remember(measurer, numberStyle) {
        measurer.measure("0", numberStyle).size.height.toFloat()
    }
    val largeNumberHeight = remember(measurer, largeNumberStyle) {
        measurer.measure("0", largeNumberStyle).size.height.toFloat()
    }
    val numberWidth = remember(measurer, largeNumberStyle, document.lineCount) {
        measurer.measure(document.lineCount.toString(), largeNumberStyle).size.width.toFloat()
    }
    // Five dp of window, the chip's cell, five dp, the numbers, and then three dp, the rule, three
    // dp before the text. The cell scales with the text because the chip is a mark on a row; the
    // margins do not because they are promises about the lane.
    val numberColumnLeft = with(density) { (GutterMargin + GlyphCell * zoom + NumberGap).toPx() }
    // The lane is exactly what its contents need, and nothing more. A floor is what used to leave a
    // wide blank to the right of the numbers whenever the text was small, and a lane that refused to
    // grow is what used to draw the numbers over the chip whenever it was large: the cell scales and
    // the numbers scale, so the lane has to scale with them.
    val gutterWidth = numberColumnLeft + numberWidth +
        with(density) { (RuleGap * 2 + RuleWidth).toPx() }

    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val horizontal = rememberScrollState()
    val focus = remember { FocusRequester() }
    // While another field owns the keyboard there is no hidden field to focus; asking anyway
    // would throw from a FocusRequester that is not attached.
    val requestInput: () -> Unit = {
        if (acceptsInput) {
            focus.requestFocus()
            keyboard?.show()
        }
    }

    // Which lines own a region comes from the text, so it is rebuilt with it. Which of them are
    // collapsed comes from the reader, so it changes on nothing else.
    val regions = remember(revision, blockSource) {
        blockSource.regionsOf(document.lineCount) { document.lineText(it) }
    }
    val folds = controller.folds
    val metrics = remember(revision, rowHeights, regions, folds) {
        RowMetrics.of(document.lineCount, { rowHeights[it] }, hideLines(document.lineCount, regions, folds))
    }
    // The ceiling the offset may reach; the child itself stays viewport-sized.
    LaunchedEffect(metrics.totalHeight, viewport.height) {
        vertical.updateMax(metrics.totalHeight.roundToInt() - viewport.height)
    }

    var channel by remember { mutableStateOf(TextFieldValue("")) }
    var channelLine by remember { mutableStateOf(-1) }

    // The channel is reseeded only when it no longer agrees with the document, which is how an
    // edit that came from the channel itself stays invisible to it.
    LaunchedEffect(caretLine, revision) {
        val text = document.lineText(caretLine)
        if (channelLine != caretLine || channel.text != text) {
            channel = TextFieldValue(
                text = text,
                selection = TextRange(controller.caretColumn.coerceIn(0, text.length)),
                composition = controller.composition.lineLocalised(document.startOf(caretLine), text.length),
            )
            channelLine = caretLine
        }
    }

    // Double tap enters a selection mode where the next drag extends the selection directly; the
    // long press is reserved for the menu, never for starting a selection.
    var selectionMode by remember { mutableStateOf(false) }
    var contextMenu by remember { mutableStateOf<SurfaceMenu?>(null) }
    var longPressUsed by remember { mutableStateOf(false) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var completion by remember { mutableStateOf<CompletionSession?>(null) }
    // Accepting an entry leaves the completed word under the caret, and a provider that keys off
    // the word would hand that same word straight back. The popup stays away for that word and
    // returns the moment the word itself changes.
    var acceptedWord by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(controller.caret, revision, completionSource) {
        val context = contextAt(controller, document, completionSource.acceptsEmptyPrefix())
        if (context == null) {
            acceptedWord = null
            completion = null
        } else {
            completion = when {
                completionSource === CompletionSource.None || keyOf(context) == acceptedWord -> null
                else -> CompletionSession(context, completionSource.completions(context))
                    .takeIf { it.entries.isNotEmpty() }
            }
        }
    }

    // One accept path for the tap and the Tab key: both replace the range that came with the
    // request, never a range derived from a caret that may have moved since.
    fun accept(session: CompletionSession, entry: CompletionEntry) {
        controller.replace(session.context.prefixRange, entry.insertText, EditSource.User)
        acceptedWord = contextAt(controller, document)?.let(::keyOf)
        completion = null
    }

    val firstVisible = metrics.lineAt(vertical.value.toFloat())
    val lastVisible = metrics.lastVisibleAt(firstVisible, viewport.height)
    val firstSlot = metrics.slotOf(firstVisible).coerceAtLeast(0)
    val lastSlot = max(firstSlot, metrics.slotOf(lastVisible))
    cache.retainAround((firstVisible + lastVisible) / 2, 96)

    val visible = remember(firstSlot, lastSlot, revision, shown, metrics, spanSource, rowScales) {
        val map = HashMap<Int, RowLayout>()
        for (slot in firstSlot..lastSlot) {
            val line = metrics.visible[slot]
            val style = shown.textStyleAt(rowScales[line])
            map[line] = layoutOf(cache, controller, document, line, style, measurer, spanSource)
        }
        map
    }

    val caretLayout = visible[caretLine]
        ?: layoutOf(cache, controller, document, caretLine, shown.textStyleAt(rowScales[caretLine]), measurer, spanSource)
    val caretVisual = caretLayout.offsets.visualOf(controller.caret)
    val caretX = caretLayout.geometry.caretX(caretVisual)
    // Animated as a distance rather than as a line number: across a fold the two are no longer in
    // proportion, and a caret interpolated by rows stops in the gap where the hidden text used to be.
    val caretTop = metrics.yOf(caretLine)

    // One pass over the laid-out rows feeds both the tint under the text and the anchor the menu
    // floats from, so the two can never be given different answers about where the selection is.
    val spans = remember(visible, controller.selection, shown) { selectionSpans(controller, visible) }
    val selectionBox = spans.box(metrics)

    // One point, not two independent axis animations: when the caret moves from the start of one
    // line to the end of the previous one, separate springs let the vertical axis arrive first and
    // the caret appears to slide along the wrong line before finding the target column.
    val caretAnim = remember { Animatable(Offset(caretX, caretTop), Offset.VectorConverter) }
    // Typing moves the caret by a cell or two. A spring started from rest spends its first frames
    // accelerating, which reads as a pause before the caret follows the key; small moves snap and
    // only real jumps (tap elsewhere, find, page move) get the elastic motion.
    val snapX = with(density) { 14.dp.toPx() }
    val snapY = lineHeight * 1.2f
    LaunchedEffect(caretX, caretTop) {
        val target = Offset(caretX, caretTop)
        val current = caretAnim.value
        val small = abs(target.x - current.x) <= snapX && abs(target.y - current.y) <= snapY
        if (!elasticCaret || small) {
            caretAnim.snapTo(target)
        } else {
            caretAnim.animateTo(target, Motion.elasticCaret)
        }
    }

    var caretOn by remember { mutableStateOf(true) }
    LaunchedEffect(controller.caret, channel) {
        caretOn = true
        delay(BLINK_MS)
        while (true) {
            caretOn = false
            delay(BLINK_MS)
            caretOn = true
            delay(BLINK_MS)
        }
    }

    val caretHeight = metrics.heightOf(caretLine).takeIf { it > 0f } ?: lineHeight
    LaunchedEffect(caretTop, caretX, viewport, caretHeight) {
        scrollCaretIntoView(caretTop, caretX, caretHeight, gutterWidth, viewport, vertical, horizontal)
    }

    // Gesture callbacks outlive the composition they were installed in, so they read the
    // geometry through a holder refreshed on every pass instead of capturing a stale one.
    val hit = remember { arrayOfNulls<(Offset) -> Int?>(1) }
    val wordAt = remember { arrayOfNulls<(Int) -> DocumentRange?>(1) }
    val press = remember { arrayOfNulls<(Offset) -> Unit>(1) }
    hit[0] = { position ->
        val line = metrics.lineAt(position.y + vertical.value)
        val layout = layoutOf(cache, controller, document, line, shown.textStyleAt(rowScales[line]), measurer, spanSource)
        layout.offsets.bufferAt(layout.geometry.visualAt(position.x + horizontal.value - gutterWidth))
    }
    wordAt[0] = { offset ->
        val line = document.lineOf(offset)
        layoutOf(cache, controller, document, line, shown.textStyleAt(rowScales[line]), measurer, spanSource)
            .wordRange(offset)
    }

    var indication by remember { mutableStateOf<Indication?>(null) }
    val ripple = remember { Animatable(1f) }
    val rippleJob = remember { arrayOfNulls<Job>(1) }

    // Three answers to one touch, in the order the layers were settled. The gutter lane owns its
    // own taps and never moves the caret. A pad owns the region it declared, whatever is painted
    // there — the card says nothing about what a tap does. Only a touch that is neither goes to the
    // text underneath, and only that one wants a keyboard.
    press[0] = { position ->
        // The lane is read in content coordinates, because it slides: what is under the finger at
        // the left of the screen is a number only until the text has been panned that far.
        if (position.x + horizontal.value < gutterWidth) {
            regions.firstOrNull { it.anchor == metrics.lineAt(position.y + vertical.value) }
                ?.let(controller::toggleFold)
        } else {
            val line = metrics.lineAt(position.y + vertical.value)
            val layout = layoutOf(cache, controller, document, line, shown.textStyleAt(rowScales[line]), measurer, spanSource)
            val visual = layout.geometry.visualAt(position.x + horizontal.value - gutterWidth)
            val pad = layout.actions.firstOrNull { visual in it.from until it.to }
            if (pad == null) {
                requestInput()
                layout.offsets.bufferAt(visual)?.let(controller::setCaret)
            } else {
                if (pad.activation.ripple) {
                    indication = Indication(
                        bounds = Rect(
                            layout.geometry.caretX(pad.from),
                            metrics.yOf(line),
                            layout.geometry.caretX(pad.to),
                            metrics.yOf(line) + metrics.heightOf(line),
                        ),
                        touch = Offset(position.x + horizontal.value - gutterWidth, position.y + vertical.value),
                    )
                    // Animatable serialises animateTo behind a mutex, so a second tap while the
                    // first acknowledgement is still travelling would queue rather than restart.
                    rippleJob[0]?.cancel()
                    rippleJob[0] = scope.launch {
                        ripple.snapTo(0f)
                        ripple.animateTo(1f, tween(Ripple.MS))
                        // The acknowledgement is spent: give the layer back rather than leaving an
                        // empty one to be redrawn on every scroll for the rest of the session.
                        indication = null
                    }
                }
                onActivate(pad.activation.id, pad.range)
            }
        }
    }

    // A selection is also the mode: after the double tap selected a word, the drag belongs to the
    // selection even if the transient flag was cleared by another callback in the same gesture.
    val selecting = selectionMode || controller.hasSelection

    Box(
        modifier
            .fillMaxSize()
            // A row plate is drawn at the caret's content position. When that row has scrolled
            // above the viewport the rect can have a negative top, and without clipping it paints
            // over the app bar above this surface.
            .clipToBounds()
            .background(shown.background)
            .onSizeChanged { viewport = it }
            .pointerInput(Unit) {
                detectPinchZoom { factor ->
                    zoomState.value = (zoomState.value * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
                }
            }
            .pointerInput(controller) {
                detectTapGestures(
                    // Place the caret on release, not on `onTap`: the tap callback waits out the
                    // double-tap timeout, which made every tap feel half a second late. The second
                    // tap of a double tap is recognised by time and skipped here so it cannot clear
                    // the word `onDoubleTap` just selected.
                    onPress = { position ->
                        val released = tryAwaitRelease()
                        if (released) {
                            val now = monotonicMillis()
                            val secondOfDouble = now - lastTapAt <= DOUBLE_TAP_MS
                            if (!longPressUsed && !secondOfDouble) {
                                selectionMode = false
                                press[0]?.invoke(position)
                            }
                            lastTapAt = now
                        }
                        longPressUsed = false
                    },
                    onDoubleTap = { position ->
                        requestInput()
                        val offset = hit[0]?.invoke(position) ?: return@detectTapGestures
                        wordAt[0]?.invoke(offset)?.let { word ->
                            controller.setCaret(word.start)
                            controller.setCaret(word.end, extend = true)
                            selectionMode = true
                        }
                    },
                    onLongPress = { position ->
                        longPressUsed = true
                        selectionMode = false
                        contextMenu = null
                        onLongPress?.invoke(position)
                        val offset = hit[0]?.invoke(position) ?: controller.caret
                        val line = document.lineOf(offset)
                        val request = EditorMenuRequest(
                            position = position,
                            offset = offset,
                            line = line,
                            column = offset - document.startOf(line),
                            selection = controller.selection,
                        )
                        val entries = onMenuRequest(request)
                        if (entries.isEmpty()) onMenuUnavailable() else {
                            contextMenu = SurfaceMenu(position, entries)
                        }
                    },
                )
            }
            .pointerInput(controller, selecting) {
                // Selection mode is the only time a plain drag belongs to the text. Outside it the
                // drag is left to the scroll container, so reading still works with one finger.
                if (!selecting) return@pointerInput
                detectDragGestures(
                    onDragStart = { position ->
                        requestInput()
                        hit[0]?.invoke(position)?.let { offset ->
                            controller.setCaret(offset)
                            controller.setCaret(offset, extend = true)
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        hit[0]?.invoke(change.position)?.let { controller.setCaret(it, extend = true) }
                    },
                )
            },
    ) {
        ChromeLayer(
            caretAnim.value.y, metrics.slotOf(caretLine) >= 0, caretHeight, gutterWidth,
            vertical, horizontal, shown,
        )
        SelectionLayer(spans, metrics, gutterWidth, vertical, horizontal, shown)
        ChipLayer(visible, metrics, gutterWidth, vertical, horizontal)
        DecorLayer(visible, metrics, gutterWidth, vertical, horizontal)

        // The vertical extent lives in [vertical], not in this child's measured height: a document
        // longer than 262k px would otherwise be unrepresentable, because Compose refuses to
        // measure a child that tall. Only visible rows are composed either way.
        Box(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                // While a selection is being extended the drag belongs to the text, not to the
                // scroll container; otherwise the scroller claims the gesture before the selection
                // detector sees it.
                .scrollable(vertical.scrollableState, Orientation.Vertical, enabled = !selecting),
        ) {
            // One container, two axes. The lane is part of the content rather than a strip of the
            // screen, so panning right to read the far columns slides the numbers away with the
            // text they number and gives the whole width back to the code.
            Row(
                Modifier
                    .fillMaxHeight()
                    .horizontalScroll(horizontal, enabled = !selecting),
            ) {
                Box(
                    Modifier
                        .width(with(density) { gutterWidth.toDp() })
                        .fillMaxHeight(),
                ) {
                    FoldGlyphs(
                        metrics, regions, folds, firstSlot, lastSlot, shown,
                        zoom = shown.fontSize.value / style.fontSize.value,
                        vertical = vertical,
                        modifier = Modifier.matchParentSize(),
                    )
                    for (slot in firstSlot..lastSlot) {
                        val line = metrics.visible[slot]
                        val large = rowScales[line] > 1.001f
                        val styleForLine = if (large) largeNumberStyle else numberStyle
                        val heightForNumber = if (large) largeNumberHeight else numberHeight
                        BasicText(
                            text = (line + 1).toString(),
                            style = styleForLine,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset {
                                    IntOffset(
                                        0,
                                        (
                                            metrics.yOf(line) +
                                                (metrics.heightOf(line) - heightForNumber) / 2f -
                                                vertical.value
                                            ).roundToInt(),
                                    )
                                }
                                .padding(end = with(density) { (gutterWidth - numberColumnLeft - numberWidth).toDp() }),
                        )
                    }
                }
                Box(Modifier.fillMaxHeight()) {
                    for (slot in firstSlot..lastSlot) {
                        val line = metrics.visible[slot]
                        val layout = visible[line] ?: continue
                        BasicText(
                            text = layout.text,
                            style = layout.style,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier.offset {
                                IntOffset(0, (metrics.yOf(line) - vertical.value).roundToInt())
                            },
                        )
                    }
                }
            }
        }

        MarkLayer(visible, metrics, gutterWidth, vertical, horizontal)

        // A six-thousand-line file with no position feedback reads as an endless one. The bar is
        // drawn only while there is somewhere to go, and it brightens while a drag is in flight.
        ScrollIndicator(
            vertical,
            color = shown.gutterColor,
            textStyle = shown.textStyle,
            background = shown.background,
            lineAt = { contentY -> metrics.lineAt(contentY) + 1 },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                // A 3dp line is a picture, not a handle: the touch strip is wider than the ink.
                .width(20.dp)
                .padding(vertical = 2.dp),
        )

        CaretLayer(controller, caretAnim, caretLayout, caretHeight, gutterWidth, vertical, horizontal, shown, caretOn)

        // The animated value is read inside the layer, not here: read in this body it recomposes
        // every row and every layout of the surface, sixty times across one tap.
        indication?.let { pad ->
            RippleLayer(pad, ripple, gutterWidth, vertical, horizontal, shown.indicationColor)
        }

        if (selectionActions.isNotEmpty()) {
            selectionBox?.let { box ->
                // Measured once, then reused for centring: the row cannot know its own width before
                // it has been laid out, and the anchor is not known until then either.
                var toolbar by remember { mutableStateOf(IntSize.Zero) }
                SelectionToolbar(
                    actions = selectionActions,
                    style = shown,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .onSizeChanged { toolbar = it }
                        .offset {
                            val centre = gutterWidth + (box.left + box.right) / 2f - horizontal.value
                            val x = (centre - toolbar.width / 2f)
                                .coerceIn(8f, (viewport.width - toolbar.width - 8f).coerceAtLeast(8f))
                            val y = (box.top - vertical.value - toolbar.height - 10f)
                                .coerceIn(8f, (viewport.height - toolbar.height - 8f).coerceAtLeast(8f))
                            IntOffset(x.roundToInt(), y.roundToInt())
                        },
                )
            }
        }

        // The completion list hangs below the caret's row and spans the surface: the row being
        // typed is the thing the list explains, so it stays above the list, and the list itself
        // neither follows the column nor resizes when the source answers differently.
        // It hangs from the row's settled position rather than from the animated caret: a panel that
        // glides 110ms behind the text it is describing is a panel that redraws its whole surface,
        // at the size of a third of the screen, for every frame of every caret move.
        completion?.let { session ->
            CompletionPopup(
                entries = session.entries,
                onPick = { entry -> accept(session, entry) },
                // The panel is chrome, not text: its own size is the size it was designed at, so
                // the zoom that fixes its width and its rows must not also grow its letters.
                style = style,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .completionPanel(
                        gap = 4.dp,
                        margin = 20.dp,
                        caretBottom = { caretTop + caretHeight - vertical.value },
                    ),
            )
        }

        // The long-press menu. It is anchored at the finger rather than at the caret: the entries
        // are about the place the reader pressed, which is not necessarily where the caret was.
        contextMenu?.let { menu ->
            DropdownMenu(
                expanded = true,
                onDismissRequest = { contextMenu = null },
                offset = with(density) {
                    DpOffset(menu.position.x.toDp(), menu.position.y.toDp())
                },
            ) {
                menu.entries.forEach { entry ->
                    DropdownMenuItem(
                        text = { Text(entry.label) },
                        onClick = {
                            contextMenu = null
                            entry.onClick()
                        },
                    )
                }
            }
        }

        // The keyboard's owner. One line, one pixel, fully transparent: it exists to hold the
        // input connection, and every pixel the user sees is drawn above. It leaves the tree
        // entirely while another field owns the keyboard, so the IME has to re-bind.
        if (acceptsInput) {
            @Suppress("DEPRECATION")
            BasicTextField(
                value = channel,
                onValueChange = { updated ->
                    val typed = singleInserted(channel, updated)
                    if (typed != null && onImeShortcut(typed)) {
                        // The character was a shortcut chord, not text. Put the controlled value
                        // back so the IME does not leave it in the document, and let the app run
                        // the bound action.
                        channel = channel.copy(
                            selection = channel.selection,
                            composition = null,
                        )
                    } else {
                        channel = updated
                        controller.replaceLineFromIme(
                            line = controller.caretLine,
                            text = updated.text,
                            column = min(updated.selection.start, updated.text.length),
                            imeComposition = updated.composition?.takeIf { it.start >= 0 }?.let { it.start to it.end },
                        )
                    }
                },
                modifier = Modifier
                    .size(1.dp)
                    .focusRequester(focus)
                    // The tap handler asks for focus and the keyboard in the same breath, but a
                    // request made before this node is attached lands a frame later. Opening the
                    // keyboard here too is what makes the first tap after 编辑 actually type.
                    .onFocusEvent { if (it.isFocused) keyboard?.show() }
                    .onPreviewKeyEvent { event ->
                        if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        if (onShortcut(event)) return@onPreviewKeyEvent true
                        val session = completion
                        if (session != null) {
                            when (event.key) {
                                androidx.compose.ui.input.key.Key.Tab -> {
                                    session.entries.firstOrNull()?.let { accept(session, it) }
                                    return@onPreviewKeyEvent true
                                }
                                androidx.compose.ui.input.key.Key.Escape -> {
                                    completion = null
                                    return@onPreviewKeyEvent true
                                }
                                else -> Unit
                            }
                        }
                        // The IME channel is one line: a delete at its start has nothing to remove,
                        // so the key joins the line with the one above instead of being a dead press.
                        // A completion session owns the keys while it is open; let it answer first.
                        if (completion == null && event.key == androidx.compose.ui.input.key.Key.Backspace &&
                            !event.isCtrlPressed && !event.isMetaPressed
                        ) {
                            val line = controller.caretLine
                            if (line > 0 && controller.caret == controller.document.startOf(line)) {
                                controller.joinWithPreviousLine()
                                return@onPreviewKeyEvent true
                            }
                        }
                        val action = com.cataiyst.editor.action.KeyMap.actionFor(event, commandForKey)
                            ?: return@onPreviewKeyEvent false
                        // Folding belongs to the surface: only it holds the regions of this document.
                        if (action == com.cataiyst.editor.action.EditorAction.ToggleFold) {
                            val line = controller.caretLine
                            val region = regions.firstOrNull { it.anchor == line }
                                ?: regions.lastOrNull { it.contains(line) }
                            region?.let(controller::toggleFold)
                            return@onPreviewKeyEvent true
                        }
                        // Tab is "take the suggestion" when there is one and "indent" when there is
                        // not; both are the same key and neither should be a dead press.
                        if (action == com.cataiyst.editor.action.EditorAction.CompletionAccept) {
                            return@onPreviewKeyEvent onAction?.invoke(
                                com.cataiyst.editor.action.EditorAction.Indent,
                            ) ?: false
                        }
                        onAction?.invoke(action) ?: false
                    }
                    .graphicsLayer { alpha = 0f },
                cursorBrush = SolidColor(Color.Transparent),
                textStyle = textStyle,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )
        }
    }
}

/** The long-press menu's anchor and the entries the host handed back for it. */
private class SurfaceMenu(val position: Offset, val entries: List<EditorAction>)

private object Motion {
    /**
     * The same move on a spring: it overshoots slightly and settles, which is what makes a long
     * jump read as a flick rather than a slide. Off reads as a plain move, for readers who find
     * the bounce distracting.
     */
    val elasticCaret = spring<Offset>(dampingRatio = 0.82f, stiffness = 1500f)

    /**
     * The page's own reveal of the caret, on the same clock as the caret's own move.
     *
     * The two are drawn as one position minus the other, so a caret tween and a scroll spring with
     * different curves put the caret somewhere in between, arriving in two steps. Equal timing makes
     * the pair cancel out and the caret simply stay where the eye left it.
     */
    const val CARET_MS = 110

    fun caretScroll() = tween<Float>(durationMillis = CARET_MS)
}

private object Ripple {
    /** The tap's acknowledgement: long enough to be seen, short enough never to be in the way. */
    const val MS = 260
}

private const val BLINK_MS = 520L

/** Android's double-tap window, used only to keep the second release from clearing the word. */
private const val DOUBLE_TAP_MS = 300L

private const val MIN_FONT = 9
private const val MAX_FONT = 28
private const val MIN_ZOOM = 0.7f
private const val MAX_ZOOM = 2.2f

/** Below Compose's 262,143 px constraint ceiling, with room for rounding. */

/** The lane's left margin, and the gap between the fold chip and the numbers beside it. */
private val GutterMargin = 5.dp
private val NumberGap = 5.dp

/** The square the fold chip is laid out in, and how far inside it the arrow is drawn. */
private val GlyphCell = 12.dp
private val GlyphInset = 3.dp

/** The rule between the numbers and the text, and the air it keeps on either side of itself. */
private val RuleWidth = 1.dp
private val RuleGap = 3.dp

/** How far a plate reaches past its run. */
private val MarkInset = 2.dp

/** Where a tap is being acknowledged, in content coordinates: the pad it landed on, and the point. */
private class Indication(val bounds: Rect, val touch: Offset)

/**
 * The lines the folds that are still being honoured hide.
 *
 * A fold is dropped rather than adjusted when its region moved. The reader collapses it again from
 * the chip once they can see the block, which is a surprise they can act on — unlike text that
 * vanished because something above it grew a line.
 */
private fun hideLines(lineCount: Int, regions: List<FoldRegion>, folds: Map<Int, Int>): BooleanArray {
    val hidden = BooleanArray(lineCount)
    regions.forEach { region ->
        if (folds[region.anchor] == region.to) {
            for (line in region.from..min(region.to, lineCount - 1)) hidden[line] = true
        }
    }
    return hidden
}

/**
 * The style at the size two fingers asked for.
 *
 * Whole points only. Every point change re-lays-out every visible row, and a pinch produces a new
 * fraction on each of its sixty frames, so an unquantified zoom would measure the screen sixty
 * times a second. Stepping is also what a code surface looks like in every other editor.
 */
private fun EditorStyle.zoomedBy(zoom: Float): EditorStyle {
    if (zoom == 1f) return this
    val points = (fontSize.value * zoom).roundToInt().coerceIn(MIN_FONT, MAX_FONT)
    return copy(fontSize = points.sp, lineHeight = (points * lineHeight.value / fontSize.value).sp)
}

/**
 * The style for one line's scale. The line box has to grow with the glyphs: copying only the font
 * size leaves a heading clipped by the body's line height and puts its baseline below the row the
 * gutter number was measured against.
 */
private fun EditorStyle.textStyleAt(scale: Float): TextStyle =
    if (scale == 1f) {
        textStyle
    } else {
        textStyle.copy(
            fontSize = (fontSize.value * scale).sp,
            lineHeight = (lineHeight.value * scale).sp,
        )
    }

/**
 * Two fingers set the size of the text.
 *
 * The pointers are consumed on the initial pass, before the scroll containers below get to them:
 * a pinch that also slid the document sideways is unreadable, and a drag a scroll has already
 * taken cannot be given back. One finger is left alone, so scrolling and tapping are untouched.
 */
private suspend fun PointerInputScope.detectPinchZoom(onScale: (Float) -> Unit) {
    awaitPointerEventScope {
        var previous = 0f
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.filter { it.pressed }
            if (down.size >= 2) {
                val dx = down[0].position.x - down[1].position.x
                val dy = down[0].position.y - down[1].position.y
                val distance = sqrt(dx * dx + dy * dy)
                if (previous > 0f && distance > 0f) {
                    onScale((distance / previous).coerceIn(0.8f, 1.25f))
                }
                previous = distance
                event.changes.forEach { it.consume() }
            } else {
                previous = 0f
            }
        }
    }
}

private fun layoutOf(
    cache: RowLayoutCache,
    controller: EditorController,
    document: EditorDocument,
    line: Int,
    textStyle: TextStyle,
    measurer: TextMeasurer,
    spanSource: SpanSource,
): RowLayout = cache.layoutFor(
    controller.rowAt(line),
    textStyle,
    measurer,
    spanSource.spansFor(line, document.startOf(line), document.lineText(line)),
)

/**
 * The word a buffer offset sits inside, in buffer coordinates.
 *
 * The split comes from the laid-out row rather than from the buffer: Android already knows that
 * an identifier run in CJK is a word and punctuation is not, and re-deriving that in Kotlin would
 * be a worse copy of a thing the text engine does properly.
 */
private fun RowLayout.wordRange(offset: Int): DocumentRange? {
    if (geometry.visualLength == 0) return null
    val visual = offsets.visualOf(offset).coerceIn(0, geometry.visualLength - 1)
    val word = layout.getWordBoundary(visual)
    val start = offsets.bufferAt(word.start) ?: return null
    val end = offsets.bufferAt(word.end.coerceAtMost(geometry.visualLength)) ?: return null
    return DocumentRange(start, end).takeIf { it.end > it.start }
}

/**
 * The composition range expressed against the channel's single line.
 *
 * Null rather than a sentinel: `TextRange(-1)` throws, because Compose packed TextRange gained a
 * non-negative check that the old unset convention never passed.
 */
private fun DocumentRange?.lineLocalised(lineStart: Int, lineLength: Int): TextRange? =
    if (this == null) null else TextRange(
        (start - lineStart).coerceIn(0, lineLength),
        (end - lineStart).coerceIn(0, lineLength),
    )

private suspend fun scrollCaretIntoView(
    caretTop: Float,
    caretX: Float,
    lineHeight: Float,
    gutterWidth: Float,
    viewport: IntSize,
    vertical: EditorVScroll,
    horizontal: ScrollState,
) {
    if (viewport.height == 0) return
    val top = caretTop.roundToInt()
    val line = lineHeight.roundToInt()
    // The two directions need different targets: what makes a line visible at the bottom is a
    // different number from what makes it visible at the top.
    if (top < vertical.value) {
        vertical.animateTo((top - line).coerceAtLeast(0), Motion.caretScroll())
    } else if (top + line > vertical.value + viewport.height) {
        // Entering a line that runs off the bottom must reveal exactly that line. Scrolling to
        // `top - line` instead re-parks the caret near the *top* of the viewport, so every Enter at
        // the fold flipped a whole page and threw the caret up the screen.
        vertical.animateTo(top + line - viewport.height, Motion.caretScroll())
    }
    val caretScreenX = gutterWidth + caretX - horizontal.value
    // Eight pixels from the edge of the screen, not from the edge of the text: the lane slides
    // away to reach them, which is the whole point of panning right in the first place.
    if (caretScreenX < 8f) {
        horizontal.animateScrollTo(
            (horizontal.value + caretScreenX - 8f).roundToInt().coerceAtLeast(0),
            Motion.caretScroll(),
        )
    } else if (caretScreenX > viewport.width - 8) {
        horizontal.animateScrollTo(
            (horizontal.value + caretScreenX - viewport.width + 8).roundToInt().coerceAtLeast(0),
            Motion.caretScroll(),
        )
    }
}

/**
 * What a completion provider is being asked about, or nothing when there is nothing to ask.
 *
 * The run before the caret has to be ASCII, because a Chinese phrase is a word the user is still
 * choosing rather than an identifier anything could complete. The composition check is the same
 * rule for the input method: while it is mid-phrase, the word is not finished.
 */
/** The one character an IME just inserted, or null for a paste, delete, or composition update. */
private fun singleInserted(old: TextFieldValue, new: TextFieldValue): Char? {
    if (new.composition != null) return null
    if (new.text.length != old.text.length + 1) return null
    val index = new.text.indices.firstOrNull { position ->
        position >= old.text.length || new.text[position] != old.text[position]
    } ?: return null
    return new.text[index].takeIf { new.text.removeRange(index, index + 1) == old.text }
}

private fun contextAt(controller: EditorController, document: EditorDocument, allowEmpty: Boolean = false): CompletionContext? {
    if (controller.hasSelection || controller.composition != null) return null
    val line = controller.caretLine
    val text = document.lineText(line)
    val column = controller.caretColumn.coerceIn(0, text.length)
    var start = column
    while (start > 0 && isAsciiWord(text[start - 1])) start--
    if (start == column && !allowEmpty) return null
    val lineStart = document.startOf(line)
    return CompletionContext(
        prefix = text.substring(start, column),
        prefixRange = DocumentRange(lineStart + start, lineStart + column),
        line = line,
        column = column,
        lineText = text,
    )
}

/** One word, one answer: which word the popup was last closed on. */
private fun keyOf(context: CompletionContext): String = "${context.line}/${context.prefix}"

/**
 * The completion panel's footprint: the surface's width minus a margin, under the caret's row.
 *
 * Two things it deliberately does not follow. Not the caret's column, because a panel that slides
 * sideways as the word grows moves the very text being completed. And not its own content size,
 * which is what a clamp written against a measured height does: that height only exists after the
 * first layout pass, so the clamp runs once with zero and the panel ends up under the keyboard.
 * The constraints arriving here are the surface itself, so the width and the fit are both known
 * before anything is placed.
 */
private fun Modifier.completionPanel(
    gap: Dp,
    margin: Dp,
    caretBottom: () -> Float,
): Modifier = layout { measurable, constraints ->
    val side = margin.roundToPx()
    val space = gap.roundToPx()
    val width = (constraints.maxWidth - 2 * side).coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    val edge = 8
    layout(constraints.maxWidth, constraints.maxHeight) {
        val y = (caretBottom() + space)
            .roundToInt()
            .coerceIn(edge, (constraints.maxHeight - placeable.height - edge).coerceAtLeast(edge))
        placeable.place(side, y)
    }
}

/** The characters an identifier is made of, and only the ASCII ones — see [contextAt]. */
private fun isAsciiWord(char: Char): Boolean =
    char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char == '_'

/**
 * The gutter's fold chips.
 *
 * They live in the gutter because the gutter is already a lane of its own: it takes no part in the
 * column mapping, so a chip there costs no virtual text, no extra cells, and no change to how a tap
 * finds a character. What it does need is a hit test of its own, which is what the surface gives it
 * by reading the lane by x instead of translating it to a buffer offset.
 *
 * The chevron is two line segments for the same reason the diagnostic waves are: on the test device
 * a stroked path of identical geometry draws nothing at all.
 *
 * Its size follows the text, because a chip that marks a row belongs to that row: at double the
 * zoom a fixed-size arrow reads as a smudge beside a line of text twice its height. The arrow is
 * drawn inside a cell of that size with an inset on every side, so the cell is what the lane's
 * margins are measured from and the ink stays a step smaller than the room it was given.
 *
 * Its row is read in content coordinates and shifted by the scroll offset: the lane no longer
 * carries a scroll transform of its own, so this layer subtracts the offset like every other.
 */
@Composable
private fun ScrollIndicator(
    vertical: EditorVScroll,
    color: Color,
    textStyle: TextStyle,
    background: Color,
    lineAt: (Float) -> Int,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var height by remember { mutableStateOf(0) }
    var bubbleWidth by remember { mutableStateOf(0) }

    fun thumb(h: Float, minPx: Float): Float {
        // A zero-height thumbnail is normal on the first frame (before layout) and on a viewport
        // shorter than the minimum grip; coercing into an empty range would crash the draw pass.
        if (h <= 0f) return 0f
        val total = vertical.max + h
        if (total <= 0f) return h
        val raw = h * h / total
        return raw.coerceIn(minPx.coerceAtMost(h), h)
    }

    Box(modifier) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged { height = it.height }
                .pointerInput(vertical.max) {
                    fun jump(y: Float) {
                        val h = size.height.toFloat()
                        if (vertical.max <= 0) return
                        val ink = thumb(h, 24.dp.toPx())
                        val travel = (h - ink).coerceAtLeast(1f)
                        val ratio = ((y - ink / 2f) / travel).coerceIn(0f, 1f)
                        vertical.jumpTo((ratio * vertical.max).roundToInt())
                    }
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            jump(offset.y)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            jump(change.position.y)
                        },
                    )
                },
        ) {
            if (vertical.max <= 0) return@Canvas
            val ink = thumb(size.height, 24.dp.toPx())
            val travel = size.height - ink
            val y = travel * (vertical.value.toFloat() / vertical.max).coerceIn(0f, 1f)
            val barWidth = 3.dp.toPx()
            drawRoundRect(
                color = color.copy(alpha = if (vertical.scrolling || dragging) 0.55f else 0.25f),
                topLeft = Offset(size.width - barWidth, y),
                size = Size(barWidth, ink),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }

        if (dragging && height > 0 && vertical.max > 0) {
            val h = height.toFloat()
            val density = LocalDensity.current
            val gap = with(density) { 14.dp.toPx() }
            val minBubble = with(density) { 28.dp.toPx() }
            val minThumb = with(density) { 24.dp.toPx() }
            val ink = thumb(h, minThumb)
            val travel = (h - ink).coerceAtLeast(1f)
            val thumbY = travel * (vertical.value.toFloat() / vertical.max).coerceIn(0f, 1f)
            val bubbleY = (thumbY + ink / 2f - gap)
                .coerceIn(0f, (h - minBubble).coerceAtLeast(0f))
            BasicText(
                "第 ${lineAt(vertical.value.toFloat())} 行",
                style = textStyle.copy(fontSize = 12.sp, color = color),
                modifier = Modifier
                    // TopEnd, not CenterEnd: the offset below is an absolute distance from the
                    // strip's top, and a centred anchor would add half the bubble's height to it.
                    .align(Alignment.TopEnd)
                    // The strip is 20dp wide; the bubble must not inherit that constraint or it
                    // wraps to one character per line.
                    .requiredWidth(84.dp)
                    .onSizeChanged { bubbleWidth = it.width }
                    .offset { IntOffset(-(bubbleWidth + 10), bubbleY.roundToInt()) }
                    .clip(RoundedCornerShape(6.dp))
                    .background(background.copy(alpha = 0.92f))
                    .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun FoldGlyphs(
    metrics: RowMetrics,
    regions: List<FoldRegion>,
    folds: Map<Int, Int>,
    firstSlot: Int,
    lastSlot: Int,
    style: EditorStyle,
    zoom: Float,
    vertical: EditorVScroll,
    // Sized by the caller from inside the gutter's BoxScope: these glyphs are placed in content
    // coordinates and must not add a pixel to the lane, which is what matchParentSize is for.
    modifier: Modifier,
) {
    Canvas(modifier) {
        val cell = GlyphCell.toPx() * zoom
        val arm = cell / 2f - GlyphInset.toPx() * zoom
        val stroke = (1.6.dp.toPx() * zoom).coerceAtLeast(1f)
        val x = GutterMargin.toPx() + cell / 2f
        val tint = style.gutterColor
        for (slot in firstSlot..lastSlot) {
            val region = regions.firstOrNull { it.anchor == metrics.visible[slot] } ?: continue
            val cy = metrics.yOf(region.anchor) + metrics.heightOf(region.anchor) / 2f - vertical.value
            if (folds[region.anchor] == region.to) {
                drawLine(tint, Offset(x - arm, cy - arm * 0.75f), Offset(x, cy + arm * 0.75f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(x, cy + arm * 0.75f), Offset(x + arm, cy - arm * 0.75f), stroke, StrokeCap.Round)
            } else {
                drawLine(tint, Offset(x - arm * 0.7f, cy - arm), Offset(x + arm * 0.7f, cy), stroke, StrokeCap.Round)
                drawLine(tint, Offset(x + arm * 0.7f, cy), Offset(x - arm * 0.7f, cy + arm), stroke, StrokeCap.Round)
            }
        }
    }
}

/**
 * The plates under the text.
 *
 * Drawn before the rows rather than after them: a chip is a background, and a background painted
 * over its own label eats the label.
 */
@Composable
private fun ChipLayer(
    visible: Map<Int, RowLayout>,
    metrics: RowMetrics,
    gutterWidth: Float,
    vertical: EditorVScroll,
    horizontal: ScrollState,
) {
    Canvas(Modifier.fillMaxSize()) {
        val inset = MarkInset.toPx()
        val corner = 4.dp.toPx()
        visible.forEach { (line, layout) ->
            val chips = layout.marks.mapNotNull { mark ->
                (mark.mark as? Chip)?.let { Triple(mark.from, mark.to, it) }
            }
            if (chips.isEmpty()) return@forEach
            val top = metrics.yOf(line) - vertical.value + inset
            val height = max(metrics.heightOf(line) - 2f * inset, 1f)
            chips.forEach { (from, to, chip) ->
                // The plate is the run's bounds and nothing else. A shape standing in front of the
                // label is inside those bounds because its cells were added to the row, not because
                // this layer grew the box to reach them.
                val left = gutterWidth + layout.geometry.caretX(from) - horizontal.value - inset
                val right = gutterWidth + layout.geometry.caretX(to) - horizontal.value + inset
                drawRoundRect(
                    color = chip.color,
                    topLeft = Offset(left, top),
                    size = Size(max(right - left, 1f), height),
                    cornerRadius = CornerRadius(corner),
                )
            }
        }
    }
}

/**
 * The shapes, under the rows.
 *
 * Under, like the plates: a shape that arrives where a glyph already sits should be covered by it
 * rather than cover it.
 *
 * A shape fills the cells its mark claimed and is square within them, so its size follows the text
 * size and the zoom the way a glyph's does — the row height is the ceiling, because a shape taller
 * than its own row is not a mark but a second document.
 */
@Composable
private fun DecorLayer(
    visible: Map<Int, RowLayout>,
    metrics: RowMetrics,
    gutterWidth: Float,
    vertical: EditorVScroll,
    horizontal: ScrollState,
) {
    Canvas(Modifier.fillMaxSize()) {
        val inset = MarkInset.toPx()
        visible.forEach { (line, layout) ->
            val shapes = layout.marks.mapNotNull { mark ->
                (mark.mark as? Icon)?.let { Triple(mark.from, mark.to, it) }
            }
            if (shapes.isEmpty()) return@forEach
            val top = metrics.yOf(line) - vertical.value + inset
            val height = max(metrics.heightOf(line) - 2f * inset, 1f)
            val shift = gutterWidth - horizontal.value
            shapes.forEach { (from, to, shape) ->
                val left = layout.geometry.caretX(from)
                val side = min(layout.geometry.caretX(to) - left, height)
                if (side < 1f) return@forEach
                drawInlineGlyph(
                    shape.kind,
                    Offset(shift + left + (layout.geometry.caretX(to) - left - side) / 2f, top + (height - side) / 2f),
                    side,
                    shape.color,
                )
            }
        }
    }
}


/**
 * The four shapes, authored on the same 24 unit grid the toolbar's glyphs use: [u] is one unit in
 * pixels and the stroke is a fraction of the shape, so a mark scaled with the row stays legible at
 * the small end and does not turn into a blob at the large one.
 */
private fun DrawScope.drawInlineGlyph(kind: InlineGlyph, at: Offset, side: Float, color: Color) {
    val u = side / 24f
    val line = max(side / 9f, 1f)
    fun fx(v: Float) = at.x + v * u
    fun fy(v: Float) = at.y + v * u
    fun p(x: Float, y: Float) = Offset(fx(x), fy(y))
    when (kind) {
        InlineGlyph.Check -> {
            drawLine(color, p(4f, 12.5f), p(9.5f, 18f), line, StrokeCap.Round)
            drawLine(color, p(9.5f, 18f), p(20f, 6f), line, StrokeCap.Round)
        }

        InlineGlyph.Warning -> {
            val frame = Path().apply {
                moveTo(fx(12f), fy(3.5f))
                lineTo(fx(21.5f), fy(20f))
                lineTo(fx(2.5f), fy(20f))
                close()
            }
            drawPath(frame, color, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(color, p(12f, 10f), p(12f, 14.5f), line, StrokeCap.Round)
            drawCircle(color, radius = line / 2f, center = p(12f, 17.5f))
        }

        InlineGlyph.Bug -> {
            val body = Path().apply {
                addOval(Rect(fx(6f), fy(7f), fx(18f), fy(21f)))
            }
            drawPath(body, color, style = Stroke(line, join = StrokeJoin.Round))
            drawLine(color, p(12f, 7f), p(12f, 21f), line)
            for (step in 0..2) {
                val leg = 10f + 4f * step
                drawLine(color, p(2.5f, leg - 2f), p(6f, leg), line, StrokeCap.Round)
                drawLine(color, p(21.5f, leg - 2f), p(18f, leg), line, StrokeCap.Round)
            }
            drawLine(color, p(9.5f, 6.5f), p(7.5f, 2.5f), line, StrokeCap.Round)
            drawLine(color, p(14.5f, 6.5f), p(16.5f, 2.5f), line, StrokeCap.Round)
        }

        InlineGlyph.Mention -> {
            drawCircle(color, radius = 4f * u, center = p(12f, 8.5f), style = Stroke(line))
            val shoulders = Path().apply {
                moveTo(fx(4f), fy(20f))
                quadraticBezierTo(fx(12f), fy(12.5f), fx(20f), fy(20f))
            }
            drawPath(shoulders, color, style = Stroke(line, cap = StrokeCap.Round))
        }
    }
}

/**
 * The wavy rules over the rows.
 *
 * Drawn above the text because the engine cannot make room for them: they sit under the baseline,
 * where they touch nothing.
 *
 * A wave is a handful of line segments rather than a Path, because that is what actually reaches
 * the screen here: a stroked `drawPath` of the same geometry drew nothing on the test device, while
 * the segments beside it drew fine.
 */
@Composable
private fun MarkLayer(
    visible: Map<Int, RowLayout>,
    metrics: RowMetrics,
    gutterWidth: Float,
    vertical: EditorVScroll,
    horizontal: ScrollState,
) {
    Canvas(Modifier.fillMaxSize()) {
        val step = 4.dp.toPx()
        val wave = 1.4.dp.toPx()
        val crest = 1.dp.toPx()
        visible.forEach { (line, layout) ->
            if (layout.marks.isEmpty()) return@forEach
            val mid = metrics.yOf(line) - vertical.value + layout.geometry.baseline + 2.5.dp.toPx() + wave
            layout.marks.forEach { marked ->
                val squiggle = marked.mark as? Squiggle ?: return@forEach
                val left = gutterWidth + layout.geometry.caretX(marked.from) - horizontal.value
                val right = gutterWidth + layout.geometry.caretX(marked.to) - horizontal.value
                var x = left
                var high = false
                while (x < right) {
                    val next = min(x + step, right)
                    drawLine(
                        color = squiggle.color,
                        start = Offset(x, if (high) mid - wave else mid + wave),
                        end = Offset(next, if (high) mid + wave else mid - wave),
                        strokeWidth = crest,
                        cap = StrokeCap.Round,
                    )
                    x = next
                    high = !high
                }
            }
        }
    }
}

/**
 * The acknowledgement a pad owes the finger.
 *
 * Clipped to the pad it was declared over, because a ripple that spread along the whole row would
 * be a claim about the line, and the pad's bounds are the whole claim.
 */
@Composable
private fun RippleLayer(
    indication: Indication,
    ripple: Animatable<Float, AnimationVector1D>,
    gutterWidth: Float,
    vertical: EditorVScroll,
    horizontal: ScrollState,
    tint: Color,
) {
    Canvas(Modifier.fillMaxSize()) {
        val progress = ripple.value
        if (progress >= 1f) return@Canvas
        val left = indication.bounds.left + gutterWidth - horizontal.value
        val right = indication.bounds.right + gutterWidth - horizontal.value
        val top = indication.bounds.top - vertical.value
        val bottom = indication.bounds.bottom - vertical.value
        val touch = Offset(indication.touch.x + gutterWidth - horizontal.value, indication.touch.y - vertical.value)
        val far = maxOf(
            hypot(left - touch.x, top - touch.y),
            hypot(right - touch.x, top - touch.y),
            hypot(left - touch.x, bottom - touch.y),
            hypot(right - touch.x, bottom - touch.y),
        )
        clipRect(left, top, right, bottom) {
            drawCircle(
                color = tint.copy(alpha = tint.alpha * (1f - progress) * 0.55f),
                radius = max(1f, far * progress),
                center = touch,
            )
        }
    }
}

/**
 * The two marks that belong to the surface rather than to a row: the plate under the caret's line,
 * and the rule between the numbers and the text.
 *
 * Both are drawn against the viewport's own edges rather than a stretch of columns, so the plate
 * keeps marking the caret's row however far the text has been panned. The rule is the lane's right
 * edge and so slides away with it; the plate takes over where it leaves the screen.
 *
 * The plate travels with the caret rather than snapping to its row, because it is the caret's row
 * that is being marked and the caret itself is already animated.
 */
@Composable
private fun ChromeLayer(
    caretTop: Float,
    caretOnARow: Boolean,
    rowHeight: Float,
    gutterWidth: Float,
    vertical: EditorVScroll,
    horizontal: ScrollState,
    style: EditorStyle,
) {
    Canvas(Modifier.fillMaxSize()) {
        // The rule belongs to the lane and slides with it; the plate belongs to the row and stays
        // as wide as the screen, so a panned view still says which line the caret is on.
        val ruleRight = gutterWidth - RuleGap.toPx() - horizontal.value
        if (ruleRight > 0f) {
            drawRect(
                color = style.dividerColor,
                topLeft = Offset(ruleRight - RuleWidth.toPx(), 0f),
                size = Size(RuleWidth.toPx(), size.height),
            )
        }
        // A caret in a region that is folded away has no row of its own to mark.
        if (caretOnARow) {
            val left = max(ruleRight, 0f)
            drawRect(
                color = style.currentLineColor,
                topLeft = Offset(left, caretTop - vertical.value),
                size = Size(size.width - left, rowHeight),
            )
        }
    }
}

@Composable
private fun SelectionLayer(
    spans: List<SelectionSpan>,
    metrics: RowMetrics,
    gutterWidth: Float,
    vertical: EditorVScroll,
    horizontal: ScrollState,
    style: EditorStyle,
) {
    Canvas(Modifier.fillMaxSize()) {
        spans.forEach { span ->
            drawRect(
                color = style.selectionColor,
                topLeft = Offset(gutterWidth + span.left - horizontal.value, metrics.yOf(span.line) - vertical.value),
                size = Size(max(span.right - span.left, 2f), metrics.heightOf(span.line)),
            )
        }
    }
}

/** One laid-out row of the selection, measured from the row's own geometry. */
private class SelectionSpan(val line: Int, val left: Float, val right: Float)

private fun selectionSpans(
    controller: EditorController,
    visible: Map<Int, RowLayout>,
): List<SelectionSpan> {
    val selection = controller.selection ?: return emptyList()
    val document = controller.document
    return visible.mapNotNull { (line, layout) ->
        val from = max(selection.start, document.startOf(line))
        val to = min(selection.end, document.endOf(line))
        if (to <= from) return@mapNotNull null
        SelectionSpan(
            line = line,
            left = layout.geometry.caretX(layout.offsets.visualOf(from)),
            right = layout.geometry.caretX(layout.offsets.visualOf(to, after = true)),
        )
    }
}

/** The smallest box around the selection, in content coordinates. */
private fun List<SelectionSpan>.box(metrics: RowMetrics): Rect? {
    if (isEmpty()) return null
    var left = Float.MAX_VALUE
    var right = 0f
    var top = Int.MAX_VALUE
    var bottom = 0
    forEach {
        left = min(left, it.left)
        right = max(right, it.right)
        top = min(top, it.line)
        bottom = max(bottom, it.line)
    }
    return if (right <= left) null
    else Rect(left, metrics.yOf(top), right, metrics.yOf(bottom) + metrics.heightOf(bottom))
}

@Composable
private fun CaretLayer(
    controller: EditorController,
    caretAnim: Animatable<Offset, AnimationVector2D>,
    caretLayout: RowLayout,
    rowHeight: Float,
    gutterWidth: Float,
    vertical: EditorVScroll,
    horizontal: ScrollState,
    style: EditorStyle,
    on: Boolean,
) {
    Canvas(Modifier.fillMaxSize()) {
        val x = gutterWidth + caretAnim.value.x - horizontal.value
        val y = caretAnim.value.y - vertical.value
        if (on) {
            drawRect(
                color = style.caretColor,
                topLeft = Offset(x, y),
                size = Size(2.dp.toPx(), rowHeight),
            )
        }
        controller.composition?.let { range ->
            val from = caretLayout.offsets.visualOf(range.start)
            val to = caretLayout.offsets.visualOf(range.end, after = true)
            drawLine(
                color = style.caretColor.copy(alpha = 0.6f),
                start = Offset(gutterWidth + caretLayout.geometry.caretX(from) - horizontal.value, y + rowHeight),
                end = Offset(gutterWidth + caretLayout.geometry.caretX(to) - horizontal.value, y + rowHeight),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }
}

/** Monotonic milliseconds since the process started; the JVM/Android and wasm targets both
 *  provide the clock. The mark is taken once, at load time: marking per call would always read
 *  ~0 and every tap would look like the second half of a double tap. */
private val monotonicBase = kotlin.time.TimeSource.Monotonic.markNow()

private fun monotonicMillis(): Long = monotonicBase.elapsedNow().inWholeMilliseconds
