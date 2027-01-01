package com.kolla.tweaks.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState

/**
 * Motion tokens (design.md §3.6). Material3 1.3.1 has no MotionScheme, so the specs live here.
 *
 * Reduced motion: [LocalMotionEnabled] is `false` when the system animator duration scale is 0;
 * infinite animations (pulse, orbit, rail sweep) and press scaling are gated on it manually.
 */
object KollaMotion {
    const val FastMs: Int = 140
    const val StandardMs: Int = 240
    const val ScreenMs: Int = 220
    const val OverlayFadeMs: Int = 200
    const val PulseMs: Int = 2400
    const val OrbitMs: Int = 24000

    const val PressScale: Float = 0.985f
    const val ButtonPressScale: Float = 0.97f

    val FastEasing = FastOutSlowInEasing

    /** Card expansion height, bottom-sheet content, dock indicator. */
    fun <T> expandSpring(): SpringSpec<T> = spring(dampingRatio = 0.82f, stiffness = 380f)

    /** Press feedback scale. */
    fun <T> pressSpring(): SpringSpec<T> = spring(dampingRatio = 0.65f, stiffness = 720f)

    fun <T> fastTween(): androidx.compose.animation.core.TweenSpec<T> =
        tween(durationMillis = FastMs, easing = FastEasing)

    fun <T> standardTween(): androidx.compose.animation.core.TweenSpec<T> =
        tween(durationMillis = StandardMs, easing = FastEasing)
}

/** `false` when the OS animator duration scale is 0 (reduced motion). */
val LocalMotionEnabled = staticCompositionLocalOf { true }

/**
 * Press feedback for clickable cards/buttons: scales down to [pressedScale] while pressed with the
 * press spring. Becomes a no-op when reduced motion is active.
 */
@Composable
fun Modifier.kollaPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = KollaMotion.PressScale,
    enabled: Boolean = true,
): Modifier {
    val motionEnabled = LocalMotionEnabled.current
    if (!motionEnabled || !enabled) return this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = KollaMotion.pressSpring(),
        label = "kollaPressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
