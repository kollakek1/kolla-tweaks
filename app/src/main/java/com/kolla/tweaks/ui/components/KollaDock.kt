package com.kolla.tweaks.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.ui.KollaTab
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.Onest

private fun tabIcon(tab: KollaTab): ImageVector = when (tab) {
    KollaTab.HOME -> KollaIcons.Home
    KollaTab.TWEAKS -> KollaIcons.Tweaks
    KollaTab.ROLLBACK -> KollaIcons.Rollback
    KollaTab.SYSTEM -> KollaIcons.System
    KollaTab.SETTINGS -> KollaIcons.Settings
}

/**
 * Floating satin dock (design.md §4.5): 12 dp side margins, 22 dp + navigation bar inset from the
 * bottom, 62 dp high, 25 dp radius, 90 % tonal surface, hairline border, soft shadow and a 1 px
 * top highlight. Five equal items: Главная · Твики · Откат · Система · Настройки.
 *
 * Rollback item shows an error dot when [rollbackErrorCount] > 0 (or a warning dot when
 * [rollbackFailed]); counts above 9 collapse into a «9+» pill. Labels hide above font scale 1.5
 * (icons keep contentDescription).
 */
@Composable
fun KollaDock(
    selected: KollaTab,
    onSelect: (KollaTab) -> Unit,
    modifier: Modifier = Modifier,
    rollbackErrorCount: Int = 0,
    rollbackFailed: Boolean = false,
) {
    val colors = KollaTheme.colors
    val ext = colors.extended
    val shape = RoundedCornerShape(25.dp)
    val fontScale = LocalDensity.current.fontScale
    val showLabels = fontScale <= 1.5f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, bottom = 22.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .shadow(
                    elevation = 18.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = ext.dockShadow,
                    spotColor = ext.dockShadow,
                )
                .clip(shape)
                .background(ext.dockBg)
                .border(1.dp, ext.dockBorder, shape),
        ) {
            // 1 px inner top highlight for the satin edge
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, ext.dockHighlight, Color.Transparent),
                        ),
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .selectableGroup()
                    .padding(horizontal = 5.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KollaTab.entries.forEach { tab ->
                    val isRollback = tab == KollaTab.ROLLBACK
                    DockItem(
                        tab = tab,
                        selected = tab == selected,
                        showLabels = showLabels,
                        badgeCount = if (isRollback) rollbackErrorCount else 0,
                        badgeWarning = isRollback && rollbackFailed,
                        onClick = { onSelect(tab) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockItem(
    tab: KollaTab,
    selected: Boolean,
    showLabels: Boolean,
    badgeCount: Int,
    badgeWarning: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val interaction = remember { MutableInteractionSource() }
    val capsuleColor by animateColorAsState(
        targetValue = if (selected) m.primaryContainer else Color.Transparent,
        animationSpec = KollaMotion.fastTween(),
        label = "dockCapsule",
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) m.onPrimaryContainer else m.onSurfaceVariant.copy(alpha = 0.78f),
        animationSpec = KollaMotion.fastTween(),
        label = "dockIcon",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) m.primary else m.onSurfaceVariant.copy(alpha = 0.78f),
        animationSpec = KollaMotion.fastTween(),
        label = "dockLabel",
    )
    val hasBadge = badgeCount > 0 || badgeWarning
    val state = when {
        badgeCount > 9 -> "Ошибок больше 9"
        badgeCount > 0 -> "Ошибок: $badgeCount"
        badgeWarning -> "Есть ошибка отката"
        else -> null
    }
    Column(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(19.dp))
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = ripple(bounded = true, radius = 20.dp),
                enabled = true,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics {
                contentDescription = tab.label
                if (state != null) stateDescription = state
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(capsuleColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = tabIcon(tab),
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(19.dp),
                )
            }
            if (hasBadge) {
                if (badgeCount > 9) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 4.dp, y = (-3).dp)
                            .height(15.dp)
                            .clip(RoundedCornerShape(50))
                            .background(m.error)
                            .padding(horizontal = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "9+",
                            style = KollaMonoLabel,
                            color = m.onError,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 2.dp, y = (-1).dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (badgeWarning && badgeCount == 0) ext.warning else m.error)
                            .border(1.5.dp, m.surfaceContainerHigh, CircleShape),
                    )
                }
            }
        }
        if (showLabels) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = tab.label,
                style = TextStyle(
                    fontFamily = Onest,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    letterSpacing = 0.05.sp,
                ),
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val KollaMonoLabel = TextStyle(
    fontFamily = com.kolla.tweaks.ui.theme.JetBrainsMono,
    fontWeight = FontWeight.Bold,
    fontSize = 8.sp,
    lineHeight = 10.sp,
    letterSpacing = 0.sp,
)
