package com.kolla.tweaks.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.feature.OptionSpec
import com.kolla.tweaks.feature.TweakConfig
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme
import kotlin.math.roundToInt

/**
 * Schema-driven option controls (design.md §4.2): Toggle rows and integer Slider rows.
 * Stateless: the current draft and a single `onDraftChange` callback come from the caller.
 */

/** Human value of an option inside diffs and dialogs: «включено» / «выключено» / «100%». */
fun formatOptionValue(option: OptionSpec, config: TweakConfig): String = when (option) {
    is OptionSpec.Toggle -> if (config.bool(option.key, option.default)) "включено" else "выключено"
    is OptionSpec.SliderInt -> TweakConfig.format(option, config.int(option.key, option.default))
}

/** Readable switch palette: checked track = primary, disabled states stay legible (never ghosted). */
@Composable
fun kollaSwitchColors(): SwitchColors {
    val colors = KollaTheme.colors
    val m = colors.material
    return SwitchDefaults.colors(
        checkedThumbColor = m.onPrimary,
        checkedTrackColor = m.primary,
        checkedBorderColor = Color.Transparent,
        checkedIconColor = m.onPrimary,
        uncheckedThumbColor = m.outline,
        uncheckedTrackColor = m.surfaceContainerHighest,
        uncheckedBorderColor = m.outline,
        uncheckedIconColor = m.outline,
        disabledCheckedThumbColor = m.onSurface.copy(alpha = 0.62f),
        disabledCheckedTrackColor = m.surfaceContainerHighest,
        disabledCheckedBorderColor = m.outlineVariant,
        disabledCheckedIconColor = m.onSurfaceVariant,
        disabledUncheckedThumbColor = m.onSurfaceVariant,
        disabledUncheckedTrackColor = m.surfaceContainer,
        disabledUncheckedBorderColor = m.outlineVariant,
        disabledUncheckedIconColor = m.onSurfaceVariant,
    )
}

/**
 * Renders all options of a spec in declaration order. Dividers separate rows; nothing is grouped
 * into its own card, as required by the design.
 */
@Composable
fun OptionControls(
    options: List<OptionSpec>,
    draft: TweakConfig,
    enabled: Boolean,
    onDraftChange: (TweakConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val dividerColor = KollaTheme.colors.material.outlineVariant.copy(alpha = 0.6f)
    Column(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            if (index > 0) {
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
            }
            when (option) {
                is OptionSpec.Toggle -> ToggleOptionRow(
                    option = option,
                    checked = draft.bool(option.key, option.default),
                    enabled = enabled,
                    onCheckedChange = { onDraftChange(draft.withBoolean(option.key, it)) },
                )
                is OptionSpec.SliderInt -> SliderOptionRow(
                    option = option,
                    value = draft.int(option.key, option.default),
                    enabled = enabled,
                    onValueChange = { onDraftChange(draft.withInt(option.key, it)) },
                    onResetDefault = { onDraftChange(draft.withInt(option.key, option.default)) },
                )
            }
        }
    }
}

/** Toggle option: whole 56 dp row is toggleable with `Role.Switch`; the switch itself is passive. */
@Composable
fun ToggleOptionRow(
    option: OptionSpec.Toggle,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val m = KollaTheme.colors.material
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = option.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) m.onSurface else m.onSurfaceVariant,
            )
            if (!option.description.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = option.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = kollaSwitchColors(),
        )
    }
}

private fun sliderSteps(option: OptionSpec.SliderInt): Int {
    if (option.step <= 0) return 0
    val intervals = (option.max - option.min) / option.step
    return (intervals - 1).coerceAtLeast(0)
}

/** Integer slider option: title + description, mono value pill, snapped M3 slider, default reset. */
@Composable
fun SliderOptionRow(
    option: OptionSpec.SliderInt,
    value: Int,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onResetDefault: (() -> Unit)? = null,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val formatted = TweakConfig.format(option, value)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = option.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) m.onSurface else m.onSurfaceVariant,
                )
                if (!option.description.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = option.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = m.surfaceContainerHigh,
            ) {
                Text(
                    text = formatted,
                    style = KollaMono.value,
                    color = if (enabled) m.primary else m.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = { raw ->
                val rounded = raw.roundToInt().coerceIn(option.min, option.max)
                onValueChange(TweakConfig.snapToStep(rounded, option))
            },
            valueRange = option.min.toFloat()..option.max.toFloat(),
            steps = sliderSteps(option),
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = m.primary,
                activeTrackColor = m.primary,
                activeTickColor = m.primary,
                inactiveTrackColor = m.surfaceContainerHighest,
                inactiveTickColor = m.outlineVariant,
                disabledThumbColor = m.outline,
                disabledActiveTrackColor = m.outline,
                disabledActiveTickColor = m.outline,
                disabledInactiveTrackColor = m.outlineVariant.copy(alpha = 0.5f),
                disabledInactiveTickColor = m.outlineVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "${option.title}: $formatted" },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = TweakConfig.format(option, option.min),
                style = KollaMono.meta,
                color = m.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            if (onResetDefault != null && value != option.default) {
                TextButton(
                    onClick = onResetDefault,
                    enabled = enabled,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.height(40.dp),
                ) {
                    Text(
                        text = "По умолчанию · ${TweakConfig.format(option, option.default)}",
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Box(modifier = Modifier.width(1.dp))
            Text(
                text = TweakConfig.format(option, option.max),
                style = KollaMono.meta,
                color = m.onSurfaceVariant,
            )
        }
    }
}
