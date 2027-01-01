package com.kolla.tweaks.ui.screens.system

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.core.model.CheckStatus
import com.kolla.tweaks.core.model.HealthCheck
import com.kolla.tweaks.ui.AppUiState
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.components.BadgePill
import com.kolla.tweaks.ui.components.KollaPrimaryButton
import com.kolla.tweaks.ui.components.KollaTextButton
import com.kolla.tweaks.ui.components.KollaTonalButton
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.SectionHeader
import com.kolla.tweaks.ui.formatTimeSeconds
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme

/**
 * Система → Проверки: summary card with «Проверить снова» / «Скопировать отчёт», the list of health
 * checks (PASS / WARN / FAIL icon + tint, title, summary, guidance, optional expandable dark console
 * with detail) and the Vector module log panel with copy.
 *
 * While `engine.checksRunning` is true the summary shows an honest indeterminate progress row and
 * the run button is disabled (checks are produced as one batch; no fake percentage). Bottom padding
 * 112 dp leaves room for the dock.
 */
@Composable
fun SystemChecksPane(
    vm: AppViewModel,
    state: AppUiState,
    modifier: Modifier = Modifier,
) {
    val engine = state.engine
    val system = engine.system
    val checks = engine.checks
    val running = engine.checksRunning
    val context = LocalContext.current
    val copyText: (String, String, String) -> Unit = { label, text, okMessage ->
        val ok = copyPlainText(context, label, text)
        vm.showMessage(if (ok) okMessage else "Не удалось скопировать")
    }
    val onCopyReport: () -> Unit = {
        val report = buildChecksReport(
            checks = checks,
            system = system,
            features = engine.features,
            now = System.currentTimeMillis(),
        )
        copyText("Отчёт Kolla Tweaks", report, "Отчёт скопирован")
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "checks_summary") {
            ChecksSummaryCard(
                checks = checks,
                running = running,
                onRun = vm::runChecks,
                onCopyReport = onCopyReport,
            )
        }
        if (checks.isNotEmpty()) {
            item(key = "checks_header") {
                SectionHeader(
                    title = "Проверки",
                    countText = checks.size.toString(),
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(items = checks, key = { it.id }) { check ->
                CheckRow(
                    check = check,
                    onCopyDetail = { detail -> copyText("Детали проверки", detail, "Скопировано") },
                )
            }
        }
        item(key = "module_log_header") {
            SectionHeader(
                title = "Журнал модуля",
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        item(key = "module_log") {
            ModuleLogPanel(
                log = engine.moduleLog,
                fetchedAt = engine.moduleLogFetchedAt,
                onFetch = vm::fetchModuleLog,
                onCopy = { text -> copyText("Лог модуля Kolla Tweaks", text, "Скопировано") },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Summary card
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChecksSummaryCard(
    checks: List<HealthCheck>,
    running: Boolean,
    onRun: () -> Unit,
    onCopyReport: () -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val summary = checksSummary(checks)
    val neverRun = checks.isEmpty()
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ToneTile(
                    icon = KollaIcons.System,
                    container = m.primaryContainer,
                    content = m.onPrimaryContainer,
                    size = 40.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (neverRun) "Проверки ещё не запускались" else "Сводка проверок",
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = if (neverRun) {
                            "Проверьте Root, Vector, сборку и каждый твик. Отчёт можно скопировать целиком."
                        } else {
                            summary.line
                        },
                        style = if (neverRun) {
                            MaterialTheme.typography.bodySmall
                        } else {
                            MaterialTheme.typography.titleSmall
                        },
                        color = if (neverRun) m.onSurfaceVariant else m.onSurface,
                    )
                }
            }
            if (!neverRun) {
                Spacer(Modifier.height(10.dp))
                ChecksBar(summary)
            }
            if (running) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = m.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Проверяю… Обычно занимает несколько секунд.",
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (neverRun) {
                    KollaPrimaryButton(
                        text = if (running) "Проверяю…" else "Запустить проверки",
                        onClick = onRun,
                        enabled = !running,
                        icon = KollaIcons.Refresh,
                        height = 48.dp,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                } else {
                    KollaTonalButton(
                        text = "Проверить снова",
                        onClick = onRun,
                        enabled = !running,
                        icon = KollaIcons.Refresh,
                        height = 44.dp,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
                KollaTonalButton(
                    text = "Скопировать отчёт",
                    onClick = onCopyReport,
                    icon = KollaIcons.Copy,
                    height = 44.dp,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}

/** 6 dp segmented bar: success (primary) / warning / error proportions of the checks summary. */
@Composable
private fun ChecksBar(summary: ChecksSummary) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(ext.track),
    ) {
        if (summary.passed > 0) {
            Box(
                modifier = Modifier
                    .weight(summary.passed.toFloat())
                    .fillMaxHeight()
                    .background(m.primary),
            )
        }
        if (summary.warnings > 0) {
            Box(
                modifier = Modifier
                    .weight(summary.warnings.toFloat())
                    .fillMaxHeight()
                    .background(ext.warning),
            )
        }
        if (summary.errors > 0) {
            Box(
                modifier = Modifier
                    .weight(summary.errors.toFloat())
                    .fillMaxHeight()
                    .background(m.error),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// One check row
// ---------------------------------------------------------------------------------------------

@Composable
private fun CheckRow(
    check: HealthCheck,
    onCopyDetail: (String) -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val container: Color
    val content: Color
    val icon: ImageVector
    when (check.status) {
        CheckStatus.PASS -> {
            container = ext.successContainer
            content = ext.onSuccessContainer
            icon = KollaIcons.Success
        }
        CheckStatus.WARN -> {
            container = ext.warningContainer
            content = ext.onWarningContainer
            icon = KollaIcons.Warning
        }
        CheckStatus.FAIL -> {
            container = m.errorContainer
            content = m.onErrorContainer
            icon = KollaIcons.Error
        }
        CheckStatus.RUNNING -> {
            container = m.secondaryContainer
            content = m.onSecondaryContainer
            icon = KollaIcons.Refresh
        }
    }
    val detail = check.detail.orEmpty()
    val hasDetail = detail.isNotBlank()
    var detailExpanded by rememberSaveable(check.id) { mutableStateOf(false) }
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                ToneTile(
                    icon = icon,
                    container = container,
                    content = content,
                    size = 34.dp,
                    contentDescription = checkStatusLabel(check.status),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = check.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = m.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 2.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        BadgePill(
                            text = checkStatusLabel(check.status),
                            container = container,
                            content = content,
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = check.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
            }
            if (!check.guidance.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = check.guidance,
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                    modifier = Modifier.padding(start = 44.dp),
                )
            }
            if (hasDetail) {
                Spacer(Modifier.height(2.dp))
                KollaTextButton(
                    text = if (detailExpanded) "Скрыть подробности" else "Подробности",
                    onClick = { detailExpanded = !detailExpanded },
                    modifier = Modifier.padding(start = 32.dp),
                )
                AnimatedVisibility(visible = detailExpanded) {
                    SystemLogConsole(
                        text = detail,
                        label = "Детали проверки",
                        maxHeight = 180.dp,
                        onCopy = { onCopyDetail(detail) },
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Module log panel
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModuleLogPanel(
    log: String,
    fetchedAt: Long?,
    onFetch: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val neverFetched = log.isBlank() && fetchedAt == null
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Text(
                text = "Сообщения Vector-модуля Kolla Tweaks из System UI и GameCube. Если хук не срабатывает, лог покажет причину.",
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                KollaTonalButton(
                    text = "Журнал модуля",
                    onClick = onFetch,
                    icon = KollaIcons.Refresh,
                    height = 44.dp,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                if (fetchedAt != null) {
                    Text(
                        text = "Получено в ${formatTimeSeconds(fetchedAt)}",
                        style = KollaMono.meta,
                        color = m.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .padding(start = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (neverFetched) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = m.surfaceContainer,
                    border = BorderStroke(1.dp, ext.line),
                    tonalElevation = 0.dp,
                ) {
                    Text(
                        text = "Журнал модуля ещё не загружен. Нажмите «Журнал модуля», чтобы запросить лог у Vector.",
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    )
                }
            } else {
                SystemLogConsole(
                    text = log,
                    label = "Лог модуля",
                    emptyText = "Модуль не вернул строк лога.",
                    maxHeight = 280.dp,
                    onCopy = { onCopy(log) },
                )
            }
        }
    }
}
