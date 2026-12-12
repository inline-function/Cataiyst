package com.cataiyst.app

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The theme already carries an expressive [androidx.compose.material3.MotionScheme]; these are the
 * three specs the shell reaches for so a press, a drawer and a fade all settle with the same feel
 * instead of each file inventing its own duration.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> motionSpatial(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> motionFast(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastSpatialSpec()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> motionSlow(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.slowSpatialSpec()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> motionEffects(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> motionFastEffects(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastEffectsSpec()

/**
 * A press dips the surface under the finger and lets the spring bring it back. It is one
 * `graphicsLayer`, so a card that is already drawing text pays nothing for the scale.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Modifier.pressBounce(
    interaction: InteractionSource,
    pressedScale: Float = 0.965f,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>(),
        label = "pressBounce",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
