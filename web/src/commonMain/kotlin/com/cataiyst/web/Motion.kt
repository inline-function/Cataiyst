package com.cataiyst.web

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The same motion vocabulary the Android shell uses (app/.../Motion.kt), so a press, a drawer and
 * a fade settle with the same feel on both sides of the wasm boundary.
 *
 * The wasm artifact of Compose Material3 keeps `MaterialTheme.motionScheme` internal, so these
 * functions build the same springs the Expressive scheme would: the damping and stiffness below
 * are the `ExpressiveMotionTokens` the Android scheme reads (0.8/380 default spatial, 0.6/800
 * fast spatial, 0.8/200 slow spatial; effects 1600/3800/800 stiffness at the same dampings).
 */
internal fun <T> motionSpatial(): FiniteAnimationSpec<T> = spring(
    dampingRatio = 0.8f,
    stiffness = 380.0f,
)

internal fun <T> motionFast(): FiniteAnimationSpec<T> = spring(
    dampingRatio = 0.6f,
    stiffness = 800.0f,
)

internal fun <T> motionSlow(): FiniteAnimationSpec<T> = spring(
    dampingRatio = 0.8f,
    stiffness = 200.0f,
)

internal fun <T> motionEffects(): FiniteAnimationSpec<T> = spring(
    dampingRatio = 0.8f,
    stiffness = 1600.0f,
)

internal fun <T> motionFastEffects(): FiniteAnimationSpec<T> = spring(
    dampingRatio = 0.6f,
    stiffness = 3800.0f,
)

/**
 * A press dips the surface under the pointer and lets the spring bring it back, as on Android.
 * One `graphicsLayer`, so a card already drawing text pays nothing for the scale.
 */
@Composable
internal fun Modifier.pressBounce(
    interaction: InteractionSource,
    pressedScale: Float = 0.965f,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380.0f),
        label = "pressBounce",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
