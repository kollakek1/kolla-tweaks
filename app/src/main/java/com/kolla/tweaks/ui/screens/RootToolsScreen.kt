package com.kolla.tweaks.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.components.BadgePill
import com.kolla.tweaks.ui.components.BannerTone
import com.kolla.tweaks.ui.components.FamilyTile
import com.kolla.tweaks.ui.components.FeatureToggleCard
import com.kolla.tweaks.ui.components.InlineCallout
import com.kolla.tweaks.ui.components.KollaDestructiveButton
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.KollaTonalButton
import com.kolla.tweaks.ui.components.KollaTopBar
import com.kolla.tweaks.ui.components.SectionHeader
import com.kolla.tweaks.ui.components.StatusBanner
import com.kolla.tweaks.ui.formatDateTime
import com.kolla.tweaks.ui.screens.system.EyebrowLabel
import com.kolla.tweaks.ui.screens.system.MonoInfoRow
import com.kolla.tweaks.ui.screens.system.StatusLine
import com.kolla.tweaks.ui.screens.system.SystemCard
import com.kolla.tweaks.ui.screens.system.SystemDivider
import com.kolla.tweaks.ui.screens.system.SystemLogConsole
import com.kolla.tweaks.ui.screens.system.ToneTile
import com.kolla.tweaks.ui.screens.system.copyPlainText
import com.kolla.tweaks.ui.screens.system.pendingRestartsSummary
import com.kolla.tweaks.ui.screens.system.vectorStatusLabel
import com.kolla.tweaks.ui.theme.CAT_ROOT_TOOLS
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme

/**
 * Root-инструменты — pushed route (`nav.rootTools == true`), dock hidden, back arrow closes it.
 *
 * Order: safe-mode strip → Root session card → Fullscreen AOD `FeatureToggleCard` (same model and
 * actions as the Tweaks hub) → Vector & scope card (grant scopes, hot reload) → service actions
 * (restart System UI / GameCube, soft reboot, cold reboot; each confirmed by the ViewModel and run
 * under the global overlay) → Vector module log (auto-fetched once when empty, copyable).
 *
 * Bottom padding is 24 dp + navigation bar inset; there is no dock on this route.
 */
@Composable
fun RootToolsScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val engine = state.engine
    val system = engine.system
    val vector = system.vector
    val safeMode = engine.safeMode
    val rootActive = system.rootActive
    val context = LocalContext.current
    val aodSpec = remember { KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD) }
    val pending = engine.pendingRestarts
    val pendingByTarget = pending.groupBy { it.pendingRestart }
    val locked = state.overlay != null
    val copyToClipboard: (String, String, String) -> Unit = { label, text, okMessage ->
        val ok = copyPlainText(context, label, text)
        vm.showMessage(if (ok) okMessage else "Не удалось скопировать")
    }

    // Auto-fetch the module log once when the screen opens with an empty log.
    LaunchedEffect(Unit) {
        if (engine.moduleLog.isBlank()) vm.fetchModuleLog()
    }

    Column(modifier = modifier.fillMaxSize()) {
        KollaTopBar(
            title = "Root-инструменты",
            subtitle = if (rootActive) "Root активен · временно" else "Root не активен",
            onBack = vm::closeRootTools,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (safeMode) {
                item(key = "safe_mode") {
                    StatusBanner(
                        tone = BannerTone.WARNING,
                        icon = KollaIcons.Rollback,
                        title = "Безопасный режим включён",
                        body = "Применение твиков и сервисные действия заблокированы. Твики остаются выключенными.",
                        actionLabel = "Выйти из безопасного режима",
                        onAction = { vm.setSafeMode(false) },
                    )
                }
            }
            item(key = "root_session") {
                RootSessionCard(
                    system = system,
                    rootActive = rootActive,
                    onCheckRoot = vm::checkRoot,
                )
            }
            item(key = "aod_header") {
                SectionHeader(
                    title = "Fullscreen AOD",
                    countText = "Root-твик",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item(key = "aod_card") {
                FeatureToggleCard(
                    ui = state.cardUi(aodSpec),
                    actions = tweakCardActions(vm, aodSpec),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "vector_header") {
                SectionHeader(
                    title = "Vector и scope",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item(key = "vector_card") {
                VectorScopeCard(
                    vector = vector,
                    rootActive = rootActive,
                    safeMode = safeMode,
                    onGrantRecommended = vm::grantRecommendedScopes,
                    onHotReload = vm::hotReload,
                )
            }
            item(key = "actions_header") {
                SectionHeader(
                    title = "Сервисные действия",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            pendingRestartsSummary(pending)?.let { summary ->
                item(key = "pending_info") {
                    InlineCallout(
                        tone = BannerTone.WARNING,
                        icon = KollaIcons.Restart,
                        text = summary,
                    )
                }
            }
            item(key = "actions_card") {
                ServiceActionsCard(
                    rootActive = rootActive,
                    safeMode = safeMode,
                    locked = locked,
                    pendingByTarget = pendingByTarget,
                    onRestartSystemUi = { vm.restartTarget(RestartTarget.SYSTEM_UI) },
                    onRestartGameCube = { vm.restartTarget(RestartTarget.GAMECUBE) },
                    onSoftReboot = vm::softReboot,
                    onColdReboot = vm::coldReboot,
                )
            }
            item(key = "module_log_header") {
                SectionHeader(
                    title = "Журнал модуля",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item(key = "module_log_card") {
                ModuleLogCard(
                    log = engine.moduleLog,
                    fetchedAt = engine.moduleLogFetchedAt,
                    onFetch = vm::fetchModuleLog,
                    onCopy = { text -> copyToClipboard("Лог модуля Kolla Tweaks", text, "Скопировано") },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Root session
// ---------------------------------------------------------------------------------------------

private fun rootToolsDeviceLine(system: SystemState): String =
    listOf(system.deviceName, system.deviceModel)
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(" · ")
        .ifBlank { "—" }

@Composable
private fun RootSessionCard(
    system: SystemState,
    rootActive: Boolean,
    onCheckRoot: () -> Unit,
) {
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
                FamilyTile(categoryId = CAT_ROOT_TOOLS, size = 44.dp, icon = KollaIcons.Root)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (rootActive) "Root активен · временно" else "Root не активен",
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = if (rootActive) "Действует до перезагрузки" else "Доступ к su не получен",
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(6.dp))
                BadgePill(
                    text = if (rootActive) "Активен" else "Нет доступа",
                    container = if (rootActive) m.primaryContainer else ext.warningContainer,
                    content = if (rootActive) m.onPrimaryContainer else ext.onWarningContainer,
                    leading = {
                        Icon(
                            imageVector = if (rootActive) KollaIcons.Check else KollaIcons.Warning,
                            contentDescription = null,
                            tint = if (rootActive) m.onPrimaryContainer else ext.onWarningContainer,
                            modifier = Modifier.size(12.dp),
                        )
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            MonoInfoRow(label = "Устройство", value = rootToolsDeviceLine(system))
            MonoInfoRow(label = "Сборка", value = system.buildId.ifBlank { "—" })
            if (system.checkedAt != null) {
                MonoInfoRow(label = "Проверено", value = formatDateTime(system.checkedAt))
            }
            if (!rootActive) {
                Spacer(Modifier.height(8.dp))
                InlineCallout(
                    tone = BannerTone.WARNING,
                    icon = KollaIcons.Root,
                    text = "Запустите временный Root и выдайте доступ com.kolla.tweaks в KernelSU Manager → Суперпользователь.",
                )
            }
            Spacer(Modifier.height(10.dp))
            KollaTonalButton(
                text = "Проверить Root",
                onClick = onCheckRoot,
                icon = KollaIcons.Refresh,
                height = 44.dp,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Vector & scope
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VectorScopeCard(
    vector: VectorSnapshot,
    rootActive: Boolean,
    safeMode: Boolean,
    onGrantRecommended: () -> Unit,
    onHotReload: () -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val missing = KollaCatalog.RECOMMENDED_SCOPES.filter { it !in vector.scopes }
    val allGranted = missing.isEmpty()
    val canGrant = rootActive && !safeMode
    val canReload = vector.bound && !safeMode
    val statusDot = when {
        vector.bound -> m.primary
        vector.cliAvailable -> ext.warning
        else -> m.error
    }
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ToneTile(
                    icon = KollaIcons.Vector,
                    container = ext.infoContainer,
                    content = ext.onInfoContainer,
                    size = 40.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Vector и scope",
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    StatusLine(dotColor = statusDot, text = vectorStatusLabel(vector))
                }
            }
            Spacer(Modifier.height(10.dp))
            SystemDivider()
            Spacer(Modifier.height(12.dp))

            // ---- Grant scopes row
            Row(verticalAlignment = Alignment.Top) {
                ToneTile(
                    icon = KollaIcons.Lock,
                    container = m.secondaryContainer,
                    content = m.onSecondaryContainer,
                    size = 36.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Выдать scope com.android.systemui и com.vivo.gamecube",
                        style = MaterialTheme.typography.titleSmall,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (allGranted) {
                            "Оба scope уже выданы модулю Kolla Tweaks."
                        } else {
                            "Модуль Kolla Tweaks получит доступ к System UI и GameCube."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        KollaCatalog.RECOMMENDED_SCOPES.forEach { scope ->
                            val granted = scope in vector.scopes
                            val container = if (granted) m.primaryContainer else ext.warningContainer
                            val content = if (granted) m.onPrimaryContainer else ext.onWarningContainer
                            BadgePill(
                                text = scope,
                                container = container,
                                content = content,
                                textStyle = KollaMono.meta.copy(fontSize = 10.sp, lineHeight = 14.sp),
                                leading = {
                                    Icon(
                                        imageVector = if (granted) KollaIcons.Check else KollaIcons.Close,
                                        contentDescription = null,
                                        tint = content,
                                        modifier = Modifier.size(10.dp),
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (allGranted) {
                        BadgePill(
                            text = "Scope выданы",
                            container = ext.successContainer,
                            content = ext.onSuccessContainer,
                            leading = {
                                Icon(
                                    imageVector = KollaIcons.Check,
                                    contentDescription = null,
                                    tint = ext.onSuccessContainer,
                                    modifier = Modifier.size(12.dp),
                                )
                            },
                        )
                    } else {
                        KollaTonalButton(
                            text = "Выдать scope",
                            onClick = onGrantRecommended,
                            enabled = canGrant,
                            height = 44.dp,
                        )
                    }
                    val grantNote = when {
                        allGranted -> null
                        !rootActive -> "Требуется Root"
                        safeMode -> "Недоступно в безопасном режиме"
                        !vector.reachable -> "Vector не найден: scope не выдадутся, пока Vector (LSPosed) не запущен."
                        else -> null
                    }
                    if (grantNote != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = grantNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = m.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SystemDivider()
            Spacer(Modifier.height(12.dp))

            // ---- Hot reload row
            Row(verticalAlignment = Alignment.Top) {
                ToneTile(
                    icon = KollaIcons.Restart,
                    container = if (canReload) m.secondaryContainer else m.surfaceContainerHigh,
                    content = if (canReload) m.onSecondaryContainer else m.onSurfaceVariant,
                    size = 36.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Горячая перезагрузка модуля",
                        style = MaterialTheme.typography.titleSmall,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            vector.bound -> "Перезагружает модуль в запущенных процессах System UI и GameCube без полного перезапуска."
                            vector.cliAvailable -> "Binder не подключён (только CLI): горячая перезагрузка недоступна. Перезапустите System UI вручную."
                            else -> "Vector не найден: горячая перезагрузка недоступна."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    KollaTonalButton(
                        text = "Перезагрузить модуль",
                        onClick = onHotReload,
                        enabled = canReload,
                        height = 44.dp,
                    )
                    val reloadNote = when {
                        safeMode -> "Недоступно в безопасном режиме"
                        !vector.bound -> "Нужен подключённый Vector binder"
                        else -> null
                    }
                    if (reloadNote != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = reloadNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = m.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Service actions
// ---------------------------------------------------------------------------------------------

@Composable
private fun ServiceActionsCard(
    rootActive: Boolean,
    safeMode: Boolean,
    locked: Boolean,
    pendingByTarget: Map<RestartTarget?, List<FeatureState>>,
    onRestartSystemUi: () -> Unit,
    onRestartGameCube: () -> Unit,
    onSoftReboot: () -> Unit,
    onColdReboot: () -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val enabled = rootActive && !safeMode && !locked
    val disabledNote = when {
        !rootActive -> "Требуется Root"
        safeMode -> "Недоступно в безопасном режиме"
        locked -> "Дождитесь завершения текущей операции"
        else -> null
    }
    val warnContainer = ext.warningContainer
    val warnContent = ext.onWarningContainer
    SystemCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            ServiceActionRow(
                icon = KollaIcons.Restart,
                tileContainer = warnContainer,
                tileContent = warnContent,
                title = "Перезапустить System UI",
                supporting = "Применяет ожидающие твики System UI. Экран может моргнуть на несколько секунд.",
                buttonLabel = "Перезапустить",
                onClick = onRestartSystemUi,
                enabled = enabled,
                disabledNote = disabledNote,
                pendingCount = pendingByTarget[RestartTarget.SYSTEM_UI].orEmpty().size,
            )
            SystemDivider(modifier = Modifier.padding(horizontal = 14.dp))
            ServiceActionRow(
                icon = KollaIcons.Restart,
                tileContainer = warnContainer,
                tileContent = warnContent,
                title = "Перезапустить GameCube",
                supporting = "Нужен для твиков панели GameCube. Активные игровые сессии могут прерваться.",
                buttonLabel = "Перезапустить",
                onClick = onRestartGameCube,
                enabled = enabled,
                disabledNote = disabledNote,
                pendingCount = pendingByTarget[RestartTarget.GAMECUBE].orEmpty().size,
            )
            SystemDivider(modifier = Modifier.padding(horizontal = 14.dp))
            ServiceActionRow(
                icon = KollaIcons.Restart,
                tileContainer = warnContainer,
                tileContent = warnContent,
                title = "Мягкая перезагрузка",
                supporting = "Занимает 20–40 секунд. Root и Vector сохраняются.",
                buttonLabel = "Перезагрузить",
                onClick = onSoftReboot,
                enabled = enabled,
                disabledNote = disabledNote,
                pendingCount = pendingByTarget[RestartTarget.SOFT_REBOOT].orEmpty().size,
            )
            SystemDivider(modifier = Modifier.padding(horizontal = 14.dp))
            ServiceActionRow(
                icon = KollaIcons.Power,
                tileContainer = m.errorContainer,
                tileContent = m.onErrorContainer,
                title = "Перезагрузить устройство",
                supporting = "Root будет потерян до следующего запуска. Root-твики и Vector-хуки перестанут работать.",
                buttonLabel = "Перезагрузить устройство",
                onClick = onColdReboot,
                enabled = enabled,
                disabledNote = disabledNote,
                destructive = true,
            )
        }
    }
}

@Composable
private fun ServiceActionRow(
    icon: ImageVector,
    tileContainer: Color,
    tileContent: Color,
    title: String,
    supporting: String,
    buttonLabel: String,
    onClick: () -> Unit,
    enabled: Boolean,
    disabledNote: String?,
    pendingCount: Int = 0,
    destructive: Boolean = false,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            ToneTile(
                icon = icon,
                container = tileContainer,
                content = tileContent,
                size = 36.dp,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = m.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
                if (pendingCount > 0) {
                    Spacer(Modifier.height(6.dp))
                    BadgePill(
                        text = "Ждут перезапуска: $pendingCount",
                        container = ext.warningContainer,
                        content = ext.onWarningContainer,
                        leading = {
                            Icon(
                                imageVector = KollaIcons.Restart,
                                contentDescription = null,
                                tint = ext.onWarningContainer,
                                modifier = Modifier.size(11.dp),
                            )
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (destructive) {
                    KollaDestructiveButton(
                        text = buttonLabel,
                        onClick = onClick,
                        enabled = enabled,
                        height = 44.dp,
                    )
                } else {
                    KollaTonalButton(
                        text = buttonLabel,
                        onClick = onClick,
                        enabled = enabled,
                        height = 44.dp,
                    )
                }
                if (!enabled && disabledNote != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = disabledNote,
                        style = MaterialTheme.typography.labelMedium,
                        color = m.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Module log
// ---------------------------------------------------------------------------------------------

@Composable
private fun ModuleLogCard(
    log: String,
    fetchedAt: Long?,
    onFetch: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val loaded = log.isNotBlank()
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            EyebrowLabel("Vector-модуль")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Лог модуля Kolla Tweaks из System UI и GameCube: установка хуков, ошибки и причины, почему твик не сработал.",
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            KollaTonalButton(
                text = "Загрузить журнал модуля",
                onClick = onFetch,
                icon = KollaIcons.Refresh,
                height = 44.dp,
            )
            if (fetchedAt != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Получено: ${formatDateTime(fetchedAt)}",
                    style = KollaMono.meta,
                    color = m.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            if (!loaded && fetchedAt == null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = m.surfaceContainer,
                    border = BorderStroke(1.dp, ext.line),
                    tonalElevation = 0.dp,
                ) {
                    Text(
                        text = "Журнал ещё не загружен",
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
                    maxHeight = 300.dp,
                    onCopy = { onCopy(log) },
                )
            }
        }
    }
}
