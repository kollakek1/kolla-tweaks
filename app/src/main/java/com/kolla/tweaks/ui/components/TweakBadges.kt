package com.kolla.tweaks.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.feature.Backend
import com.kolla.tweaks.feature.Risk
import com.kolla.tweaks.ui.TweakStatus
import com.kolla.tweaks.ui.riskLabel
import com.kolla.tweaks.ui.sourceLabel
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.KollaTypography

/**
 * Pills of design.md §3.7: status chip, neutral outlined source badge, risk badge.
 * Every pill carries an icon or a dot, so colour is never the only signal.
 */

private val BadgeShape = RoundedCornerShape(50)

/** Generic tonal pill (22 dp high, 11 sp semibold text, optional 12 dp leading glyph). */
@Composable
fun BadgePill(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    height: Dp = 22.dp,
    textStyle: TextStyle = TextStyle(
        fontFamily = KollaTypography.labelMedium.fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp,
    ),
    border: BorderStroke? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val shape = BadgeShape
    var rowModifier = modifier
        .height(height)
        .clip(shape)
        .background(container)
    if (border != null) rowModifier = rowModifier.border(border, shape)
    Row(
        modifier = rowModifier.padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(4.dp))
        }
        Text(text = text, style = textStyle, color = content, maxLines = 1)
    }
}

/** Neutral outlined source badge: «Root», «Vector» or «Root + Vector» (bolt glyph). */
@Composable
fun SourceBadge(backends: Set<Backend>, modifier: Modifier = Modifier) {
    if (backends.isEmpty()) return
    SourceBadge(text = sourceLabel(backends), icon = sourceIcon(backends), modifier = modifier)
}

@Composable
fun SourceBadge(text: String, icon: ImageVector, modifier: Modifier = Modifier) {
    val colors = KollaTheme.colors.material
    BadgePill(
        text = text,
        container = Color.Transparent,
        content = colors.onSurfaceVariant,
        modifier = modifier,
        height = 20.dp,
        textStyle = TextStyle(
            fontFamily = KollaTypography.labelSmall.fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.1.sp,
        ),
        border = BorderStroke(1.dp, KollaTheme.colors.extended.lineStrong),
        leading = { Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(11.dp)) },
    )
}

fun sourceIcon(backends: Set<Backend>): ImageVector =
    if (Backend.VECTOR in backends && Backend.ROOT !in backends) KollaIcons.Vector else KollaIcons.Root

/** Risk pill: «Низкий риск», «Средний риск», «Высокий риск» — the word «риск» is never dropped. */
@Composable
fun RiskBadge(risk: Risk, modifier: Modifier = Modifier) {
    val c = KollaTheme.colors
    val m = c.material
    val e = c.extended
    val container = when (risk) {
        Risk.LOW -> m.surfaceContainerHigh
        Risk.MEDIUM -> e.warningContainer
        Risk.HIGH -> m.errorContainer
    }
    val content = when (risk) {
        Risk.LOW -> m.onSurfaceVariant
        Risk.MEDIUM -> e.onWarningContainer
        Risk.HIGH -> m.onErrorContainer
    }
    val border = if (risk == Risk.LOW) BorderStroke(1.dp, e.lineStrong) else null
    BadgePill(
        text = riskLabel(risk),
        container = container,
        content = content,
        modifier = modifier,
        height = 20.dp,
        textStyle = TextStyle(
            fontFamily = KollaTypography.labelSmall.fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.1.sp,
        ),
        border = border,
        leading = { Icon(KollaIcons.Risk, contentDescription = null, tint = content, modifier = Modifier.size(11.dp)) },
    )
}

/** Single status chip of a card. [TweakStatus.OFF] renders nothing. */
@Composable
fun StatusChip(status: TweakStatus, modifier: Modifier = Modifier) {
    val c = KollaTheme.colors
    val m = c.material
    val e = c.extended
    val live = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (status) {
        TweakStatus.OFF -> Unit
        TweakStatus.APPLYING -> BadgePill(
            text = "Применяется…",
            container = m.secondaryContainer,
            content = m.onSecondaryContainer,
            modifier = live,
            leading = { PulseDot(color = m.onSecondaryContainer, size = 6.dp, pulsing = true) },
        )
        TweakStatus.ROLLING_BACK -> BadgePill(
            text = "Откат…",
            container = m.secondaryContainer,
            content = m.onSecondaryContainer,
            modifier = live,
            leading = { PulseDot(color = m.onSecondaryContainer, size = 6.dp, pulsing = true) },
        )
        TweakStatus.APPLIED -> IconStatusChip(
            text = "Включено",
            icon = KollaIcons.Check,
            container = m.primaryContainer,
            content = m.onPrimaryContainer,
            modifier = live,
        )
        TweakStatus.NEEDS_RESTART -> IconStatusChip(
            text = "Нужен перезапуск",
            icon = KollaIcons.Restart,
            container = e.warningContainer,
            content = e.onWarningContainer,
            modifier = live,
        )
        TweakStatus.DRAFT_DIRTY -> IconStatusChip(
            text = "Есть изменения",
            icon = KollaIcons.Edit,
            container = e.infoContainer,
            content = e.onInfoContainer,
            modifier = live,
        )
        TweakStatus.ERROR -> IconStatusChip(
            text = "Ошибка",
            icon = KollaIcons.Error,
            container = m.errorContainer,
            content = m.onErrorContainer,
            modifier = live,
        )
        TweakStatus.UNAVAILABLE -> IconStatusChip(
            text = "Недоступно",
            icon = KollaIcons.Lock,
            container = m.surfaceContainerHighest,
            content = m.onSurfaceVariant,
            modifier = live,
        )
    }
}

@Composable
private fun IconStatusChip(
    text: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    BadgePill(
        text = text,
        container = container,
        content = content,
        modifier = modifier,
        leading = { Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(12.dp)) },
    )
}
