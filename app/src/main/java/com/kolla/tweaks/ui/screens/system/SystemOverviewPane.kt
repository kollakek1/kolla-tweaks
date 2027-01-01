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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.core.model.VectorTargetInfo
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.ui.AppUiState
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.components.BadgePill
import com.kolla.tweaks.ui.components.BannerTone
import com.kolla.tweaks.ui.components.FamilyTile
import com.kolla.tweaks.ui.components.InlineCallout
import com.kolla.tweaks.ui.components.KollaTextButton
import com.kolla.tweaks.ui.components.KollaTonalButton
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.RootToolsTile
import com.kolla.tweaks.ui.components.SectionHeader
import com.kolla.tweaks.ui.components.StatusBanner
import com.kolla.tweaks.ui.formatDateTime
import com.kolla.tweaks.ui.theme.CAT_ROOT_TOOLS
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme
import java.util.Locale

/**
 * Система → Обзор: device/build card, prerequisites (Root, Vector, module + scopes + running
 * targets) and the Root-инструменты shortcut. Bottom padding 112 dp leaves room for the dock.
 *
 * `nav.system.prereqFocusTick > 0` auto-expands the «Как включить Root» guide (Home banner / pulse
 * cell shortcut and the «Недоступно» CTA of feature cards call `openSystem(focusPrereq = true)`).
 */
@Composable
fun SystemOverviewPane(
    vm: AppViewModel,
    state: AppUiState,
    rootGuideExpanded: Boolean,
    onToggleRootGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val engine = state.engine
    val system = engine.system
    val vector = system.vector
    val refreshing = engine.refreshing || system.checking

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "device") {
            DeviceCard(system = system, refreshing = refreshing, onRefresh = vm::refresh)
        }
        item(key = "prereq_header") {
            SectionHeader(title = "Предпосылки", modifier = Modifier.padding(top = 6.dp))
        }
        item(key = "root") {
            RootPrerequisiteCard(
                rootActive = system.rootActive,
                guideExpanded = rootGuideExpanded,
                onToggleGuide = onToggleRootGuide,
                onCheck = vm::checkRoot,
            )
        }
        item(key = "vector") {
            VectorPrerequisiteCard(vector = vector, onRefresh = vm::refresh)
        }
        item(key = "module") {
            ModulePrerequisiteCard(
                vector = vector,
                rootActive = system.rootActive,
                safeMode = engine.safeMode,
                onGrantRecommended = vm::grantRecommendedScopes,
                onGrantScope = { scope -> vm.grantScopes(listOf(scope)) },
            )
        }
        item(key = "roottools") {
            RootToolsTile(
                onClick = vm::openRootTools,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Device card
// ---------------------------------------------------------------------------------------------

private fun deviceTitle(system: SystemState): String =
    listOf(system.deviceName, system.deviceModel)
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(" · ")
        .ifBlank { "Устройство не определено" }

@Composable
private fun StatusPill(
    text: String,
    container: Color,
    content: Color,
    icon: ImageVector? = null,
) {
    BadgePill(
        text = text,
        container = container,
        content = content,
        leading = if (icon != null) {
            { Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(12.dp)) }
        } else {
            null
        },
    )
}

@Composable
private fun DeviceCard(
    system: SystemState,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val firstCheck = system.checkedAt == null
    val systemOnlyErrors = system.errors.filterNot { it in system.vector.errors }
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FamilyTile(categoryId = CAT_ROOT_TOOLS, size = 44.dp, icon = KollaIcons.System)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = deviceTitle(system),
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = system.osVersion.ifBlank { "Версия ОС не определена" },
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
                if (firstCheck && refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = m.primary,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = ext.line)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    firstCheck -> StatusPill(
                        text = if (refreshing) "Проверяю…" else "Нет данных",
                        container = m.surfaceContainerHighest,
                        content = m.onSurfaceVariant,
                        icon = if (refreshing) null else KollaIcons.Info,
                    )
                    system.buildSupported -> StatusPill(
                        text = "Сборка поддерживается",
                        container = ext.successContainer,
                        content = ext.onSuccessContainer,
                        icon = KollaIcons.Check,
                    )
                    else -> StatusPill(
                        text = "Другая сборка",
                        container = ext.warningContainer,
                        content = ext.onWarningContainer,
                        icon = KollaIcons.Warning,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (system.checkedAt != null) {
                    Text(
                        text = "Проверено ${formatDateTime(system.checkedAt)}",
                        style = KollaMono.meta,
                        color = m.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            MonoInfoRow(label = "Сборка", value = system.buildId.ifBlank { "—" })
            if (firstCheck && refreshing) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Проверяю Root, Vector и сборку…",
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
            }
            if (!firstCheck && !system.buildSupported) {
                Spacer(Modifier.height(10.dp))
                StatusBanner(
                    tone = BannerTone.WARNING,
                    icon = KollaIcons.Warning,
                    title = "Другая сборка OriginOS",
                    body = "Твики собраны и проверены для ${KollaCatalog.TARGET_BUILD}. На другой сборке " +
                        "включайте их по одному и проверяйте результат после перезапуска.",
                    actionLabel = "Проверить снова",
                    onAction = onRefresh,
                )
            }
            if (systemOnlyErrors.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                InlineCallout(
                    tone = BannerTone.WARNING,
                    icon = KollaIcons.Warning,
                    text = "Ошибки проверки системы:\n" + systemOnlyErrors.joinToString("\n") { "• $it" },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Root prerequisite
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RootPrerequisiteCard(
    rootActive: Boolean,
    guideExpanded: Boolean,
    onToggleGuide: () -> Unit,
    onCheck: () -> Unit,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                ToneTile(
                    icon = KollaIcons.Root,
                    container = m.tertiaryContainer,
                    content = m.onTertiaryContainer,
                    size = 40.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Root",
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    StatusLine(
                        dotColor = if (rootActive) m.primary else ext.warning,
                        text = if (rootActive) "Активен · временно" else "Нет доступа",
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (rootActive) {
                    "Root действует до перезагрузки устройства. После перезагрузки его нужно запустить снова и выдать доступ заново."
                } else {
                    "Без Root доступны только диагностика, журнал и откат."
                },
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                KollaTonalButton(
                    text = "Проверить снова",
                    onClick = onCheck,
                    icon = KollaIcons.Refresh,
                    height = 44.dp,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                KollaTextButton(
                    text = if (guideExpanded) "Скрыть инструкцию" else "Как включить Root",
                    onClick = onToggleGuide,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            AnimatedVisibility(visible = guideExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                ) {
                    RootGuide()
                }
            }
        }
    }
}

@Composable
private fun RootGuide() {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = m.surfaceContainer,
        border = BorderStroke(1.dp, ext.line),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GuideStep(1, "Запустите временный Root: OneTap Root → Модули → Root-доступ приложений (или KernelSU Manager).")
            GuideStep(2, "Откройте KernelSU Manager → «Суперпользователь».")
            GuideStep(3, "Выдайте доступ приложению com.kolla.tweaks.")
            GuideStep(4, "Вернитесь в Kolla Tweaks и нажмите «Проверить снова».")
            InlineCallout(
                tone = BannerTone.INFO,
                icon = KollaIcons.Info,
                text = "Root временный: он действует до перезагрузки устройства и после неё теряется.",
            )
        }
    }
}

@Composable
private fun GuideStep(number: Int, text: String) {
    val m = KollaTheme.colors.material
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(m.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = KollaMono.label(size = 11, line = 14, tracking = 0.0, weight = FontWeight.Bold),
                color = m.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = m.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(top = 2.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Vector prerequisite
// ---------------------------------------------------------------------------------------------

@Composable
private fun VectorPrerequisiteCard(
    vector: VectorSnapshot,
    onRefresh: () -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val bound = vector.bound
    val cliOnly = !bound && vector.cliAvailable
    val dotColor = when {
        bound -> m.primary
        cliOnly -> ext.warning
        else -> m.error
    }
    val framework = vectorFrameworkLine(vector)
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
                        text = "Vector (LSPosed)",
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    StatusLine(dotColor = dotColor, text = vectorStatusLabel(vector))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    bound -> "Сервис Vector подключён: scope и запущенные цели читаются напрямую."
                    cliOnly -> "Vector отвечает только через vector-cli: binder сервиса не подключён."
                    else -> "Vector не найден или не запущен. Проверьте Vector (LSPosed)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
            if (cliOnly) {
                Spacer(Modifier.height(8.dp))
                InlineCallout(
                    tone = BannerTone.WARNING,
                    icon = KollaIcons.Warning,
                    text = "Binder не подключён: горячая перезагрузка модуля и live-статус целей " +
                        "недоступны, scope читаются через CLI. Перезапустите Vector Manager или " +
                        "System UI, чтобы подключить сервис.",
                )
            } else if (!bound) {
                Spacer(Modifier.height(8.dp))
                InlineCallout(
                    tone = BannerTone.WARNING,
                    icon = KollaIcons.Info,
                    text = "Установите и запустите Vector (LSPosed), включите модуль Kolla Tweaks и " +
                        "выдайте ему scope com.android.systemui и com.vivo.gamecube.",
                )
            }
            if (framework.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                MonoInfoRow(label = "Фреймворк", value = framework)
            }
            Spacer(Modifier.height(2.dp))
            MonoInfoRow(
                label = "Scope",
                value = vector.scopes.joinToString(", ").ifBlank { "не выданы" },
            )
            Spacer(Modifier.height(10.dp))
            InlineCallout(
                tone = BannerTone.INFO,
                icon = KollaIcons.Info,
                text = "Изменения scope и включение модуля применяются к System UI и GameCube " +
                    "только после перезапуска этих процессов.",
            )
            Spacer(Modifier.height(10.dp))
            KollaTonalButton(
                text = "Проверить снова",
                onClick = onRefresh,
                icon = KollaIcons.Refresh,
                height = 44.dp,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Module + scopes + running targets
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModulePrerequisiteCard(
    vector: VectorSnapshot,
    rootActive: Boolean,
    safeMode: Boolean,
    onGrantRecommended: () -> Unit,
    onGrantScope: (String) -> Unit,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val moduleEnabled = vector.effectiveEnabled
    val missing = KollaCatalog.RECOMMENDED_SCOPES.filter { it !in vector.scopes }
    val canGrant = rootActive && !safeMode
    val showRecommendedButton = missing.isNotEmpty() || moduleEnabled == false
    val statusDot = when (moduleEnabled) {
        true -> m.primary
        false -> ext.warning
        null -> m.outline
    }
    val tileContainer = when (moduleEnabled) {
        true -> m.primaryContainer
        false -> ext.warningContainer
        null -> m.surfaceContainerHigh
    }
    val tileContent = when (moduleEnabled) {
        true -> m.onPrimaryContainer
        false -> ext.onWarningContainer
        null -> m.onSurfaceVariant
    }
    SystemCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ToneTile(
                    icon = KollaIcons.Tweaks,
                    container = tileContainer,
                    content = tileContent,
                    size = 40.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Модуль Kolla Tweaks",
                        style = MaterialTheme.typography.titleMedium,
                        color = m.onSurface,
                    )
                    Spacer(Modifier.height(1.dp))
                    StatusLine(dotColor = statusDot, text = vectorModuleStateLabel(vector))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when (moduleEnabled) {
                    true -> "Модуль включён в Vector. Scope ниже показывают, какие процессы видят хуки Kolla Tweaks."
                    false -> "Модуль Kolla Tweaks выключен в Vector. Включите его в Vector Manager и перезапустите System UI и GameCube."
                    null -> "Не удалось определить, включён ли модуль. Нажмите «Проверить снова» или проверьте Vector Manager."
                },
                style = MaterialTheme.typography.bodySmall,
                color = m.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            EyebrowLabel("Scope модуля")
            Spacer(Modifier.height(2.dp))
            KollaCatalog.RECOMMENDED_SCOPES.forEach { scope ->
                val granted = scope in vector.scopes
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = scope,
                        style = KollaMono.value,
                        color = if (granted) m.onSurface else m.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    ScopeStateBadge(granted = granted)
                    if (!granted) {
                        Spacer(Modifier.width(2.dp))
                        KollaTextButton(
                            text = "Выдать",
                            onClick = { onGrantScope(scope) },
                            enabled = canGrant,
                        )
                    }
                }
            }
            if (showRecommendedButton) {
                Spacer(Modifier.height(4.dp))
                KollaTonalButton(
                    text = "Выдать scope",
                    onClick = onGrantRecommended,
                    enabled = canGrant,
                    height = 44.dp,
                )
                if (!canGrant) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (!rootActive) {
                            "Требуется Root: запустите временный Root и выдайте доступ com.kolla.tweaks."
                        } else {
                            "Недоступно в безопасном режиме."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = m.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            EyebrowLabel("Запущенные цели Vector")
            Spacer(Modifier.height(2.dp))
            if (vector.targets.isEmpty()) {
                Text(
                    text = if (vector.bound) {
                        "Запущенные процессы с модулем не найдены. Они появятся, когда System UI " +
                            "или GameCube запустятся с модулем."
                    } else {
                        "Список целей доступен только при подключённом Vector binder."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                )
            } else {
                vector.targets.forEach { target -> VectorTargetRow(target) }
            }
            if (vector.errors.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                InlineCallout(
                    tone = BannerTone.WARNING,
                    icon = KollaIcons.Warning,
                    text = "Ошибки Vector:\n" + vector.errors.joinToString("\n") { "• $it" },
                )
            }
        }
    }
}

@Composable
private fun VectorTargetRow(target: VectorTargetInfo) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val container: Color
    val content: Color
    val icon: ImageVector?
    when (target.state.uppercase(Locale.ROOT)) {
        "UP_TO_DATE" -> {
            container = ext.successContainer
            content = ext.onSuccessContainer
            icon = KollaIcons.Check
        }
        "STALE" -> {
            container = ext.warningContainer
            content = ext.onWarningContainer
            icon = KollaIcons.Restart
        }
        "RELOADING" -> {
            container = ext.infoContainer
            content = ext.onInfoContainer
            icon = null
        }
        "FAILED" -> {
            container = m.errorContainer
            content = m.onErrorContainer
            icon = KollaIcons.Error
        }
        else -> {
            container = m.surfaceContainerHighest
            content = m.onSurfaceVariant
            icon = KollaIcons.Info
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = target.processName,
                style = KollaMono.value,
                color = m.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "PID ${target.pid} · v${target.loadedVersionCode}",
                style = KollaMono.meta,
                color = m.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        BadgePill(
            text = vectorTargetStateLabel(target.state),
            container = container,
            content = content,
            leading = if (icon != null) {
                { Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(11.dp)) }
            } else {
                null
            },
        )
    }
}
