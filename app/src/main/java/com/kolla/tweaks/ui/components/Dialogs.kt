package com.kolla.tweaks.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kolla.tweaks.ui.ConfirmKind
import com.kolla.tweaks.ui.ConfirmRequest
import com.kolla.tweaks.ui.ConfirmTone
import com.kolla.tweaks.ui.DiffRow
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaShapes
import com.kolla.tweaks.ui.theme.KollaTheme

/**
 * Custom confirmation dialog (design.md §4.6). Not an AlertDialog: Russian action labels are long
 * and the body carries diff rows, badges, a restart line, warning banners and an optional required
 * risk checkbox. Actions are pinned at the bottom while the body scrolls.
 *
 * No state changes happen until the primary button is pressed; back / outside tap = cancel.
 */
@Composable
fun KollaConfirmDialog(
    request: ConfirmRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    var riskChecked by remember(request) { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val maxHeight = (configuration.screenHeightDp.dp - 64.dp).coerceAtLeast(280.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight),
                shape = KollaShapes.dialog,
                color = m.surfaceContainerLow,
                border = BorderStroke(1.dp, ext.line),
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        ConfirmHeader(request)
                        if (request.rows.isNotEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = request.rowsTitle ?: "Что изменится",
                                style = MaterialTheme.typography.labelMedium,
                                color = m.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                            DiffRows(rows = request.rows, maxRows = 3)
                        }
                        if (request.summary.isNotEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            SummaryRows(rows = request.summary)
                        }
                        if (!request.restartNote.isNullOrBlank()) {
                            Spacer(Modifier.height(12.dp))
                            DialogNote(
                                icon = KollaIcons.Restart,
                                text = request.restartNote,
                                tint = ext.warning,
                                container = ext.warnWash,
                                border = ext.warnBorder,
                            )
                        }
                        if (!request.warning.isNullOrBlank()) {
                            Spacer(Modifier.height(12.dp))
                            DialogNote(
                                icon = KollaIcons.Warning,
                                text = request.warning,
                                tint = ext.warning,
                                container = ext.warnWash,
                                border = ext.warnBorder,
                            )
                        }
                        if (!request.residualNote.isNullOrBlank()) {
                            Spacer(Modifier.height(12.dp))
                            DialogNote(
                                icon = KollaIcons.Info,
                                text = request.residualNote,
                                tint = ext.info,
                                container = m.surfaceContainerHigh,
                                border = ext.line,
                            )
                        }
                        if (!request.note.isNullOrBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = request.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = m.onSurfaceVariant,
                            )
                        }
                        if (request.requireRiskCheckbox) {
                            Spacer(Modifier.height(14.dp))
                            RiskCheckRow(
                                checked = riskChecked,
                                onCheckedChange = { riskChecked = it },
                                label = request.checkboxLabel,
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    val primaryEnabled = !request.requireRiskCheckbox || riskChecked
                    val (container, content) = when (request.tone) {
                        ConfirmTone.WARNING -> ext.warning to ext.onWarning
                        ConfirmTone.DESTRUCTIVE -> m.error to m.onError
                        ConfirmTone.PRIMARY, ConfirmTone.INFO, ConfirmTone.NEUTRAL -> m.primary to m.onPrimary
                    }
                    KollaPrimaryButton(
                        text = request.primaryLabel,
                        onClick = { if (primaryEnabled) onConfirm() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = primaryEnabled,
                        containerColor = container,
                        contentColor = content,
                    )
                    KollaTextButton(
                        text = request.secondaryLabel,
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                        color = m.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConfirmHeader(request: ConfirmRequest) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended

    val tile: @Composable () -> Unit = {
        if (request.familyId != null) {
            FamilyTile(
                categoryId = request.familyId,
                size = 48.dp,
                icon = request.icon ?: categoryIcon(request.familyId),
            )
        } else {
            val (container, content) = when (request.tone) {
                ConfirmTone.PRIMARY -> m.primaryContainer to m.onPrimaryContainer
                ConfirmTone.WARNING -> ext.warningContainer to ext.onWarningContainer
                ConfirmTone.DESTRUCTIVE -> m.errorContainer to m.onErrorContainer
                ConfirmTone.INFO -> ext.infoContainer to ext.onInfoContainer
                ConfirmTone.NEUTRAL -> m.surfaceContainerHighest to m.onSurfaceVariant
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(container),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = request.icon ?: defaultDialogIcon(request.kind),
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        tile()
        Spacer(Modifier.height(14.dp))
        Text(
            text = request.title,
            style = MaterialTheme.typography.headlineSmall,
            color = m.onSurface,
        )
        if (!request.body.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = request.body,
                style = MaterialTheme.typography.bodyMedium,
                color = m.onSurfaceVariant,
            )
        }
        if (request.backends.isNotEmpty() || request.risk != null) {
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (request.backends.isNotEmpty()) SourceBadge(request.backends)
                if (request.risk != null) RiskBadge(request.risk)
            }
        }
    }
}

private fun defaultDialogIcon(kind: ConfirmKind): ImageVector = when (kind) {
    ConfirmKind.RESTART, ConfirmKind.SOFT_REBOOT -> KollaIcons.Restart
    ConfirmKind.COLD_REBOOT -> KollaIcons.Power
    ConfirmKind.DISABLE_ALL, ConfirmKind.SAFE_MODE -> KollaIcons.Rollback
    ConfirmKind.ROLLBACK -> KollaIcons.RollbackAction
    ConfirmKind.CLEAR_JOURNAL, ConfirmKind.CLEAR_RESTORE_POINTS -> KollaIcons.Delete
    ConfirmKind.RESTORE_POINT -> KollaIcons.Restore
    ConfirmKind.APPLY_OPTIONS -> KollaIcons.Edit
    else -> KollaIcons.Check
}

@Composable
private fun DialogNote(
    icon: ImageVector,
    text: String,
    tint: Color,
    container: Color,
    border: Color,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = BorderStroke(1.dp, border),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = KollaTheme.colors.material.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Required high-risk checkbox row: the whole 48 dp row is toggleable with `Role.Checkbox`. */
@Composable
private fun RiskCheckRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
) {
    val m = KollaTheme.colors.material
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (checked) m.primaryContainer.copy(alpha = 0.45f) else m.surfaceContainerHigh)
            .toggleable(
                value = checked,
                enabled = true,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = m.primary,
                checkmarkColor = m.onPrimary,
                uncheckedColor = m.outline,
            ),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = m.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Diff table (design.md §4.7): nested `surfaceContainer` block, 16 dp radius, rows «label /
 * before → after» with monospace values. Long values wrap via FlowRow, never scroll horizontally.
 * Rows beyond [maxRows] collapse into «и ещё N».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiffRows(
    rows: List<DiffRow>,
    modifier: Modifier = Modifier,
    maxRows: Int = Int.MAX_VALUE,
) {
    if (rows.isEmpty()) return
    val colors = KollaTheme.colors
    val m = colors.material
    val visible = if (maxRows == Int.MAX_VALUE) rows else rows.take(maxRows)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = m.surfaceContainer,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            visible.forEachIndexed { index, row ->
                if (index > 0) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(thickness = 1.dp, color = colors.extended.line)
                    Spacer(Modifier.height(8.dp))
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = m.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(3.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = row.from,
                            style = KollaMono.value,
                            color = m.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = KollaIcons.ArrowForward,
                            contentDescription = "изменится на",
                            tint = m.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .size(14.dp),
                        )
                        Text(
                            text = row.to,
                            style = KollaMono.value.copy(fontWeight = FontWeight.SemiBold),
                            color = m.primary,
                        )
                    }
                }
            }
            val hidden = rows.size - visible.size
            if (hidden > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "и ещё $hidden",
                    style = MaterialTheme.typography.labelSmall,
                    color = m.onSurfaceVariant,
                )
            }
        }
    }
}

/** Key/value summary block used by global reset, safe mode and restore point dialogs. */
@Composable
fun SummaryRows(
    rows: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    val colors = KollaTheme.colors
    val m = colors.material
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = m.surfaceContainer,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelMedium,
                        color = m.onSurface,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Bottom sheet wrapper
// ---------------------------------------------------------------------------------------------

/**
 * Modal bottom sheet with the Kolla look: 30 dp top corners, `surfaceContainerLow`, custom 36×4 dp
 * drag handle, 40 % / 60 % scrim and `navigationBarsPadding() + 20 dp` bottom padding. Pass content
 * as a regular [ColumnScope] lambda (weight / verticalScroll work as expected).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KollaBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = KollaTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = KollaShapes.sheet,
        containerColor = colors.material.surfaceContainerLow,
        contentColor = colors.material.onSurface,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = if (colors.isDark) 0.6f else 0.4f),
        dragHandle = { KollaSheetDragHandle() },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            content = content,
        )
    }
}

@Composable
fun KollaSheetDragHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 4.dp)
                .clip(RoundedCornerShape(50))
                .background(KollaTheme.colors.material.outlineVariant),
        )
    }
}

/** Sheet header: title `titleLarge`, optional subtitle, optional trailing action (e.g. «Сбросить»). */
@Composable
fun KollaSheetHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val m = KollaTheme.colors.material
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = m.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) trailing()
    }
}
