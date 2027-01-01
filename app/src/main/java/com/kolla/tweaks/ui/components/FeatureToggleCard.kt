package com.kolla.tweaks.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.core.model.UnavailableAction
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import com.kolla.tweaks.ui.BusyKind
import com.kolla.tweaks.ui.TweakCardUi
import com.kolla.tweaks.ui.TweakStatus
import com.kolla.tweaks.ui.formatTime
import com.kolla.tweaks.ui.restartTargetShort
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaTheme

/**
 * Callbacks of a [FeatureToggleCard]. All optional with no-op defaults so previews and secondary
 * screens (Root tools → Fullscreen AOD) can wire only what they need.
 */
data class TweakCardActions(
    val onToggleExpanded: () -> Unit = {},
    val onToggleEnabled: (Boolean) -> Unit = {},
    val onDraftChange: (TweakConfig) -> Unit = {},
    val onResetDraft: () -> Unit = {},
    val onApplyDraft: () -> Unit = {},
    val onRollback: () -> Unit = {},
    val onRetryApply: () -> Unit = {},
    val onOpenJournal: () -> Unit = {},
    /** Primary CTA of the «Недоступно» callout (grant scopes, open System, …). */
    val onUnavailableCta: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onOpenSystem: () -> Unit = {},
    val onRestart: (RestartTarget) -> Unit = {},
    val onColdReboot: () -> Unit = {},
)

/**
 * `FeatureToggleCard` — the core contract (design.md §4.2).
 *
 * Card: 24 dp radius, `surfaceContainerLow`, hairline border, no shadow, 4 dp semantic signal rail
 * on the leading edge. Header: 44 dp family tile, title, 2-line summary, 48 dp switch area
 * (spinner while busy). Badges: source, risk, single status chip, expand chevron. Expanded:
 * description, schema-driven options, attention callouts, rollback row, draft footer and optional
 * technical details. All state comes from [TweakCardUi]; all events go through [TweakCardActions].
 */
@Composable
fun FeatureToggleCard(
    ui: TweakCardUi,
    actions: TweakCardActions,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val shape = RoundedCornerShape(24.dp)
    val railState = when {
        ui.busy != null -> RailState.BUSY
        ui.rollbackFailed || ui.error != null -> RailState.ERROR
        ui.pendingRestart != null -> RailState.WARNING
        ui.checked && ui.applied -> RailState.ON
        else -> RailState.OFF
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = KollaMotion.expandSpring(),
                alignment = Alignment.TopStart,
            ),
        shape = shape,
        color = m.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.line),
        tonalElevation = 0.dp,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(start = 4.dp)) {
                TweakCardHeader(ui, actions)
                TweakBadgesRow(ui, actions)
                if (!ui.expanded) {
                    CollapsedAttention(ui, actions)
                    Spacer(Modifier.height(10.dp))
                }
                AnimatedVisibility(
                    visible = ui.expanded,
                    enter = expandVertically(
                        animationSpec = KollaMotion.expandSpring(),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(animationSpec = KollaMotion.fastTween()),
                    exit = shrinkVertically(
                        animationSpec = KollaMotion.expandSpring(),
                        shrinkTowards = Alignment.Top,
                    ) + fadeOut(animationSpec = KollaMotion.fastTween()),
                ) {
                    ExpandedContent(ui, actions)
                }
            }
            // 4 dp semantic signal rail over the leading edge, spanning the full (animated) card height.
            Box(modifier = Modifier.matchParentSize()) {
                SignalRail(
                    state = railState,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(4.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------------------------

@Composable
private fun TweakCardHeader(ui: TweakCardUi, actions: TweakCardActions) {
    val colors = KollaTheme.colors
    val m = colors.material
    val spec = ui.spec
    val interaction = remember { MutableInteractionSource() }
    val statusText = statusDescription(ui)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(bounded = false, radius = 18.dp),
                    onClickLabel = if (ui.expanded) "Свернуть" else "Развернуть",
                    onClick = actions.onToggleExpanded,
                )
                .semantics { stateDescription = statusText }
                .padding(end = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            FamilyTile(categoryId = spec.categoryId, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 1.dp),
            ) {
                Text(
                    text = spec.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = m.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = spec.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // 48 dp switch area: M3 Switch (52×32) or a 22 dp spinner while busy.
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            val busy = ui.busy
            if (busy == null) {
                Switch(
                    checked = ui.checked,
                    onCheckedChange = { target -> if (ui.canInteract) actions.onToggleEnabled(target) },
                    enabled = ui.canInteract,
                    colors = kollaSwitchColors(),
                    modifier = Modifier.semantics { contentDescription = "Твик ${spec.title}" },
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(22.dp)
                        .semantics {
                            contentDescription = if (busy == BusyKind.ROLLING_BACK) "Откат" else "Применяется"
                        },
                    strokeWidth = 2.5.dp,
                    color = m.primary,
                    trackColor = m.surfaceContainerHighest,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TweakBadgesRow(ui: TweakCardUi, actions: TweakCardActions) {
    val m = KollaTheme.colors.material
    val interaction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (ui.expanded) 180f else 0f,
        animationSpec = KollaMotion.fastTween(),
        label = "tweakChevron",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 2.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SourceBadge(ui.spec.backends)
            RiskBadge(ui.spec.risk)
            StatusChip(ui.status)
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(bounded = false, radius = 24.dp),
                    role = Role.Button,
                    onClickLabel = if (ui.expanded) "Свернуть" else "Развернуть",
                    onClick = actions.onToggleExpanded,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = KollaIcons.Chevron,
                contentDescription = if (ui.expanded) "Свернуть" else "Развернуть",
                tint = m.onSurfaceVariant,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
}

private fun statusDescription(ui: TweakCardUi): String = when (ui.status) {
    TweakStatus.APPLYING -> "Применяется"
    TweakStatus.ROLLING_BACK -> "Выполняется откат"
    TweakStatus.UNAVAILABLE -> "Недоступно: ${ui.unavailable ?: "нет условий"}"
    TweakStatus.ERROR -> "Ошибка: ${ui.error ?: "откат не завершён"}"
    TweakStatus.NEEDS_RESTART -> "Нужен перезапуск: ${restartTargetShort(ui.pendingRestart)}"
    TweakStatus.DRAFT_DIRTY -> "Есть изменения настроек"
    TweakStatus.APPLIED -> "Включено и проверено"
    TweakStatus.OFF -> if (ui.checked) "Включено, ожидает проверки" else "Выключено"
}

// ---------------------------------------------------------------------------------------------
// Collapsed attention rows (visible without expanding the card)
// ---------------------------------------------------------------------------------------------

@Composable
private fun CollapsedAttention(ui: TweakCardUi, actions: TweakCardActions) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended

    val pending = ui.pendingRestart
    if (pending != null) {
        CompactAttentionRow(
            icon = KollaIcons.Restart,
            iconTint = ext.warning,
            text = "Нужен перезапуск: ${restartTargetShort(pending)}",
            actionLabel = if (pending == RestartTarget.SOFT_REBOOT) "Перезагрузить" else "Перезапустить",
            onAction = { actions.onRestart(pending) },
        )
    }
    if (ui.rollbackFailed) {
        CompactAttentionRow(
            icon = KollaIcons.Error,
            iconTint = m.error,
            text = ui.error ?: "Откат не завершён. Значения могут остаться изменёнными.",
            actionLabel = "Повторить откат",
            onAction = actions.onRollback,
            actionEnabled = ui.canRollbackNow,
        )
    } else if (ui.error != null) {
        CompactAttentionRow(
            icon = KollaIcons.Error,
            iconTint = m.error,
            text = ui.error,
            actionLabel = "Журнал",
            onAction = actions.onOpenJournal,
        )
    }
    val unavailable = ui.unavailable
    if (unavailable != null) {
        val (label, action) = unavailableCta(ui, actions)
        CompactAttentionRow(
            icon = KollaIcons.Lock,
            iconTint = m.onSurfaceVariant,
            text = unavailable,
            actionLabel = label,
            onAction = action,
        )
    }
    val residual = ui.residual
    if (residual != null) {
        CompactAttentionRow(
            icon = KollaIcons.Info,
            iconTint = ext.info,
            text = residual,
            actionLabel = "Перезагрузить…",
            onAction = actions.onColdReboot,
        )
    }
}

/** Label + handler of the primary «Недоступно» CTA, identical in collapsed and expanded states. */
private fun unavailableCta(ui: TweakCardUi, actions: TweakCardActions): Pair<String, () -> Unit> =
    when (ui.unavailableAction) {
        UnavailableAction.GRANT_SCOPES -> "Выдать доступ" to actions.onUnavailableCta
        UnavailableAction.GRANT_ROOT -> "Как включить Root" to actions.onOpenSystem
        UnavailableAction.OPEN_VECTOR -> "Открыть «Система»" to actions.onOpenSystem
        UnavailableAction.NONE -> "Проверить снова" to actions.onRefresh
    }

@Composable
private fun CompactAttentionRow(
    icon: ImageVector,
    iconTint: Color,
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
    actionEnabled: Boolean = true,
) {
    val m = KollaTheme.colors.material
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 2.dp)
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = m.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        KollaTextButton(
            text = actionLabel,
            onClick = onAction,
            enabled = actionEnabled,
            color = m.primary,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Expanded content
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandedContent(ui: TweakCardUi, actions: TweakCardActions) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val spec = ui.spec
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        HorizontalDivider(thickness = 1.dp, color = ext.line)
        Spacer(Modifier.height(12.dp))

        // Description («Что изменится»)
        Text(
            text = "ЧТО ИЗМЕНИТСЯ",
            style = KollaMono.eyebrow.copy(fontSize = 9.5.sp, letterSpacing = 1.0.sp),
            color = m.onSurfaceVariant,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = spec.description,
            style = MaterialTheme.typography.bodyLarge,
            color = m.onSurface,
        )
        if (ui.status == TweakStatus.APPLIED && ui.verifiedAt != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = KollaIcons.Check,
                    contentDescription = null,
                    tint = m.primary,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Проверено в ${formatTime(ui.verifiedAt)}",
                    style = KollaMono.meta,
                    color = m.onSurfaceVariant,
                )
            }
        }

        // Options
        if (spec.options.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            SectionEyebrow("Опции")
            Spacer(Modifier.height(2.dp))
            OptionControls(
                options = spec.options,
                draft = ui.draft,
                enabled = ui.canInteract,
                onDraftChange = actions.onDraftChange,
            )
        }

        // Attention callouts (expanded, full text)
        val pending = ui.pendingRestart
        if (pending != null) {
            Spacer(Modifier.height(12.dp))
            val palette = bannerPalette(BannerTone.WARNING)
            InlineCallout(
                tone = BannerTone.WARNING,
                icon = KollaIcons.Restart,
                text = "Изменения записаны. Нужен перезапуск: ${restartTargetShort(pending)}. " +
                    "После перезапуска Kolla проверит, что твик применился.",
            ) {
                BannerActionButton(
                    text = if (pending == RestartTarget.SOFT_REBOOT) "Перезагрузить" else "Перезапустить",
                    onClick = { actions.onRestart(pending) },
                    container = palette.actionContainer,
                    content = palette.actionContent,
                )
            }
        }
        if (ui.rollbackFailed) {
            Spacer(Modifier.height(12.dp))
            val message = buildString {
                val base = ui.error
                if (base.isNullOrBlank()) {
                    append("Откат не завершён. Значения могут остаться изменёнными.")
                } else {
                    append(base)
                    if (!base.contains("Откат не завершён", ignoreCase = true)) {
                        append(" Откат не завершён. Значения могут остаться изменёнными.")
                    }
                }
            }
            InlineCallout(
                tone = BannerTone.ERROR,
                icon = KollaIcons.Error,
                text = message,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    BannerActionButton(
                        text = "Повторить откат",
                        onClick = actions.onRollback,
                        container = m.errorContainer,
                        content = m.onErrorContainer,
                        enabled = ui.canRollbackNow,
                    )
                    KollaTextButton(
                        text = "Журнал",
                        onClick = actions.onOpenJournal,
                        color = m.error,
                    )
                }
            }
        } else if (ui.error != null) {
            Spacer(Modifier.height(12.dp))
            val message = buildString {
                append(ui.error)
                if (!ui.error.contains("автоматически", ignoreCase = true)) {
                    append(" Изменения отменены автоматически.")
                }
            }
            InlineCallout(
                tone = BannerTone.ERROR,
                icon = KollaIcons.Error,
                text = message,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    KollaTextButton(
                        text = "Повторить",
                        onClick = actions.onRetryApply,
                        enabled = ui.canInteract,
                    )
                    KollaTextButton(
                        text = "Журнал",
                        onClick = actions.onOpenJournal,
                        color = m.onSurfaceVariant,
                    )
                }
            }
        }
        val unavailable = ui.unavailable
        if (unavailable != null) {
            Spacer(Modifier.height(12.dp))
            val message = if (ui.checked) {
                "$unavailable Конфигурация сохранена, но не активна: твик включится после устранения причины."
            } else {
                unavailable
            }
            InlineCallout(
                tone = BannerTone.NEUTRAL,
                icon = KollaIcons.Lock,
                text = message,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (ui.unavailableAction != UnavailableAction.NONE) {
                        val (label, action) = unavailableCta(ui, actions)
                        BannerActionButton(
                            text = label,
                            onClick = action,
                            container = m.surfaceContainerLow,
                            content = m.onSurface,
                            border = BorderStroke(1.dp, ext.lineStrong),
                        )
                    }
                    KollaTextButton(
                        text = "Проверить снова",
                        onClick = actions.onRefresh,
                    )
                }
            }
        }
        if (ui.safeMode && unavailable == null) {
            Spacer(Modifier.height(12.dp))
            InlineCallout(
                tone = BannerTone.NEUTRAL,
                icon = KollaIcons.Lock,
                text = "Безопасный режим: применение и изменение настроек заблокированы. " +
                    "Откат остаётся доступным в разделе «Откат».",
            )
        }
        val residual = ui.residual
        if (residual != null) {
            Spacer(Modifier.height(12.dp))
            InlineCallout(
                tone = BannerTone.INFO,
                icon = KollaIcons.Info,
                text = residual,
            ) {
                KollaTextButton(
                    text = "Перезагрузить устройство",
                    onClick = actions.onColdReboot,
                )
            }
        }

        // Rollback row (retry for rollbackFailed lives in its error callout above)
        if (ui.canRollback && !ui.rollbackFailed) {
            Spacer(Modifier.height(12.dp))
            KollaTonalButton(
                text = "Откатить",
                onClick = actions.onRollback,
                enabled = ui.canRollbackNow,
                icon = KollaIcons.RollbackAction,
                height = 46.dp,
            )
        }

        // Draft footer: last block before technical details
        if (ui.draftDirty) {
            Spacer(Modifier.height(12.dp))
            DraftFooter(ui, actions)
        }

        // Technical details (opt-in via Settings → «Показывать технические идентификаторы»)
        if (ui.showTechnicalIds) {
            Spacer(Modifier.height(12.dp))
            TechnicalDetails(ui)
        }
    }
}

@Composable
private fun SectionEyebrow(text: String) {
    val m = KollaTheme.colors.material
    val ext = KollaTheme.colors.extended
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text.uppercase(),
            style = KollaMono.eyebrow.copy(fontSize = 9.5.sp, letterSpacing = 1.0.sp),
            color = m.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        HorizontalDivider(modifier = Modifier.weight(1f), thickness = 1.dp, color = ext.line)
    }
}

@Composable
private fun DraftFooter(ui: TweakCardUi, actions: TweakCardActions) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ext.infoContainer,
    ) {
        Column(modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = KollaIcons.Edit,
                    contentDescription = null,
                    tint = ext.onInfoContainer,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Есть изменения",
                    style = MaterialTheme.typography.titleSmall,
                    color = ext.onInfoContainer,
                    modifier = Modifier.weight(1f),
                )
                KollaTextButton(
                    text = "Сбросить",
                    onClick = actions.onResetDraft,
                    color = ext.onInfoContainer,
                )
            }
            KollaPrimaryButton(
                text = if (ui.checked) "Применить изменения" else "Включить с этими настройками",
                onClick = actions.onApplyDraft,
                modifier = Modifier.fillMaxWidth(),
                enabled = ui.canApplyDraft,
                height = 46.dp,
            )
        }
    }
}

@Composable
private fun TechnicalDetails(ui: TweakCardUi) {
    val colors = KollaTheme.colors
    val m = colors.material
    val spec = ui.spec
    var open by rememberSaveable(spec.id) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(bounded = false, radius = 14.dp),
                    role = Role.Button,
                    onClickLabel = if (open) "Скрыть технические детали" else "Показать технические детали",
                    onClick = { open = !open },
                )
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Технические детали",
                style = KollaMono.meta,
                color = m.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = KollaIcons.Chevron,
                contentDescription = null,
                tint = m.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = if (open) 180f else 0f },
            )
        }
        if (open) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = m.surfaceContainer,
            ) {
                SelectionContainer {
                    Column(modifier = Modifier.padding(10.dp)) {
                        TechLine("id", spec.id)
                        ui.lastTxId?.let { TechLine("tx", it) }
                        ui.detail.forEach { (key, value) -> TechLine(key, value) }
                        if (ui.detail.isEmpty() && ui.lastTxId == null) {
                            Text(
                                text = "Значения появятся после первого применения.",
                                style = KollaMono.meta,
                                color = m.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TechLine(key: String, value: String) {
    val m = KollaTheme.colors.material
    Text(
        text = "$key = $value",
        style = KollaMono.value,
        color = m.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 2.dp),
    )
}
