package com.kolla.tweaks.ui.screens.rollback

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.core.model.ImportPreview
import com.kolla.tweaks.ui.components.BannerTone
import com.kolla.tweaks.ui.components.DiffRows
import com.kolla.tweaks.ui.components.InlineCallout
import com.kolla.tweaks.ui.components.KollaBottomSheet
import com.kolla.tweaks.ui.components.KollaPrimaryButtonFullWidth
import com.kolla.tweaks.ui.components.KollaSheetHeader
import com.kolla.tweaks.ui.components.KollaTextButton
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.StatusBanner
import com.kolla.tweaks.ui.components.SummaryRows
import com.kolla.tweaks.ui.components.kollaSwitchColors
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.formatBackupSize
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.importDiffRows
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.importNeedsSoftReboot
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.importSourceLine
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.importSummaryRows
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.tweakCount

/**
 * ExportSheet and ImportPreviewSheet of the Rollback centre (design.md §2.5 #6/#7, §4.6).
 * Both are stateless sheets over [KollaBottomSheet]; the screen owns SAF launches and IO.
 */

// ---------------------------------------------------------------------------------------------
// ExportSheet
// ---------------------------------------------------------------------------------------------

@Composable
fun ExportSheet(
    enabledCount: Int,
    configuredCount: Int,
    sizeBytes: Int,
    includeJournal: Boolean,
    onIncludeJournalChange: (Boolean) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val m = KollaTheme.colors.material
    KollaBottomSheet(onDismissRequest = onDismiss, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            KollaSheetHeader(title = "Экспортировать резервную копию")
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                if (enabledCount == 0) {
                    Text(
                        text = "Пока нет включённых твиков — копия сохранит текущие настройки.",
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                SummaryRows(
                    rows = listOf(
                        "Твиков в копии" to tweakCount(configuredCount),
                        "Размер файла" to formatBackupSize(sizeBytes),
                    ),
                )
                Spacer(Modifier.height(10.dp))
                JournalToggleRow(
                    checked = includeJournal,
                    onCheckedChange = onIncludeJournalChange,
                )
                Spacer(Modifier.height(10.dp))
                InlineCallout(
                    tone = BannerTone.INFO,
                    icon = KollaIcons.Info,
                    text = "Файл сохраняется через системный выбор места. Точки восстановления остаются на устройстве.",
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp),
        ) {
            KollaPrimaryButtonFullWidth(
                text = "Сохранить файл…",
                onClick = onSave,
                icon = KollaIcons.Export,
            )
            KollaTextButton(
                text = "Отмена",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                color = m.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun JournalToggleRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val m = KollaTheme.colors.material
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(m.surfaceContainer)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Добавить журнал действий",
                style = MaterialTheme.typography.titleSmall,
                color = m.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "В журнале могут быть имена пакетов и технические идентификаторы",
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = kollaSwitchColors(),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// ImportPreviewSheet
// ---------------------------------------------------------------------------------------------

@Composable
fun ImportPreviewSheet(
    preview: ImportPreview?,
    localError: String?,
    busy: Boolean,
    safeMode: Boolean,
    onApply: (ImportPreview) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val m = KollaTheme.colors.material
    val fatalError = when {
        localError != null -> localError
        preview != null && !preview.valid -> preview.error ?: "Файл не прошёл проверку."
        else -> null
    }
    KollaBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            KollaSheetHeader(title = "Восстановить из копии?")
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                if (fatalError != null) {
                    StatusBanner(
                        tone = BannerTone.ERROR,
                        icon = KollaIcons.Warning,
                        title = "Не удалось прочитать копию",
                        body = fatalError,
                    )
                    preview?.let { p ->
                        importSourceLine(p)?.let { line ->
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = line,
                                style = KollaMono.meta,
                                color = m.onSurfaceVariant,
                            )
                        }
                    }
                } else if (preview != null) {
                    importSourceLine(preview)?.let { line ->
                        Text(
                            text = line,
                            style = KollaMono.meta,
                            color = m.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    if (preview.warnings.isNotEmpty()) {
                        WarningBlock(title = "Предупреждения", lines = preview.warnings)
                        Spacer(Modifier.height(10.dp))
                    }
                    SummaryRows(rows = importSummaryRows(preview))
                    val rows = importDiffRows(preview)
                    if (rows.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Что изменится",
                            style = MaterialTheme.typography.labelMedium,
                            color = m.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        DiffRows(rows = rows)
                    } else {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Настройки уже совпадают с копией — изменений нет.",
                            style = MaterialTheme.typography.bodySmall,
                            color = m.onSurfaceVariant,
                        )
                    }
                    if (importNeedsSoftReboot(preview)) {
                        Spacer(Modifier.height(10.dp))
                        InlineCallout(
                            tone = BannerTone.WARNING,
                            icon = KollaIcons.Restart,
                            text = "После восстановления Fullscreen AOD Android мягко перезагрузится (20–40 секунд). Root и Vector сохранятся.",
                        )
                    }
                    if (safeMode) {
                        Spacer(Modifier.height(10.dp))
                        InlineCallout(
                            tone = BannerTone.WARNING,
                            icon = KollaIcons.Lock,
                            text = "Безопасный режим включён. Восстановление из копии недоступно — сначала выйдите из безопасного режима.",
                        )
                    }
                    if (busy) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = m.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Восстанавливаю из копии…",
                                style = MaterialTheme.typography.bodySmall,
                                color = m.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Перед восстановлением Kolla создаст точку восстановления. Если проверка не пройдёт, изменения отменятся автоматически.",
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp),
        ) {
            if (fatalError != null) {
                // Fatal schema/size/parse errors: nothing can be applied, only close.
                KollaPrimaryButtonFullWidth(
                    text = "Закрыть",
                    onClick = onDismiss,
                )
            } else if (preview != null) {
                KollaPrimaryButtonFullWidth(
                    text = "Восстановить",
                    onClick = { onApply(preview) },
                    enabled = preview.valid && !busy && !safeMode,
                    icon = KollaIcons.Restore,
                )
                KollaTextButton(
                    text = "Отмена",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    color = m.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WarningBlock(title: String, lines: List<String>) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ext.warnWash,
        border = BorderStroke(1.dp, ext.warnBorder),
        tonalElevation = 0.dp,
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = KollaIcons.Warning,
                contentDescription = null,
                tint = ext.warning,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = m.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                lines.forEach { line ->
                    Text(
                        text = "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}
