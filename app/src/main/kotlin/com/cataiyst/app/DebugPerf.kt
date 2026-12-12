package com.cataiyst.app

import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Frame and keystroke numbers, debug builds only.
 *
 * "Smooth" is a claim, and a claim needs a number. This samples the frame durations the platform
 * already measures, and the delay from a user keystroke to the next drawn frame. Nothing here
 * changes behaviour; when there is no number, there is no basis for a performance edit.
 */
object DebugPerf {

    private const val CAP = 240
    private const val JANK_NS = 16_666_667L

    private val lock = Any()
    private val frames = LongArray(CAP)
    private var frameCursor = 0
    private var frameCount = 0
    private val typing = LongArray(CAP)
    private var typingCursor = 0
    private var typingCount = 0
    private var keystrokeAt = 0L
    private var attached = false

    var frameSamples by mutableStateOf(0)
        private set
    var p50Ms by mutableStateOf(0f)
        private set
    var p95Ms by mutableStateOf(0f)
        private set
    var worstMs by mutableStateOf(0f)
        private set
    var jankFrames by mutableStateOf(0)
        private set
    var typingSamples by mutableStateOf(0)
        private set
    var typingP50Ms by mutableStateOf(0f)
        private set
    var typingP95Ms by mutableStateOf(0f)
        private set

    fun attach(window: Window) {
        if (attached) return
        attached = true
        window.addOnFrameMetricsAvailableListener({ _, metrics, _ ->
            val duration = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            val now = System.nanoTime()
            synchronized(lock) {
                frames[frameCursor] = duration
                frameCursor = (frameCursor + 1) % CAP
                if (frameCount < CAP) frameCount++
                if (keystrokeAt != 0L) {
                    typing[typingCursor] = now - keystrokeAt
                    typingCursor = (typingCursor + 1) % CAP
                    if (typingCount < CAP) typingCount++
                    keystrokeAt = 0L
                }
                if (frameCount % 20 == 0) publish()
            }
        }, Handler(Looper.getMainLooper()))
    }

    /** Called on a user edit; the next frame closes the interval. */
    fun markKeystroke() {
        synchronized(lock) { keystrokeAt = System.nanoTime() }
    }

    private fun publish() {
        val sortedFrames = frames.copyOf(frameCount).apply { sort() }
        frameSamples = frameCount
        if (sortedFrames.isNotEmpty()) {
            p50Ms = sortedFrames[sortedFrames.size / 2] / 1_000_000f
            p95Ms = sortedFrames[(sortedFrames.size * 95 / 100).coerceAtMost(sortedFrames.lastIndex)] / 1_000_000f
            worstMs = sortedFrames.last() / 1_000_000f
            jankFrames = sortedFrames.count { it > JANK_NS }
        }
        if (typingCount > 0) {
            val sortedTyping = typing.copyOf(typingCount).apply { sort() }
            typingSamples = typingCount
            typingP50Ms = sortedTyping[sortedTyping.size / 2] / 1_000_000f
            typingP95Ms = sortedTyping[(sortedTyping.size * 95 / 100).coerceAtMost(sortedTyping.lastIndex)] / 1_000_000f
        }
    }
}