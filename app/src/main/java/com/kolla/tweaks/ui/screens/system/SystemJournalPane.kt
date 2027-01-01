package com.kolla.tweaks.ui.screens.system

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.JournalKind
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.ui.AppUiState
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.SystemPane
import com.kolla.tweaks.ui.components.BadgePill
import com.kolla.tweaks.ui.components.EmptyState
import com.kolla.tweaks.ui.components.KollaFilterPill
import com.kolla.tweaks.ui.components.KollaRemovableChip
import com.kolla.tweaks.ui.components.KollaTextButton
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.formatDateTime
import com.kolla.tweaks.ui.formatTime
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.kollaPressScale

/**
 * Система → Журнал: kind filter chips (`rememberSaveable` state hoisted to `SystemScreen` so it
 * survives pane switches), optional tweak filter from `nav.system.journalTweakId` (removable chip),
 * entries grouped by day (Сегодня / Вчера / date) in reverse-chronological order, expandable dark
 * console with copy and «Открыть твик».
 *
 * Export of the journal text via SAF `CreateDocument("text/plain")` and the refresh action live in
 * the System top bar (`SystemScreen.kt`); «Очистить журнал» calls `vm.clearJournal()` which asks
 * for confirmation itself. Bottom padding 112 dp leaves room for the dock.
 */
@Composable
fun SystemJournalPane(
    vm: AppViewModel,
    state: AppUiState,
    filter: JournalFilter,
    onFilterChange: (JournalFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val engine = state.engine
    val journal = engine.journal
    val tweakId = state.nav.system.journalTweakId
    val filtered = filterJournal(journal, filter, tweakId)
    val listItems = buildJournalList(filtered, System.currentTimeMillis())
    val tweakTitle = tweakId?.let { id -> KollaCatalog.feature(id)?.title ?: id }
    val context = LocalContext.current
    val copyToClipboard: (String) -> Unit = { text ->
        val ok = copyPlainText(context, "Журнал Kolla Tweaks", text)
        vm.showMessage(if (ok) "Скопировано" else "Не удалось скопировать")
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
        ) {
            items(items = JournalFilter.entries, key = { it.name }) { option ->
                KollaFilterPill(
                    text = option.label,
                    selected = filter == option,
                    onClick = { onFilterChange(option) },
                    role = Role.Tab,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EyebrowLabel(
                    text = if (filtered.size == journal.size) {
                        "Записей: ${filtered.size}"
                    } else {
                        "Записей: ${filtered.size} из ${journal.size}"
                    },
                    modifier = Modifier.weight(1f),
                )
                if (journal.isNotEmpty()) {
                    KollaTextButton(
                        text = "Очистить журнал",
                        onClick = vm::clearJournal,
                        icon = KollaIcons.Delete,
                        color = KollaTheme.colors.material.error,
                    )
                }
            }
            if (tweakId != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KollaRemovableChip(
                        text = "Твик: ${tweakTitle ?: tweakId}",
                        onRemove = { vm.setSystemPane(SystemPane.JOURNAL, null) },
                    )
                }
            }
        }
        when {
            journal.isEmpty() -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 112.dp),
            ) {
                item(key = "journal_empty") {
                    EmptyState(
                        icon = KollaIcons.Journal,
                        title = "Журнал пуст",
                        body = "Здесь появятся применения, откаты и перезапуски.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                    )
                }
            }

            listItems.isEmpty() -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 112.dp),
            ) {
                item(key = "journal_no_matches") {
                    EmptyState(
                        icon = KollaIcons.Filter,
                        title = "Ничего не найдено",
                        body = "В журнале нет записей по выбранному фильтру.",
                        actionLabel = "Сбросить фильтры",
                        onAction = {
                            onFilterChange(JournalFilter.ALL)
                            if (tweakId != null) vm.setSystemPane(SystemPane.JOURNAL, null)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                    )
                }
            }

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = listItems,
                    key = { it.key },
                    contentType = { item -> if (item is JournalListItem.DayHeader) "day" else "entry" },
                ) { item ->
                    when (item) {
                        is JournalListItem.DayHeader -> JournalDayHeader(item.label)
                        is JournalListItem.EntryRow -> JournalEntryCard(
                            entry = item.entry,
                            onCopy = copyToClipboard,
                            onOpenTweak = { featureId -> vm.openTweaksForFeature(featureId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalDayHeader(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = KollaTheme.colors.material.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

@Composable
private fun JournalKindTile(entry: JournalEntry) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val (container, content, icon) = if (!entry.success) {
        Triple<Color, Color, ImageVector>(m.errorContainer, m.onErrorContainer, KollaIcons.Error)
    } else {
        when (entry.kind) {
            JournalKind.APPLY -> Triple(m.primaryContainer, m.onPrimaryContainer, KollaIcons.Check)
            JournalKind.OPTIONS -> Triple(ext.infoContainer, ext.onInfoContainer, KollaIcons.Edit)
            JournalKind.ROLLBACK -> Triple(m.secondaryContainer, m.onSecondaryContainer, KollaIcons.RollbackAction)
            JournalKind.RESTART -> Triple(ext.warningContainer, ext.onWarningContainer, KollaIcons.Restart)
            JournalKind.SAFE_MODE -> Triple(ext.warningContainer, ext.onWarningContainer, KollaIcons.Rollback)
            JournalKind.IMPORT -> Triple(ext.infoContainer, ext.onInfoContainer, KollaIcons.Import)
            JournalKind.SYSTEM -> Triple(m.surfaceContainerHighest, m.onSurfaceVariant, KollaIcons.Info)
        }
    }
    ToneTile(icon = icon, container = container, content = content, size = 34.dp)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JournalEntryCard(
    entry: JournalEntry,
    onCopy: (String) -> Unit,
    onOpenTweak: (String) -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val hasDetail = entry.detail.isNotBlank()
    val featureSpec = entry.featureId?.let { KollaCatalog.feature(it) }
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    val interaction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = KollaMotion.fastTween(),
        label = "journalChevron",
    )
    val detailLine = remember(entry.detail) {
        entry.detail.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .kollaPressScale(interaction, KollaMotion.PressScale, enabled = hasDetail)
            .clip(shape)
            .then(
                if (hasDetail) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = ripple(bounded = true, radius = 20.dp),
                        role = Role.Button,
                        onClickLabel = if (expanded) "Свернуть запись" else "Развернуть запись",
                        onClick = { expanded = !expanded },
                    )
                } else {
                    Modifier
                },
            ),
        shape = shape,
        color = m.surfaceContainerLow,
        border = BorderStroke(1.dp, if (entry.success) ext.line else m.error.copy(alpha = 0.32f)),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = formatTime(entry.timestamp),
                    style = KollaMono.value,
                    color = m.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 7.dp)
                        .widthIn(min = 38.dp),
                )
                Spacer(Modifier.width(8.dp))
                JournalKindTile(entry)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = journalEntryTitle(entry),
                        style = MaterialTheme.typography.titleSmall,
                        color = m.onSurface,
                    )
                    if (hasDetail) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = detailLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = m.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!entry.success && featureSpec == null) {
                        Spacer(Modifier.height(6.dp))
                        BadgePill(
                            text = "Ошибка",
                            container = m.errorContainer,
                            content = m.onErrorContainer,
                            leading = {
                                Icon(
                                    imageVector = KollaIcons.Error,
                                    contentDescription = null,
                                    tint = m.onErrorContainer,
                                    modifier = Modifier.size(11.dp),
                                )
                            },
                        )
                    }
                }
                if (hasDetail) {
                    Icon(
                        imageVector = KollaIcons.Chevron,
                        contentDescription = null,
                        tint = m.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .size(22.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            }
            AnimatedVisibility(visible = expanded && hasDetail) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    SystemLogConsole(
                        text = entry.detail,
                        label = "Детали записи",
                        maxHeight = 220.dp,
                        onCopy = { onCopy(entry.detail) },
                    )
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = formatDateTime(entry.timestamp),
                            style = KollaMono.meta,
                            color = m.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .padding(start = 4.dp),
                        )
                        if (entry.featureId != null && featureSpec != null) {
                            KollaTextButton(
                                text = "Открыть твик",
                                onClick = { onOpenTweak(entry.featureId) },
                                icon = KollaIcons.ArrowForward,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                        }
                    }
                }
            }
        }
    }
}
