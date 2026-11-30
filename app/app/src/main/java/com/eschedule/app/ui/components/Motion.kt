package com.eschedule.app.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import android.os.SystemClock
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Shared motion tokens, so every animation in the app moves with the same feel.
 * Curves follow Material 3's emphasized easing: things arrive fast and settle softly,
 * and leave by speeding up out of view.
 */
object Motion {
    /** Incoming elements: quick start, long gentle settle. */
    val EnterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Outgoing elements: slow start, quick exit. */
    val ExitEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    /** Elements that stay on screen and change (size, position, colour). */
    val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun <T> enter(durationMillis: Int = 300, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMillis, delayMillis, EnterEasing)

    fun <T> exit(durationMillis: Int = 200, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMillis, delayMillis, ExitEasing)

    fun <T> standard(durationMillis: Int = 250, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMillis, delayMillis, StandardEasing)

    /** Smooth, non-bouncy spring for layout changes (content size, expanding sections). */
    fun <T> smooth(): FiniteAnimationSpec<T> =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
}

/**
 * Springy "squish" while pressed, for buttons that have no ripple. The scale is read in the
 * graphics layer only, so a press never recomposes or re-lays-out the content.
 */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.92f): Modifier {
    val pressed by interactionSource.collectPressedForFeedback()
    val scale = animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    return this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Like collectIsPressedAsState, but a press stays "on" for at least [minHoldMillis]. Inside a
 * scrolling page Compose reports a quick tap's press and release almost together, so without this a
 * tap barely shows; with it every tap visibly squishes or darkens the button before it springs back.
 */
@Composable
fun InteractionSource.collectPressedForFeedback(minHoldMillis: Long = 140): State<Boolean> {
    val pressed = remember { mutableStateOf(false) }
    LaunchedEffect(this) {
        val active = mutableListOf<PressInteraction.Press>()
        var pressedAt = 0L
        var releaseJob: Job? = null
        interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    active += interaction
                    releaseJob?.cancel()
                    pressedAt = SystemClock.uptimeMillis()
                    pressed.value = true
                }
                is PressInteraction.Release -> active -= interaction.press
                is PressInteraction.Cancel -> active -= interaction.press
            }
            if (active.isEmpty() && pressed.value && releaseJob?.isActive != true) {
                val wait = minHoldMillis - (SystemClock.uptimeMillis() - pressedAt)
                releaseJob = launch {
                    if (wait > 0) delay(wait)
                    pressed.value = false
                }
            }
        }
    }
    return pressed
}
