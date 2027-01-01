package com.kolla.tweaks.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kolla.tweaks.core.model.EngineState
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.MessageTone
import com.kolla.tweaks.ui.SystemPane
import com.kolla.tweaks.ui.components.KollaCircleIconButton
import com.kolla.tweaks.ui.components.KollaFilterPill
import com.kolla.tweaks.ui.components.KollaTopBar
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.formatTime
import com.kolla.tweaks.ui.screens.system.JournalFilter
import com.kolla.tweaks.ui.screens.system.SystemChecksPane
import com.kolla.tweaks.ui.screens.system.SystemJournalPane
import com.kolla.tweaks.ui.screens.system.SystemOverviewPane
import com.kolla.tweaks.ui.screens.system.buildJournalExport
import com.kolla.tweaks.ui.screens.system.journalExportFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Система tab (dock destination 4): «Обзор» | «Журнал» | «Проверки».
 *
 * Fixed chrome: top bar «Система» with refresh (and, on the journal pane, «Экспортировать журнал» via
 * SAF `CreateDocument("text/plain")`, suggested `kolla-tweaks-journal-YYYYMMDD.txt`) + pane chips
 * bound to `nav.system.pane`. The active pane is a lazy list ending with 112 dp bottom padding for
 * the floating dock. State of the pane lives in `AppViewModel` (`nav.system`) or locally
 * (`rememberSaveable`) so switching panes/tabs keeps it.
 */
@Composable
fun SystemScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val engine = state.engine
    val system = engine.system
    val pane = state.nav.system.pane
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refreshing = engine.refreshing || system.checking

    // Pane-local UI state lives here (not inside the pane composables) so switching
    // Обзор ↔ Журнал ↔ Проверки keeps the journal filter and the expanded Root guide.
    var journalFilter by rememberSaveable { mutableStateOf(JournalFilter.ALL) }
    val prereqTick = state.nav.system.prereqFocusTick
    var rootGuideExpanded by rememberSaveable { mutableStateOf(prereqTick > 0) }
    LaunchedEffect(prereqTick) {
        if (prereqTick > 0) rootGuideExpanded = true
    }

    // SAF export of the journal: the text is prepared when the picker opens and written to the
    // returned document URI on Dispatchers.IO.
    var pendingJournalExport by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri: Uri? ->
        val text = pendingJournalExport
        pendingJournalExport = null
        if (uri == null || text == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) { writeTextToUri(context, uri, text) }
            vm.showMessage(
                text = if (ok) "Журнал экспортирован" else "Не удалось сохранить файл",
                tone = if (ok) MessageTone.SUCCESS else MessageTone.ERROR,
            )
        }
    }
    val launchJournalExport: () -> Unit = {
        val now = System.currentTimeMillis()
        val export = buildJournalExport(entries = engine.journal, now = now)
        pendingJournalExport = export.text
        exportLauncher.launch(journalExportFileName(now))
    }

    Column(modifier = modifier.fillMaxSize()) {
        KollaTopBar(
            title = "Система",
            subtitle = systemSubtitle(engine),
            actions = {
                if (pane == SystemPane.JOURNAL) {
                    KollaCircleIconButton(
                        icon = KollaIcons.Export,
                        contentDescription = "Экспортировать журнал",
                        onClick = launchJournalExport,
                        enabled = engine.journal.isNotEmpty(),
                    )
                }
                KollaCircleIconButton(
                    icon = KollaIcons.Refresh,
                    contentDescription = "Проверить систему ещё раз",
                    onClick = vm::refresh,
                    enabled = !refreshing,
                    loading = refreshing,
                )
            },
        )
        SystemPaneChips(
            selected = pane,
            onSelect = { next -> vm.setSystemPane(next) },
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 2.dp),
        )
        when (pane) {
            SystemPane.OVERVIEW -> SystemOverviewPane(
                vm = vm,
                state = state,
                rootGuideExpanded = rootGuideExpanded,
                onToggleRootGuide = { rootGuideExpanded = !rootGuideExpanded },
                modifier = Modifier.fillMaxSize(),
            )
            SystemPane.JOURNAL -> SystemJournalPane(
                vm = vm,
                state = state,
                filter = journalFilter,
                onFilterChange = { journalFilter = it },
                modifier = Modifier.fillMaxSize(),
            )
            SystemPane.CHECKS -> SystemChecksPane(vm = vm, state = state, modifier = Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemPaneChips(
    selected: SystemPane,
    onSelect: (SystemPane) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        SystemPane.entries.forEach { pane ->
            KollaFilterPill(
                text = pane.label,
                selected = pane == selected,
                onClick = { onSelect(pane) },
                role = Role.Tab,
            )
        }
    }
}

private fun systemSubtitle(engine: EngineState): String? {
    val s = engine.system
    val device = listOf(s.deviceName, s.deviceModel)
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(" · ")
    return when {
        device.isNotBlank() && s.osVersion.isNotBlank() -> "$device · ${s.osVersion}"
        device.isNotBlank() -> device
        s.checkedAt != null -> "Проверено в ${formatTime(s.checkedAt)}"
        else -> null
    }
}

/** Writes UTF-8 [text] into a SAF document URI; tries truncating modes first, then plain «w». */
private fun writeTextToUri(context: Context, uri: Uri, text: String): Boolean {
    val bytes = text.toByteArray(Charsets.UTF_8)
    val resolver = context.contentResolver
    val opened = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
        ?: runCatching { resolver.openOutputStream(uri, "w") }.getOrNull()
        ?: runCatching { resolver.openOutputStream(uri) }.getOrNull()
        ?: return false
    return runCatching {
        opened.use { stream ->
            stream.write(bytes)
            stream.flush()
        }
        true
    }.getOrDefault(false)
}
