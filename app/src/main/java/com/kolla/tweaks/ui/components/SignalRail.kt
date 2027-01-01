package com.kolla.tweaks.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.LocalMotionEnabled

/** Semantic states of the 4 dp leading rail of a [FeatureToggleCard]. */
enum class RailState { OFF, ON, WARNING, ERROR, BUSY }

/**
 * 4 dp full-height vertical strip on the leading edge of a card. Colour is always semantic
 * (primary / warning / error / outline), never a category tint. Purely decorative: screen readers
 * get the state from the status chip text.
 *
 * Caller sets the width (4.dp) and stretches it with `fillMaxHeight()` inside an
 * `IntrinsicSize.Min` row.
 */
@Composable
fun SignalRail(state: RailState, modifier: Modifier = Modifier) {
    val colors = KollaTheme.colors
    val motionEnabled = LocalMotionEnabled.current
    val primary = colors.material.primary
    val base = when (state) {
        RailState.ON -> primary
        RailState.WARNING -> colors.extended.warning
        RailState.ERROR -> colors.material.error
        RailState.OFF -> colors.material.outlineVariant.copy(alpha = 0.55f)
        RailState.BUSY -> primary.copy(alpha = 0.30f)
    }
    if (state == RailState.BUSY) {
        if (motionEnabled) {
            val transition = rememberInfiniteTransition(label = "signalRail")
            val progress by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1100, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "signalRailSweep",
            )
            Box(
                modifier = modifier
                    .clearAndSetSemantics {}
                    .drawBehind {
                        drawRect(base)
                        val h = size.height
                        val span = (h * 0.7f).coerceAtLeast(1f)
                        val y = -span + progress * (h + span)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, primary, Color.Transparent),
                                startY = y,
                                endY = y + span,
                            ),
                        )
                    },
            )
        } else {
            Box(
                modifier = modifier
                    .clearAndSetSemantics {}
                    .background(primary.copy(alpha = 0.65f)),
            )
        }
    } else {
        Box(modifier = modifier.clearAndSetSemantics {}.background(base))
    }
}
