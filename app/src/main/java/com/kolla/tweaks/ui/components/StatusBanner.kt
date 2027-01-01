package com.kolla.tweaks.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.kollaPressScale

/** Tone of a [StatusBanner] or [InlineCallout]. */
enum class BannerTone { INFO, WARNING, ERROR, SUCCESS, NEUTRAL }

/** Resolved colours for one banner tone. */
data class BannerPalette(
    val wash: Color,
    val border: Color,
    val tileContainer: Color,
    val tileContent: Color,
    val accent: Color,
    val actionContainer: Color,
    val actionContent: Color,
)

@Composable
fun bannerPalette(tone: BannerTone): BannerPalette {
    val c = KollaTheme.colors
    val m = c.material
    val e = c.extended
    return when (tone) {
        BannerTone.INFO -> BannerPalette(
            wash = e.infoWash, border = e.infoBorder,
            tileContainer = e.infoContainer, tileContent = e.onInfoContainer,
            accent = e.info, actionContainer = e.info, actionContent = e.onInfo,
        )
        BannerTone.WARNING -> BannerPalette(
            wash = e.warnWash, border = e.warnBorder,
            tileContainer = e.warningContainer, tileContent = e.onWarningContainer,
            accent = e.warning, actionContainer = e.warning, actionContent = e.onWarning,
        )
        BannerTone.ERROR -> BannerPalette(
            wash = e.errorWash, border = e.errorBorder,
            tileContainer = m.errorContainer, tileContent = m.onErrorContainer,
            accent = m.error, actionContainer = m.error, actionContent = m.onError,
        )
        BannerTone.SUCCESS -> BannerPalette(
            wash = e.successWash, border = e.successBorder,
            tileContainer = e.successContainer, tileContent = e.onSuccessContainer,
            accent = e.success, actionContainer = e.success, actionContent = e.onSuccess,
        )
        BannerTone.NEUTRAL -> BannerPalette(
            wash = m.surfaceContainerHigh, border = e.line,
            tileContainer = m.surfaceContainerHighest, tileContent = m.onSurfaceVariant,
            accent = m.onSurfaceVariant, actionContainer = m.secondaryContainer, actionContent = m.onSecondaryContainer,
        )
    }
}

/**
 * Tonal, actionable banner (design.md §4.1) used for prerequisites and global alerts.
 *
 * Layout: 32 dp icon tile + title/body; the primary action sits inline when there is no secondary
 * action and at least 280 dp of inner width is available, otherwise actions drop to an indented
 * wrapping row under the text. 48 dp tall action pills.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusBanner(
    tone: BannerTone,
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    actionProminent: Boolean = false,
) {
    val palette = bannerPalette(tone)
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = palette.wash,
        border = BorderStroke(1.dp, palette.border),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            val hasPrimary = actionLabel != null && onAction != null
            val hasSecondary = secondaryLabel != null && onSecondary != null
            // Inline only for short actions with enough room; long labels (e.g. «Выйти из
            // безопасного режима») always drop to the indented row under the body.
            val inline = hasPrimary && !hasSecondary && maxWidth >= 280.dp &&
                actionLabel!!.length <= 14
            if (inline) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BannerIconTile(icon, palette)
                    Spacer(Modifier.width(10.dp))
                    BannerTextColumn(title, body, Modifier.weight(1f), titleMaxLines = 2, bodyMaxLines = 3)
                    Spacer(Modifier.width(10.dp))
                    BannerActionButton(
                        text = actionLabel!!,
                        onClick = onAction!!,
                        container = if (actionProminent) palette.actionContainer else KollaTheme.colors.material.surfaceContainerLow,
                        content = if (actionProminent) palette.actionContent else KollaTheme.colors.material.onSurface,
                        border = if (actionProminent) null else BorderStroke(1.dp, KollaTheme.colors.extended.lineStrong),
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.Top) {
                    BannerIconTile(icon, palette)
                    Spacer(Modifier.width(10.dp))
                    BannerTextColumn(title, body, Modifier.weight(1f), titleMaxLines = 3, bodyMaxLines = 4)
                }
                if (hasPrimary || hasSecondary) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp, top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (hasPrimary) {
                            BannerActionButton(
                                text = actionLabel!!,
                                onClick = onAction!!,
                                container = if (actionProminent) palette.actionContainer else KollaTheme.colors.material.surfaceContainerLow,
                                content = if (actionProminent) palette.actionContent else KollaTheme.colors.material.onSurface,
                                border = if (actionProminent) null else BorderStroke(1.dp, KollaTheme.colors.extended.lineStrong),
                            )
                        }
                        if (hasSecondary) {
                            BannerActionButton(
                                text = secondaryLabel!!,
                                onClick = onSecondary!!,
                                container = Color.Transparent,
                                content = KollaTheme.colors.material.primary,
                                border = null,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BannerIconTile(icon: ImageVector, palette: BannerPalette) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(palette.tileContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.tileContent,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun BannerTextColumn(
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
    titleMaxLines: Int = 2,
    bodyMaxLines: Int = 3,
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = titleMaxLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (!body.isNullOrBlank()) {
            Spacer(Modifier.size(2.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = bodyMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Pill action inside a banner: 48 dp touch, optional hairline border, press scale 0.97. */
@Composable
fun BannerActionButton(
    text: String,
    onClick: () -> Unit,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    prominent: Boolean = false,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    val resolvedContainer = if (enabled) container else m.surfaceContainerHighest
    val resolvedContent = if (enabled) content else colors.extended.disabledLabel
    var boxModifier = modifier
        .heightIn(min = 48.dp)
        .kollaPressScale(interaction, KollaMotion.ButtonPressScale, enabled)
        .clip(shape)
        .background(resolvedContainer)
    if (border != null) boxModifier = boxModifier.border(border, shape)
    Box(
        modifier = boxModifier
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, tint = resolvedContent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (prominent) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = resolvedContent,
                maxLines = 1,
            )
        }
    }
}

/**
 * Shared inline tonal callout inside cards and dialogs (design.md §4.6): 16 dp radius, 12 dp
 * padding, 20 dp leading icon aligned with the first text line, optional actions slot below.
 */
@Composable
fun InlineCallout(
    tone: BannerTone,
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
) {
    val palette = bannerPalette(tone)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.wash,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (actions != null) {
                    Spacer(Modifier.size(8.dp))
                    actions()
                }
            }
        }
    }
}
