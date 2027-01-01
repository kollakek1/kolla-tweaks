package com.kolla.tweaks.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.Onest
import java.util.Locale

/**
 * System Pulse hero card (design.md §4.1): root / Vector / rollback at a glance with the orbit
 * motif. Pure data in ([SystemPulseUi], built by [SystemPulseUi.from]), callbacks out.
 */
@Composable
fun SystemPulseCard(
    ui: SystemPulseUi,
    onRootClick: () -> Unit,
    onVectorClick: () -> Unit,
    onRollbackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val shape = RoundedCornerShape(28.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = m.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.line),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(ext.heroGlowPrimary, ext.heroGlowPrimary.copy(alpha = 0f)),
                            center = Offset(w, 0f),
                            radius = w * 1.15f,
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(ext.heroGlowTertiary, ext.heroGlowTertiary.copy(alpha = 0f)),
                            center = Offset(0f, h),
                            radius = h * 1.05f,
                        ),
                    )
                },
        ) {
            OrbitRings(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 30.dp, y = (-40).dp)
                    .size(190.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = ui.eyebrow.uppercase(Locale.ROOT),
                        style = KollaMono.eyebrow,
                        color = m.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    LivePill(label = ui.checkedLabel, checking = ui.checking, pulsing = ui.live)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = ui.headline,
                    style = TextStyle(
                        fontFamily = Onest,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 25.sp,
                        lineHeight = 29.sp,
                        letterSpacing = (-0.65).sp,
                    ),
                    color = if (ui.tone == PulseTone.WARNING) ext.warning else m.onSurface,
                    modifier = Modifier.fillMaxWidth(0.78f),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = ui.subtitle,
                    style = TextStyle(
                        fontFamily = Onest,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    ),
                    color = m.onSurfaceVariant,
                )
                Spacer(Modifier.height(13.dp))
                HorizontalDivider(thickness = 1.dp, color = ext.line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 7.dp)
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.Top,
                ) {
                    PulseCellView(
                        cell = ui.root,
                        icon = KollaIcons.Root,
                        onClick = onRootClick,
                        onClickLabel = "Открыть раздел «Система»",
                        modifier = Modifier.weight(1.04f).fillMaxHeight(),
                        paddingStart = 0.dp,
                        paddingEnd = 8.dp,
                    )
                    Box(Modifier.width(1.dp).fillMaxHeight().background(ext.line))
                    PulseCellView(
                        cell = ui.vector,
                        icon = KollaIcons.Vector,
                        onClick = onVectorClick,
                        onClickLabel = "Открыть раздел «Система»",
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        paddingStart = 8.dp,
                        paddingEnd = 8.dp,
                    )
                    Box(Modifier.width(1.dp).fillMaxHeight().background(ext.line))
                    PulseCellView(
                        cell = ui.rollback,
                        icon = KollaIcons.Rollback,
                        onClick = onRollbackClick,
                        onClickLabel = "Открыть раздел «Откат»",
                        modifier = Modifier.weight(1.1f).fillMaxHeight(),
                        paddingStart = 8.dp,
                        paddingEnd = 0.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun LivePill(label: String, checking: Boolean, pulsing: Boolean) {
    val m = KollaTheme.colors.material
    val ext = KollaTheme.colors.extended
    Surface(shape = RoundedCornerShape(50), color = ext.livePill) {
        Row(
            modifier = Modifier
                .height(24.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (checking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.5.dp,
                    color = m.primary,
                )
            } else {
                PulseDot(color = m.primary, size = 6.dp, pulsing = pulsing)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = Onest,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    letterSpacing = 0.05.sp,
                ),
                color = m.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PulseCellView(
    cell: PulseCell,
    icon: ImageVector,
    onClick: () -> Unit,
    onClickLabel: String,
    modifier: Modifier = Modifier,
    paddingStart: Dp = 8.dp,
    paddingEnd: Dp = 8.dp,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val interaction = remember { MutableInteractionSource() }
    val dotColor = when (cell.dot) {
        PulseDot.PRIMARY -> m.primary
        PulseDot.WARNING -> ext.warning
        PulseDot.OUTLINE -> m.outline
        PulseDot.NONE -> null
    }
    Column(
        modifier = modifier
            .alpha(if (cell.dimmed) 0.6f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick,
            )
            .padding(start = paddingStart, end = paddingEnd, top = 4.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = m.onSurfaceVariant,
                modifier = Modifier.size(12.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = cell.label.uppercase(Locale.ROOT),
                style = KollaMono.label(size = 9, line = 13, tracking = 0.8, weight = FontWeight.Bold),
                color = m.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dotColor != null) {
                PulseDot(color = dotColor, size = 6.dp)
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = cell.value,
                style = TextStyle(
                    fontFamily = Onest,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    lineHeight = 17.sp,
                    letterSpacing = (-0.1).sp,
                ),
                color = m.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!cell.hint.isNullOrBlank()) {
            Spacer(Modifier.height(1.dp))
            Text(
                text = cell.hint,
                style = TextStyle(
                    fontFamily = Onest,
                    fontWeight = FontWeight.Normal,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                ),
                color = m.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
