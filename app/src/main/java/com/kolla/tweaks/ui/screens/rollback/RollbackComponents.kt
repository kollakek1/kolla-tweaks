package com.kolla.tweaks.ui.screens.rollback

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.core.model.RestorePoint
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.ui.TweakStatus
import com.kolla.tweaks.ui.components.BadgePill
import com.kolla.tweaks.ui.components.BannerActionButton
import com.kolla.tweaks.ui.components.BannerTone
import com.kolla.tweaks.ui.components.DiffRows
import com.kolla.tweaks.ui.components.FamilyTile
import com.kolla.tweaks.ui.components.InlineCallout
import com.kolla.tweaks.ui.components.KollaCircleIconButton
import com.kolla.tweaks.ui.components.KollaDestructiveButton
import com.kolla.tweaks.ui.components.KollaOutlinedButton
import com.kolla.tweaks.ui.components.KollaPrimaryButton
import com.kolla.tweaks.ui.components.KollaTextButton
import com.kolla.tweaks.ui.components.KollaTonalButton
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.StatusChip
import com.kolla.tweaks.ui.errorCount
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.errorMessage
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.restorePointSubtitle
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.rollbackPreviewRows
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.savedOptionLines
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.Onest
import com.kolla.tweaks.ui.tweakCount

/**
 * Cards of the Rollback centre (design.md §4.7): calm hero with glows, error group (rollback-failed
 * pinned first), pending-restart groups per target, residual note, active rows with inline detail,
 * backup actions and restore points. Stateless: data in, callbacks out.
 */

// ---------------------------------------------------------------------------------------------
// Hero
// ---------------------------------------------------------------------------------------------

@Composable
fun RollbackHeroCard(
    stats: RollbackStats,
    headline: String,
    subtitle: String,
    safeMode: Boolean,
    locked: Boolean,
    onDisableAll: () -> Unit,
    onToggleSafeMode: () -> Unit,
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
        tonalElevation = 0.dp,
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
                            radius = w * 1.1f,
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = KollaIcons.Rollback,
                        contentDescription = null,
                        tint = m.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "ОТКАТ И КОПИИ",
                        style = KollaMono.eyebrow,
                        color = m.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = headline,
                    style = TextStyle(
                        fontFamily = Onest,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp,
                        lineHeight = 31.sp,
                        letterSpacing = (-0.6).sp,
                    ),
                    color = if (safeMode) ext.warning else m.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(thickness = 1.dp, color = ext.line)
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    HeroStatCell(
                        value = stats.activeCount,
                        label = "Активно",
                        valueColor = if (stats.activeCount > 0) m.primary else m.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    HeroStatCell(
                        value = stats.pendingCount,
                        label = "Ждут перезапуск",
                        valueColor = if (stats.pendingCount > 0) ext.warning else m.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    HeroStatCell(
                        value = stats.errorCount,
                        label = "Ошибки",
                        valueColor = if (stats.errorCount > 0) m.error else m.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(14.dp))
                KollaDestructiveButton(
                    text = "Отключить все твики",
                    onClick = onDisableAll,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = stats.hasRollbackTargets && !locked,
                    icon = KollaIcons.RollbackAction,
                    height = 48.dp,
                )
                Spacer(Modifier.height(8.dp))
                KollaOutlinedButton(
                    text = if (safeMode) "Выйти из безопасного режима" else "Безопасный режим",
                    onClick = onToggleSafeMode,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !locked,
                    icon = KollaIcons.Rollback,
                    height = 48.dp,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Безопасный режим отключает все твики и блокирует применение новых.",
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HeroStatCell(
    value: Int,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    val m = KollaTheme.colors.material
    Column(modifier = modifier) {
        Text(
            text = value.toString(),
            style = TextStyle(
                fontFamily = Onest,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                letterSpacing = (-0.5).sp,
            ),
            color = valueColor,
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = m.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Error group
// ---------------------------------------------------------------------------------------------

@Composable
fun ErrorGroupCard(
    items: List<ErrorItem>,
    onRetryRollback: (String) -> Unit,
    onRetryApply: (String) -> Unit,
    onOpenJournal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val failed = items.count { it.feature.rollbackFailed }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = ext.errorWash,
        border = BorderStroke(1.dp, ext.errorBorder),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(m.errorContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KollaIcons.Warning,
                        contentDescription = null,
                        tint = m.onErrorContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ошибки",
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Text(
                        text = if (failed > 0) "${errorCount(items.size)} · откат не завершён: $failed" else errorCount(items.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = ext.errorBorder,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                }
                ErrorRow(
                    item = item,
                    onRetryRollback = onRetryRollback,
                    onRetryApply = onRetryApply,
                    onOpenJournal = onOpenJournal,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ErrorRow(
    item: ErrorItem,
    onRetryRollback: (String) -> Unit,
    onRetryApply: (String) -> Unit,
    onOpenJournal: (String) -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val spec = item.spec
    val failed = item.feature.rollbackFailed
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        FamilyTile(categoryId = spec.categoryId, size = 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = spec.title,
                style = MaterialTheme.typography.titleSmall,
                color = m.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (failed) {
                Spacer(Modifier.height(4.dp))
                BadgePill(
                    text = "Откат не завершён",
                    container = m.errorContainer,
                    content = m.onErrorContainer,
                    leading = {
                        Icon(
                            imageVector = KollaIcons.Warning,
                            contentDescription = null,
                            tint = m.onErrorContainer,
                            modifier = Modifier.size(12.dp),
                        )
                    },
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = errorMessage(item.feature),
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when (item.action) {
                    ErrorAction.RETRY_ROLLBACK -> BannerActionButton(
                        text = "Повторить откат",
                        onClick = { onRetryRollback(spec.id) },
                        container = if (failed) m.errorContainer else m.surfaceContainerLow,
                        content = if (failed) m.onErrorContainer else m.onSurface,
                        border = if (failed) null else BorderStroke(1.dp, ext.lineStrong),
                        enabled = item.actionEnabled,
                    )
                    ErrorAction.RETRY_APPLY -> BannerActionButton(
                        text = "Повторить",
                        onClick = { onRetryApply(spec.id) },
                        container = m.surfaceContainerLow,
                        content = m.onSurface,
                        border = BorderStroke(1.dp, ext.lineStrong),
                        enabled = item.actionEnabled,
                    )
                }
                BannerActionButton(
                    text = "Журнал",
                    onClick = { onOpenJournal(spec.id) },
                    container = m.surfaceContainerLow,
                    content = m.onSurface,
                    border = BorderStroke(1.dp, ext.lineStrong),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pending restart groups
// ---------------------------------------------------------------------------------------------

/** Title of a pending-restart group header (design.md §4.7). */
fun pendingGroupTitle(target: RestartTarget): String = when (target) {
    RestartTarget.SYSTEM_UI -> "Нужен перезапуск System UI"
    RestartTarget.GAMECUBE -> "Нужен перезапуск GameCube"
    RestartTarget.SOFT_REBOOT -> "Нужен мягкий перезапуск"
    RestartTarget.NONE -> "Нужен перезапуск"
}

@Composable
fun PendingGroupCard(
    group: PendingGroup,
    onRollback: (String) -> Unit,
    onRestart: (RestartTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    // Local collapse state survives configuration changes; reset per restart target.
    var collapsed by rememberSaveable(group.target.name) { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (collapsed) 0f else 180f,
        animationSpec = KollaMotion.fastTween(),
        label = "pendingGroupChevron",
    )
    val primaryLabel = if (group.target == RestartTarget.SOFT_REBOOT) "Перезагрузить" else "Перезапустить"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = KollaMotion.expandSpring(), alignment = Alignment.TopStart),
        shape = RoundedCornerShape(24.dp),
        color = ext.warnWash,
        border = BorderStroke(1.dp, ext.warnBorder),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = if (collapsed) "Развернуть" else "Свернуть",
                        onClick = { collapsed = !collapsed },
                    )
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ext.warningContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KollaIcons.Restart,
                        contentDescription = null,
                        tint = ext.onWarningContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pendingGroupTitle(group.target),
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = "${tweakCount(group.items.size)} · изменения записаны",
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = KollaIcons.Chevron,
                    contentDescription = null,
                    tint = m.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(rotation),
                )
            }
            AnimatedVisibility(
                visible = !collapsed,
                enter = expandVertically(
                    animationSpec = KollaMotion.expandSpring(),
                    expandFrom = Alignment.Top,
                ) + fadeIn(animationSpec = KollaMotion.fastTween()),
                exit = shrinkVertically(
                    animationSpec = KollaMotion.expandSpring(),
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(animationSpec = KollaMotion.fastTween()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                ) {
                    HorizontalDivider(thickness = 1.dp, color = ext.warnBorder)
                    group.items.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = ext.warnBorder.copy(alpha = 0.6f),
                                modifier = Modifier.padding(start = 56.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FamilyTile(categoryId = item.spec.categoryId, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = item.spec.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = m.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            KollaTextButton(
                                text = "Откатить",
                                onClick = { onRollback(item.spec.id) },
                                enabled = item.canRollback,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KollaPrimaryButton(
                            text = primaryLabel,
                            onClick = { onRestart(group.target) },
                            modifier = Modifier.weight(1f),
                            enabled = group.actionEnabled,
                            icon = if (group.target == RestartTarget.SOFT_REBOOT) KollaIcons.Power else KollaIcons.Restart,
                            height = 48.dp,
                        )
                        KollaTonalButton(
                            text = "Позже",
                            onClick = { collapsed = true },
                            height = 48.dp,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Residual note
// ---------------------------------------------------------------------------------------------

@Composable
fun ResidualNoteItem(
    residual: String,
    actionEnabled: Boolean,
    onColdReboot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val m = KollaTheme.colors.material
    InlineCallout(
        tone = BannerTone.INFO,
        icon = KollaIcons.Info,
        text = residual,
        modifier = modifier,
        actions = {
            BannerActionButton(
                text = "Перезагрузить устройство",
                onClick = onColdReboot,
                container = Color.Transparent,
                content = m.primary,
                leadingIcon = KollaIcons.Power,
                enabled = actionEnabled,
            )
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Active tweaks group with expandable rows
// ---------------------------------------------------------------------------------------------

@Composable
fun AppliedGroupCard(
    items: List<ActiveItem>,
    onRollback: (String) -> Unit,
    onOpenTweak: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val colors = KollaTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.material.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.extended.line),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = colors.extended.line,
                        modifier = Modifier.padding(start = 56.dp),
                    )
                }
                AppliedTweakRow(
                    item = item,
                    onRollback = { onRollback(item.spec.id) },
                    onOpenTweak = { onOpenTweak(item.spec.id) },
                )
            }
        }
    }
}

@Composable
fun AppliedTweakRow(
    item: ActiveItem,
    onRollback: () -> Unit,
    onOpenTweak: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val spec = item.spec
    var expanded by rememberSaveable(spec.id) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = KollaMotion.fastTween(),
        label = "activeRowChevron",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = KollaMotion.expandSpring(), alignment = Alignment.TopStart),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = if (expanded) "Свернуть детали" else "Развернуть детали",
                        onClick = { expanded = !expanded },
                    )
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FamilyTile(categoryId = spec.categoryId, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = spec.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = m.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    RollbackStatusChip(item.chip)
                    if (!item.subtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = m.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = KollaIcons.Chevron,
                    contentDescription = null,
                    tint = m.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }
            KollaTextButton(
                text = "Откатить",
                onClick = onRollback,
                enabled = item.canRollback,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = KollaMotion.expandSpring(),
                expandFrom = Alignment.Top,
            ) + fadeIn(animationSpec = KollaMotion.fastTween()),
            exit = shrinkVertically(
                animationSpec = KollaMotion.expandSpring(),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(animationSpec = KollaMotion.fastTween()),
        ) {
            ActiveRowDetails(item = item, onOpenTweak = onOpenTweak)
        }
    }
}

@Composable
private fun RollbackStatusChip(status: TweakStatus) {
    if (status == TweakStatus.OFF) {
        val m = KollaTheme.colors.material
        BadgePill(
            text = "Выключено",
            container = m.surfaceContainerHigh,
            content = m.onSurfaceVariant,
        )
    } else {
        StatusChip(status)
    }
}

@Composable
private fun ActiveRowDetails(
    item: ActiveItem,
    onOpenTweak: () -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val spec = item.spec
    val fs = item.feature
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.extended.line)
        Spacer(Modifier.height(10.dp))
        Text(
            text = spec.description,
            style = MaterialTheme.typography.bodySmall,
            color = m.onSurfaceVariant,
        )
        val optionLines = savedOptionLines(spec, item.saved)
        if (optionLines.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            DetailSectionTitle("Сохранённые настройки")
            Spacer(Modifier.height(6.dp))
            KeyValueBlock(rows = optionLines)
        }
        if (fs.detail.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            DetailSectionTitle("Технические значения")
            Spacer(Modifier.height(6.dp))
            KeyValueBlock(rows = fs.detail)
        }
        val rows = rollbackPreviewRows(spec, item.saved, fs.detail)
        if (rows.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            DetailSectionTitle("Что изменится при откате")
            Spacer(Modifier.height(6.dp))
            DiffRows(rows = rows)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Обработчик твика вернёт значения, которые были до Kolla Tweaks. Полный список изменений появится в подтверждении.",
            style = MaterialTheme.typography.bodySmall,
            color = m.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        KollaTonalButton(
            text = "Открыть твик",
            onClick = onOpenTweak,
            modifier = Modifier.fillMaxWidth(),
            height = 44.dp,
        )
    }
}

@Composable
private fun DetailSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = KollaTheme.colors.material.onSurfaceVariant,
    )
}

@Composable
private fun KeyValueBlock(rows: List<Pair<String, String>>) {
    val colors = KollaTheme.colors
    val m = colors.material
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = m.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(thickness = 1.dp, color = colors.extended.line)
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = m.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = value,
                    style = KollaMono.value,
                    color = m.onSurface,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Backup actions + restore points
// ---------------------------------------------------------------------------------------------

@Composable
fun BackupActionsCard(
    lastExportLabel: String,
    onExport: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = m.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.extended.line),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BackupActionRow(
                icon = KollaIcons.Export,
                title = "Экспортировать копию",
                subtitle = lastExportLabel,
                tileContainer = m.primaryContainer,
                tileContent = m.onPrimaryContainer,
                onClick = onExport,
            )
            HorizontalDivider(
                thickness = 1.dp,
                color = colors.extended.line,
                modifier = Modifier.padding(start = 62.dp),
            )
            BackupActionRow(
                icon = KollaIcons.Import,
                title = "Импортировать из файла",
                subtitle = "Файл резервной копии Kolla Tweaks (.json)",
                tileContainer = m.secondaryContainer,
                tileContent = m.onSecondaryContainer,
                onClick = onImport,
            )
        }
    }
}

@Composable
private fun BackupActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tileContainer: Color,
    tileContent: Color,
    onClick: () -> Unit,
) {
    val m = KollaTheme.colors.material
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(tileContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tileContent,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = m.onSurface,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = KollaIcons.ChevronRight,
            contentDescription = null,
            tint = m.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun RestorePointsHeader(
    count: Int,
    limit: Int,
    canClear: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val m = KollaTheme.colors.material
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Точки восстановления",
                style = MaterialTheme.typography.titleMedium,
                color = m.onSurface,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = "Хранятся $count из $limit · создаются автоматически",
                style = KollaMono.meta,
                color = m.onSurfaceVariant,
            )
        }
        if (count > 0) {
            Spacer(Modifier.width(8.dp))
            KollaTextButton(
                text = "Очистить точки",
                onClick = onClear,
                enabled = canClear,
            )
        }
    }
}

@Composable
fun RestorePointsCard(
    points: List<RestorePoint>,
    actionEnabled: Boolean,
    onRestore: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = m.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.extended.line),
        tonalElevation = 0.dp,
    ) {
        if (points.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(
                    text = "Точек пока нет",
                    style = MaterialTheme.typography.titleSmall,
                    color = m.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Kolla создаст первую точку автоматически перед применением первого твика.",
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                points.forEachIndexed { index, point ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = colors.extended.line,
                            modifier = Modifier.padding(start = 58.dp),
                        )
                    }
                    RestorePointRow(
                        point = point,
                        actionEnabled = actionEnabled,
                        onRestore = onRestore,
                        onDelete = onDelete,
                    )
                }
            }
        }
    }
}

@Composable
private fun RestorePointRow(
    point: RestorePoint,
    actionEnabled: Boolean,
    onRestore: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    enabled = actionEnabled,
                    role = Role.Button,
                    onClickLabel = "Восстановить из точки",
                    onClick = { onRestore(point.id) },
                )
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(m.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KollaIcons.Restore,
                    contentDescription = null,
                    tint = m.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = point.reason.takeIf { it.isNotBlank() } ?: "Точка восстановления",
                    style = MaterialTheme.typography.titleSmall,
                    color = m.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (point.auto) {
                        BadgePill(
                            text = "авто",
                            container = m.surfaceContainerHigh,
                            content = m.onSurfaceVariant,
                            height = 18.dp,
                            border = BorderStroke(1.dp, ext.line),
                            textStyle = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                            ),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = restorePointSubtitle(point),
                        style = KollaMono.meta,
                        color = m.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
        }
        KollaCircleIconButton(
            icon = KollaIcons.Delete,
            contentDescription = "Удалить точку восстановления",
            onClick = { onDelete(point.id) },
            enabled = actionEnabled,
            modifier = Modifier.padding(end = 4.dp),
            contentColor = m.onSurfaceVariant,
        )
    }
}
