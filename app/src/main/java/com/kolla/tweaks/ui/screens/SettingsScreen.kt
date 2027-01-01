package com.kolla.tweaks.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.components.BannerTone
import com.kolla.tweaks.ui.components.BrandMark
import com.kolla.tweaks.ui.components.InlineCallout
import com.kolla.tweaks.ui.components.KollaFilterPill
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.KollaTextButton
import com.kolla.tweaks.ui.components.KollaTopBar
import com.kolla.tweaks.ui.components.SectionHeader
import com.kolla.tweaks.ui.components.kollaSwitchColors
import com.kolla.tweaks.ui.formatDateTime
import com.kolla.tweaks.ui.screens.system.MonoInfoRow
import com.kolla.tweaks.ui.screens.system.SystemCard
import com.kolla.tweaks.ui.screens.system.SystemDivider
import com.kolla.tweaks.ui.screens.system.ToneTile
import com.kolla.tweaks.ui.snapshotCount
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.ThemeMode
import com.kolla.tweaks.ui.theme.kollaPressScale

/**
 * Настройки tab (dock destination 5): «Внешний вид» (theme SYSTEM / LIGHT / DARK, dynamic colour is
 * intentionally off), «Твики» (show technical ids), «Хранилище и копии» (restore point limit
 * 5/10/20, usage info, last backup time, export/import shortcuts that open the Rollback tab,
 * clearing restore points) and «О приложении» (version, package, target build, disclaimer,
 * licenses). Lists end with 112 dp bottom padding for the floating dock.
 */
@Composable
fun SettingsScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val engine = state.engine
    Column(modifier = modifier.fillMaxSize()) {
        KollaTopBar(
            title = "Настройки",
            subtitle = "Kolla Tweaks 2.0.0",
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "appearance_header") {
                SectionHeader(
                    title = "Внешний вид",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item(key = "appearance_card") {
                AppearanceCard(
                    themeMode = state.themeMode,
                    onThemeChange = vm::setThemeMode,
                )
            }
            item(key = "tweaks_header") {
                SectionHeader(
                    title = "Твики",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item(key = "tweaks_card") {
                TechnicalIdsCard(
                    checked = state.showTechnicalIds,
                    onCheckedChange = vm::setShowTechnicalIds,
                )
            }
            item(key = "storage_header") {
                SectionHeader(
                    title = "Хранилище и копии",
                    countText = snapshotCount(engine.restorePoints.size),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item(key = "limit_card") {
                RestoreLimitCard(
                    limit = engine.restorePointLimit,
                    count = engine.restorePoints.size,
                    onLimitChange = vm::setRestorePointLimit,
                )
            }
            item(key = "backup_card") {
                BackupNavCard(
                    lastBackupAt = state.lastBackupAt,
                    restorePointCount = engine.restorePoints.size,
                    onExport = vm::openRollback,
                    onImport = vm::openRollback,
                    onClearRestorePoints = vm::clearRestorePoints,
                )
            }
            item(key = "about_header") {
                SectionHeader(
                    title = "О приложении",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item(key = "about_card") {
                AboutCard()
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Внешний вид
// ---------------------------------------------------------------------------------------------

@Composable
private fun AppearanceCard(
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Text(
                text = "Тема оформления",
                style = MaterialTheme.typography.titleSmall,
                color = m.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Применяется сразу во всём приложении.",
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            ThemeMode.entries.forEachIndexed { index, mode ->
                if (index > 0) {
                    SystemDivider(startInset = 4.dp)
                }
                ThemeOptionRow(
                    mode = mode,
                    selected = mode == themeMode,
                    onSelect = { onThemeChange(mode) },
                )
            }
            Spacer(Modifier.height(8.dp))
            InlineCallout(
                tone = BannerTone.INFO,
                icon = KollaIcons.Info,
                text = "Динамическая палитра Material You намеренно отключена: цвета статусов и рисков не должны зависеть от обоев.",
            )
        }
    }
}

@Composable
private fun ThemeOptionRow(
    mode: ThemeMode,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val m = KollaTheme.colors.material
    val description = when (mode) {
        ThemeMode.SYSTEM -> "Как в системе: светлая или тёмная"
        ThemeMode.LIGHT -> "Тёплая бумага и тёмный текст"
        ThemeMode.DARK -> "Глубокий зелёно-чёрный фон"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = m.primary,
                unselectedColor = m.outline,
            ),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mode.label,
                style = MaterialTheme.typography.titleSmall,
                color = m.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Твики
// ---------------------------------------------------------------------------------------------

@Composable
private fun TechnicalIdsCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val m = KollaTheme.colors.material
    SystemCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Показывать технические идентификаторы",
                    style = MaterialTheme.typography.titleSmall,
                    color = m.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "ID твиков, ключи настроек и значения baseline в карточках твиков.",
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = kollaSwitchColors(),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Хранилище и копии
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RestoreLimitCard(
    limit: Int,
    count: Int,
    onLimitChange: (Int) -> Unit,
) {
    val m = KollaTheme.colors.material
    val options = remember(limit) { (listOf(5, 10, 20) + limit).distinct().sorted() }
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Text(
                text = "Лимит точек восстановления",
                style = MaterialTheme.typography.titleSmall,
                color = m.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Сколько последних снимков хранить. Старые удаляются автоматически.",
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Text(
                    text = "Хранить:",
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                options.forEach { n ->
                    KollaFilterPill(
                        text = n.toString(),
                        selected = limit == n,
                        onClick = { onLimitChange(n) },
                        role = Role.RadioButton,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Точки восстановления хранятся $count из $limit · создаются автоматически",
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BackupNavCard(
    lastBackupAt: Long?,
    restorePointCount: Int,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onClearRestorePoints: () -> Unit,
) {
    val m = KollaTheme.colors.material
    val lastBackupLabel = lastBackupAt?.let { "Последняя копия: ${formatDateTime(it)}" } ?: "Ещё не экспортировали"
    SystemCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsNavRow(
                icon = KollaIcons.Export,
                title = "Экспортировать копию",
                supporting = lastBackupLabel,
                onClick = onExport,
            )
            SystemDivider(startInset = 62.dp)
            SettingsNavRow(
                icon = KollaIcons.Import,
                title = "Импортировать из файла",
                supporting = "Из JSON-копии. Откроется раздел «Откат и копии».",
                onClick = onImport,
            )
            if (restorePointCount > 0) {
                SystemDivider()
                KollaTextButton(
                    text = "Очистить точки восстановления",
                    onClick = onClearRestorePoints,
                    icon = KollaIcons.Delete,
                    color = m.error,
                    modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    supporting: String,
    onClick: () -> Unit,
) {
    val m = KollaTheme.colors.material
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .kollaPressScale(interaction, KollaMotion.PressScale)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, radius = 24.dp),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = 12.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToneTile(
            icon = icon,
            container = m.secondaryContainer,
            content = m.onSecondaryContainer,
            size = 38.dp,
        )
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = m.onSurface,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = KollaIcons.ChevronRight,
            contentDescription = null,
            tint = m.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// О приложении
// ---------------------------------------------------------------------------------------------

@Composable
private fun AboutCard() {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(size = 44.dp, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kolla Tweaks",
                        style = MaterialTheme.typography.titleLarge,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = "Версия 2.0.0 · com.kolla.tweaks",
                        style = KollaMono.meta,
                        color = m.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Личный твикер для iQOO Neo10 (OriginOS 7 / Android 17): Root-твики и Vector-хуки " +
                    "с проверкой применения, журналом и откатом.",
                style = MaterialTheme.typography.bodyMedium,
                color = m.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = m.surfaceContainer,
                border = BorderStroke(1.dp, ext.line),
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    MonoInfoRow(label = "Пакет", value = "com.kolla.tweaks")
                    MonoInfoRow(label = "Версия", value = "2.0.0")
                    MonoInfoRow(label = "Цель", value = KollaCatalog.TARGET_BUILD)
                    MonoInfoRow(label = "Устройство", value = KollaCatalog.TARGET_DEVICE)
                }
            }
            Spacer(Modifier.height(12.dp))
            InlineCallout(
                tone = BannerTone.WARNING,
                icon = KollaIcons.Info,
                text = "Личный твикер. Root временный и теряется после перезагрузки; перед экспериментами делайте резервную копию.",
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Лицензии и благодарности",
                style = MaterialTheme.typography.titleSmall,
                color = m.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            LicenseRow("OriginHooks", "MIT · Copyright (c) 2026 Doctor1911 — адаптированные порты хуков")
            LicenseRow("libxposed API 102", "Apache-2.0 · api, service, interface")
            LicenseRow("Шрифты Onest и JetBrains Mono", "SIL Open Font License 1.1")
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Полные тексты лицензий — в NOTICE.md и assets/licenses.",
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LicenseRow(name: String, text: String) {
    val m = KollaTheme.colors.material
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            color = m.onSurface,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = m.onSurfaceVariant,
        )
    }
}
