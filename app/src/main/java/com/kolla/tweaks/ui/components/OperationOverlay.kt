package com.kolla.tweaks.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.core.model.GlobalOperation
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.LocalMotionEnabled
import kotlinx.coroutines.delay

/**
 * Blocking full-screen progress overlay (design.md §4.6) shown while the engine or the UI runs an
 * operation that disrupts the device: host restarts, soft reboot, cold reboot, global reset.
 *
 * - No close affordance, back is swallowed.
 * - No fake progress: an orbit mark with one rotating arc, honest step labels, elapsed seconds in
 *   monospace after 10 s.
 * - Optional [error] panel with «Повторить проверку» / «Журнал» / «Закрыть» for callers that own a
 *   timeout (the engine's [GlobalOperation] has no error field).
 */
@Composable
fun GlobalOperationOverlay(
    op: GlobalOperation?,
    modifier: Modifier = Modifier,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    onOpenJournal: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    if (op == null) return
    val colors = KollaTheme.colors
    val m = colors.material
    BackHandler(enabled = true) { /* ignore back while an operation is running */ }

    var elapsed by remember(op.title) { mutableIntStateOf(0) }
    LaunchedEffect(op.title) {
        while (true) {
            delay(1000)
            elapsed += 1
        }
    }

    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val fade by animateFloatAsState(if (appeared) 1f else 0f, tween(200), label = "overlayFade")
    val scale by animateFloatAsState(if (appeared) 1f else 0.96f, tween(200), label = "overlayScale")

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(m.background.copy(alpha = 0.96f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .semantics {
                paneTitle = op.title
                liveRegion = LiveRegionMode.Assertive
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .padding(horizontal = 8.dp)
                .graphicsLayer {
                    alpha = fade
                    scaleX = scale
                    scaleY = scale
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OrbitSpinner(size = 72.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                text = op.title,
                style = MaterialTheme.typography.headlineSmall,
                color = m.onSurface,
                textAlign = TextAlign.Center,
            )
            if (op.detail.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = op.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = m.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (error != null) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = m.error,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                if (onRetry != null) {
                    KollaPrimaryButton(
                        text = "Повторить проверку",
                        onClick = onRetry,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                }
                if (onOpenJournal != null) {
                    KollaTextButton(
                        text = "Открыть журнал",
                        onClick = onOpenJournal,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (onClose != null) {
                    KollaTextButton(
                        text = "Закрыть",
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth(),
                        color = m.onSurfaceVariant,
                    )
                }
            } else if (elapsed >= 10) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "$elapsed с",
                    style = KollaMono.value,
                    color = m.onSurfaceVariant,
                )
            }
        }
    }
}

/** 72 dp orbit mark: outer ring + rotating arc, inner dashed ring, apricot dot. */
@Composable
fun OrbitSpinner(modifier: Modifier = Modifier, size: Dp = 72.dp) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val motionEnabled = LocalMotionEnabled.current
    val angle: Float = if (motionEnabled) {
        val transition = rememberInfiniteTransition(label = "orbitSpinner")
        val a by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbitAngle",
        )
        a
    } else {
        210f
    }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val outer = r * 0.92f
            val inner = r * 0.68f
            // base ring
            drawCircle(color = m.primary.copy(alpha = 0.16f), radius = outer, center = c, style = Stroke(width = 1.6.dp.toPx()))
            // rotating arc
            rotate(degrees = angle, pivot = c) {
                drawArc(
                    color = m.primary,
                    startAngle = -90f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(c.x - outer, c.y - outer),
                    size = androidx.compose.ui.geometry.Size(outer * 2f, outer * 2f),
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            // static secondary arc
            drawArc(
                color = ext.orbitStrong,
                startAngle = 150f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(c.x - inner, c.y - inner),
                size = androidx.compose.ui.geometry.Size(inner * 2f, inner * 2f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            // apricot dot on the inner orbit
            val dotAngle = Math.toRadians(35.0)
            drawCircle(
                color = m.tertiary,
                radius = 3.dp.toPx(),
                center = Offset(
                    c.x + (inner * kotlin.math.cos(dotAngle)).toFloat(),
                    c.y + (inner * kotlin.math.sin(dotAngle)).toFloat(),
                ),
            )
        }
        if (!motionEnabled) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = m.primary,
            )
        }
    }
}
