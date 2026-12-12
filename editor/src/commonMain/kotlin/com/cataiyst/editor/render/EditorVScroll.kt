package com.cataiyst.editor.render

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * Vertical scroll for a document taller than one composable may measure.
 *
 * Compose refuses a child above 262,143 px. A scroll container therefore cannot own the whole
 * document, which is why this offset is the only vertical state: the drawing code composes rows
 * for the viewport and places them relative to [value], and nothing grows with line count. The
 * [ScrollableState] adapter hands drag and fling to the same physics a [androidx.compose.foundation.verticalScroll]
 * would use.
 */
@Stable
class EditorVScroll {

    var value by mutableIntStateOf(0)
        private set

    var max by mutableIntStateOf(0)
        private set

    var scrolling by mutableStateOf(false)
        private set

    fun updateMax(bound: Int) {
        max = bound.coerceAtLeast(0)
        if (value > max) value = max
    }

    fun scrollByPx(delta: Float): Float {
        // Drag deltas arrive with the container convention (finger up is negative); the offset
        // grows as content moves up. Consumed deltas are reported back in the same convention.
        val before = value
        value = (value - delta.roundToInt()).coerceIn(0, max)
        return (before - value).toFloat()
    }

    fun jumpTo(target: Int) {
        value = target.coerceIn(0, max)
    }

    suspend fun animateTo(
        target: Int,
        animationSpec: AnimationSpec<Float> = tween(durationMillis = 180),
    ) {
        val goal = target.coerceIn(0, max)
        if (goal == value) return
        animate(value.toFloat(), goal.toFloat(), animationSpec = animationSpec) { v, _ ->
            value = v.roundToInt()
        }
    }

    val scrollableState: ScrollableState = object : ScrollableState {
        override val isScrollInProgress: Boolean get() = scrolling

        override suspend fun scroll(
            scrollPriority: MutatePriority,
            block: suspend ScrollScope.() -> Unit,
        ) {
            scrolling = true
            try {
                block(object : ScrollScope {
                    override fun scrollBy(pixels: Float): Float = scrollByPx(pixels)
                })
            } finally {
                scrolling = false
            }
        }

        override fun dispatchRawDelta(delta: Float): Float = scrollByPx(delta)
    }
}