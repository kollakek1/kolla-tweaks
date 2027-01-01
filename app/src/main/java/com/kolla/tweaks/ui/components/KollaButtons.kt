package com.kolla.tweaks.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.kollaPressScale

/**
 * Button family of design.md §4.6. All pills, all with press feedback (scale 0.97), readable
 * disabled states (never ghosted below 4.5 : 1) and single-line labels.
 */

private val PillShape = RoundedCornerShape(50)

/**
 * Primary filled button: 52 dp tall by default (compact inline 44 dp, pass `height`), pill radius,
 * `primary` / `onPrimary`. Pass [containerColor] / [contentColor] to paint it as warning or error.
 */
@Composable
fun KollaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 52.dp,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier
            .height(height)
            .kollaPressScale(interaction, KollaMotion.ButtonPressScale, enabled),
        enabled = enabled,
        shape = PillShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor ?: m.primary,
            contentColor = contentColor ?: m.onPrimary,
            disabledContainerColor = m.surfaceContainerHighest,
            disabledContentColor = colors.extended.disabledLabel,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp),
        interactionSource = interaction,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Secondary tonal pill: `surfaceContainerHigh` / `onSurface` with a hairline border. */
@Composable
fun KollaTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 48.dp,
    prominent: Boolean = false,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val interaction = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .height(height)
            .kollaPressScale(interaction, KollaMotion.ButtonPressScale, enabled),
        enabled = enabled,
        shape = PillShape,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (prominent) m.secondaryContainer else m.surfaceContainerHigh,
            contentColor = if (prominent) m.onSecondaryContainer else m.onSurface,
            disabledContainerColor = m.surfaceContainerHighest,
            disabledContentColor = colors.extended.disabledLabel,
        ),
        border = BorderStroke(
            1.dp,
            if (enabled) colors.extended.line else colors.extended.line.copy(alpha = 0.06f),
        ),
        contentPadding = PaddingValues(horizontal = 18.dp),
        interactionSource = interaction,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Neutral outlined pill: 1 dp `outlineVariant`, `onSurface` label. */
@Composable
fun KollaOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 48.dp,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val interaction = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .height(height)
            .kollaPressScale(interaction, KollaMotion.ButtonPressScale, enabled),
        enabled = enabled,
        shape = PillShape,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = m.onSurface,
            disabledContentColor = colors.extended.disabledLabel,
        ),
        border = BorderStroke(1.dp, m.outlineVariant),
        contentPadding = PaddingValues(horizontal = 18.dp),
        interactionSource = interaction,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Text action with a 48 dp touch target. */
@Composable
fun KollaTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    color: Color? = null,
) {
    val colors = KollaTheme.colors
    val interaction = remember { MutableInteractionSource() }
    TextButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .kollaPressScale(interaction, KollaMotion.ButtonPressScale, enabled),
        enabled = enabled,
        shape = PillShape,
        colors = ButtonDefaults.textButtonColors(
            contentColor = color ?: colors.material.primary,
            disabledContentColor = colors.extended.disabledLabel,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp),
        interactionSource = interaction,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Destructive button: tonal (`errorContainer` / `onErrorContainer`) by default, or filled
 * `error` / `onError` with [filled] for the single most dangerous final action.
 */
@Composable
fun KollaDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    filled: Boolean = false,
    height: Dp = 52.dp,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    KollaPrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        icon = icon,
        height = height,
        containerColor = if (filled) m.error else m.errorContainer,
        contentColor = if (filled) m.onError else m.onErrorContainer,
    )
}

/**
 * Circular tonal icon button for top bars: 40 dp visual circle inside a 48 dp touch target,
 * optional spinner instead of the icon or a count badge (e.g. active filter groups).
 */
@Composable
fun KollaCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    badgeCount: Int = 0,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val interaction = remember { MutableInteractionSource() }
    val label = if (badgeCount > 0) "$contentDescription, выбрано: $badgeCount" else contentDescription
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = false, radius = 24.dp),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                this.contentDescription = label
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .kollaPressScale(interaction, KollaMotion.ButtonPressScale, enabled)
                .clip(CircleShape)
                .background(containerColor ?: ext.iconButton)
                .border(1.dp, ext.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = m.primary,
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) contentColor ?: m.onSurface else ext.disabledLabel,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-1).dp, y = 1.dp)
                    .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(m.primaryContainer)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                    style = KollaMono.label(size = 9, line = 13, tracking = 0.0, weight = FontWeight.Bold),
                    color = m.onPrimaryContainer,
                )
            }
        }
    }
}

/**
 * Selectable pill chip used for category chips and filter options: 38 dp visual pill inside a
 * 48 dp touch target. Selected = `primaryContainer` / `onPrimaryContainer` (+ check glyph);
 * unselected = `surfaceContainerLow` with a hairline border and `onSurfaceVariant` text.
 */
@Composable
fun KollaFilterPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingDotColor: Color? = null,
    showCheckWhenSelected: Boolean = true,
    role: Role = Role.Tab,
    selectedContainer: Color? = null,
    selectedContent: Color? = null,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val interaction = remember { MutableInteractionSource() }
    val container = if (selected) selectedContainer ?: m.primaryContainer else m.surfaceContainerLow
    val content = if (selected) selectedContent ?: m.onPrimaryContainer else m.onSurfaceVariant
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(PillShape)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = ripple(bounded = true),
                enabled = true,
                role = role,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 38.dp)
                .clip(PillShape)
                .background(container)
                .border(1.dp, if (selected) Color.Transparent else ext.line, PillShape)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                selected && showCheckWhenSelected -> {
                    Icon(KollaIcons.Check, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                }
                leadingDotColor != null -> {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(leadingDotColor))
                    Spacer(Modifier.width(7.dp))
                }
                leadingIcon != null -> {
                    Icon(leadingIcon, contentDescription = null, tint = content, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Removable active-filter chip (`Включённые ×`): whole pill removes the filter. */
@Composable
fun KollaRemovableChip(
    text: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(PillShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClickLabel = "Убрать фильтр",
                onClick = onRemove,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(PillShape)
                .background(m.surfaceContainerHigh)
                .border(1.dp, colors.extended.line, PillShape)
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = text, style = MaterialTheme.typography.labelMedium, color = m.onSurface, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Icon(KollaIcons.Close, contentDescription = null, tint = m.onSurfaceVariant, modifier = Modifier.size(14.dp))
        }
    }
}

/** Full-width helper for stacked buttons at 200 % font scale or inside sheets/dialogs. */
@Composable
fun KollaPrimaryButtonFullWidth(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    KollaPrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        icon = icon,
        containerColor = containerColor,
        contentColor = contentColor,
    )
}
