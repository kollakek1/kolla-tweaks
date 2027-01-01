package com.kolla.tweaks.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.KollaTab
import com.kolla.tweaks.ui.MessageTone
import com.kolla.tweaks.ui.SystemPane
import com.kolla.tweaks.ui.components.BannerTone
import com.kolla.tweaks.ui.components.EmptyShield
import com.kolla.tweaks.ui.components.EmptyState
import com.kolla.tweaks.ui.components.KollaCircleIconButton
import com.kolla.tweaks.ui.components.KollaTopBar
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.SectionHeader
import com.kolla.tweaks.ui.components.StatusBanner
import com.kolla.tweaks.ui.screens.rollback.AppliedGroupCard
import com.kolla.tweaks.ui.screens.rollback.BackupActionsCard
import com.kolla.tweaks.ui.screens.rollback.ErrorGroupCard
import com.kolla.tweaks.ui.screens.rollback.ExportSheet
import com.kolla.tweaks.ui.screens.rollback.ImportPreviewSheet
import com.kolla.tweaks.ui.screens.rollback.MAX_IMPORT_BYTES
import com.kolla.tweaks.ui.screens.rollback.PendingGroupCard
import com.kolla.tweaks.ui.screens.rollback.ResidualNoteItem
import com.kolla.tweaks.ui.screens.rollback.RestorePointsCard
import com.kolla.tweaks.ui.screens.rollback.RestorePointsHeader
import com.kolla.tweaks.ui.screens.rollback.RollbackHeroCard
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.lastBackupLabel
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic.suggestedBackupFileName
import com.kolla.tweaks.ui.snapshotCount
import com.kolla.tweaks.ui.tweakCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Rollback centre — dock tab 3 (design.md §2.5 #5, §4.7, §5.3 flows D/E/F).
 *
 * Layout: fixed top bar (+ safe-mode strip), then a LazyColumn with 112 dp bottom inset for the
 * floating dock: calm hero (counts, «Отключить все твики», safe mode), empty state, error group
 * (rollback-failed pinned first), pending-restart groups per target, residual notes, the
 * «Активные» group with expandable rows, backup actions (export/import via SAF) and restore points.
 *
 * All engine mutations go through [AppViewModel]; the VM owns confirmation dialogs, snacks and the
 * blocking operation overlay. This screen owns only the ExportSheet / ImportPreviewSheet visibility
 * and the SAF file read/write.
 */
@Composable
fun RollbackScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = state.engine
    val nav = state.nav
    val listState = rememberLazyListState()

    var showExportSheet by rememberSaveable { mutableStateOf(false) }
    var exportIncludeJournal by rememberSaveable { mutableStateOf(false) }
    // Survives the SAF picker being recreated on top of the activity.
    var exportIncludeJournalForWrite by rememberSaveable { mutableStateOf(false) }
    // Empty string = no local read error (nullable strings are avoided in rememberSaveable).
    var importLocalError by rememberSaveable { mutableStateOf("") }

    // Re-tapping the active «Откат» dock tab scrolls the list to top.
    LaunchedEffect(nav.tabReselectTick) {
        if (nav.tabReselectTick > 0 && nav.tab == KollaTab.ROLLBACK) {
            runCatching { listState.animateScrollToItem(0) }
        }
    }

    // SAF CreateDocument: write the backup JSON on Dispatchers.IO, then report via snackbar.
    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val includeJournal = exportIncludeJournalForWrite
        scope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val json = vm.exportBackup(includeJournal)
                    check(json.isNotBlank() && json != "{}")
                    val stream = context.contentResolver.openOutputStream(uri) ?: error("Поток не открыт")
                    stream.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }.isSuccess
            }
            if (written) {
                vm.markBackupExported()
                vm.showMessage("Резервная копия сохранена", tone = MessageTone.SUCCESS)
            } else {
                vm.showMessage("Не удалось сохранить файл", tone = MessageTone.ERROR)
            }
        }
    }

    // SAF OpenDocument: read max 2 MB, then let the VM parse/validate into state.importPreview.
    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            when (val read = withContext(Dispatchers.IO) { readBackupText(context, uri) }) {
                is BackupRead.Ok -> {
                    importLocalError = ""
                    vm.previewImport(read.text)
                }
                BackupRead.TooLarge -> {
                    vm.clearImportPreview()
                    importLocalError = "Файл слишком большой: максимум 2 МБ."
                }
                BackupRead.Unreadable -> {
                    vm.clearImportPreview()
                    importLocalError = "Не удалось прочитать файл. Проверьте, что он доступен, и повторите попытку."
                }
            }
        }
    }

    val stats = RollbackLogic.stats(state)
    val locked = RollbackLogic.isLocked(state)
    val errors = RollbackLogic.errorItems(state)
    val pendingGroups = RollbackLogic.pendingGroups(state)
    val residuals = RollbackLogic.residualNotes(state)
    val active = RollbackLogic.activeItems(state)
    val restorePoints = engine.restorePoints
    val showEmpty = RollbackLogic.shouldShowEmptyState(state)
    val localError = importLocalError.takeIf { it.isNotBlank() }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            KollaTopBar(
                title = "Откат и копии",
                subtitle = "${tweakCount(stats.activeCount)} · ${snapshotCount(restorePoints.size)}",
                actions = {
                    KollaCircleIconButton(
                        icon = KollaIcons.Refresh,
                        contentDescription = "Проверить состояние ещё раз",
                        onClick = vm::refresh,
                        enabled = !engine.refreshing,
                        loading = engine.refreshing,
                    )
                },
            )
            if (engine.safeMode) {
                StatusBanner(
                    tone = BannerTone.WARNING,
                    icon = KollaIcons.Rollback,
                    title = "Безопасный режим включён",
                    body = "Применение твиков заблокировано. Откат и восстановление из копий остаются доступными.",
                    actionLabel = "Выйти из безопасного режима",
                    onAction = { vm.setSafeMode(false) },
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 6.dp),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "hero") {
                    RollbackHeroCard(
                        stats = stats,
                        headline = RollbackLogic.heroHeadline(engine.safeMode, stats),
                        subtitle = RollbackLogic.heroSubtitle(engine.safeMode, stats),
                        safeMode = engine.safeMode,
                        locked = locked,
                        onDisableAll = vm::disableAll,
                        onToggleSafeMode = { vm.setSafeMode(!engine.safeMode) },
                    )
                }
                if (showEmpty) {
                    item(key = "empty") {
                        EmptyState(
                            leading = { EmptyShield(size = 96.dp) },
                            title = "Пока нечего откатывать",
                            body = "Включите первый твик — перед применением Kolla сохранит точку восстановления.",
                            actionLabel = "Открыть каталог",
                            onAction = { vm.openTweaks() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (errors.isNotEmpty()) {
                    item(key = "errors") {
                        ErrorGroupCard(
                            items = errors,
                            onRetryRollback = vm::rollback,
                            onRetryApply = { id -> vm.setEnabled(id, true) },
                            onOpenJournal = { id -> vm.openSystem(pane = SystemPane.JOURNAL, journalTweakId = id) },
                        )
                    }
                }
                pendingGroups.forEach { group ->
                    item(key = "pending_${group.target.name}") {
                        PendingGroupCard(
                            group = group,
                            onRollback = vm::rollback,
                            onRestart = { target ->
                                if (target == RestartTarget.SOFT_REBOOT) vm.softReboot() else vm.restartTarget(target)
                            },
                        )
                    }
                }
                residuals.forEach { (spec, residual) ->
                    item(key = "residual_${spec.id}") {
                        ResidualNoteItem(
                            residual = residual,
                            actionEnabled = !locked,
                            onColdReboot = vm::coldReboot,
                        )
                    }
                }
                if (active.isNotEmpty()) {
                    item(key = "active_header") {
                        SectionHeader(title = "Активные", countText = tweakCount(active.size))
                    }
                    item(key = "active_group") {
                        AppliedGroupCard(
                            items = active,
                            onRollback = vm::rollback,
                            onOpenTweak = vm::openTweaksForFeature,
                        )
                    }
                }
                item(key = "backup_actions") {
                    BackupActionsCard(
                        lastExportLabel = lastBackupLabel(state.lastBackupAt),
                        onExport = { showExportSheet = true },
                        onImport = {
                            importLocalError = ""
                            vm.clearImportPreview()
                            openBackupLauncher.launch(arrayOf("application/json", "*/*"))
                        },
                    )
                }
                item(key = "restore_header") {
                    RestorePointsHeader(
                        count = restorePoints.size,
                        limit = engine.restorePointLimit,
                        canClear = restorePoints.isNotEmpty() && !locked,
                        onClear = vm::clearRestorePoints,
                    )
                }
                item(key = "restore_points") {
                    RestorePointsCard(
                        points = restorePoints,
                        actionEnabled = !locked,
                        onRestore = vm::restorePoint,
                        onDelete = vm::deleteRestorePoint,
                    )
                }
            }
        }

        if (showExportSheet) {
            val configuredCount = RollbackLogic.configuredTweakCount(state)
            val enabledCount = RollbackLogic.enabledTweakCount(state)
            val sizeBytes = remember(
                exportIncludeJournal,
                engine.safeMode,
                engine.features,
                engine.journal.size,
                engine.restorePoints.size,
            ) {
                runCatching { vm.exportBackup(exportIncludeJournal).toByteArray(Charsets.UTF_8).size }.getOrDefault(0)
            }
            ExportSheet(
                enabledCount = enabledCount,
                configuredCount = configuredCount,
                sizeBytes = sizeBytes,
                includeJournal = exportIncludeJournal,
                onIncludeJournalChange = { exportIncludeJournal = it },
                onSave = {
                    exportIncludeJournalForWrite = exportIncludeJournal
                    showExportSheet = false
                    createBackupLauncher.launch(suggestedBackupFileName())
                },
                onDismiss = { showExportSheet = false },
            )
        }

        val preview = state.importPreview
        if (preview != null || localError != null) {
            ImportPreviewSheet(
                preview = preview,
                localError = localError,
                busy = state.importBusy,
                safeMode = engine.safeMode,
                onApply = { vm.applyImport(it) },
                onDismiss = {
                    importLocalError = ""
                    vm.clearImportPreview()
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// SAF import reading (capped at 2 MB before parsing)
// ---------------------------------------------------------------------------------------------

private sealed interface BackupRead {
    data class Ok(val text: String) : BackupRead
    data object TooLarge : BackupRead
    data object Unreadable : BackupRead
}

private fun readBackupText(context: Context, uri: Uri): BackupRead = try {
    val input = context.contentResolver.openInputStream(uri)
    if (input == null) {
        BackupRead.Unreadable
    } else {
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var tooLarge = false
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > MAX_IMPORT_BYTES) {
                    tooLarge = true
                    break
                }
            }
            if (tooLarge) BackupRead.TooLarge else BackupRead.Ok(String(out.toByteArray(), Charsets.UTF_8))
        }
    }
} catch (c: CancellationException) {
    throw c
} catch (_: Throwable) {
    BackupRead.Unreadable
}
