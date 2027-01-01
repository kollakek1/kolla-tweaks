package com.kolla.tweaks.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.kolla.tweaks.core.model.EngineState
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.GlobalOperation
import com.kolla.tweaks.core.model.ImportPreview
import com.kolla.tweaks.core.model.UnavailableAction
import com.kolla.tweaks.feature.Backend
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.Risk
import com.kolla.tweaks.feature.TweakConfig
import com.kolla.tweaks.ui.theme.ThemeMode

/**
 * UI state models shared by [AppViewModel], the navigation shell and every screen.
 * Screens read [AppUiState] and call methods on [AppViewModel]; no screen owns engine state.
 */

// ---------------------------------------------------------------------------------------------
// Navigation
// ---------------------------------------------------------------------------------------------

enum class KollaTab(val label: String) {
    HOME("Главная"),
    TWEAKS("Твики"),
    ROLLBACK("Откат"),
    SYSTEM("Система"),
    SETTINGS("Настройки"),
}

enum class SystemPane(val label: String) {
    OVERVIEW("Обзор"),
    JOURNAL("Журнал"),
    CHECKS("Проверки"),
}

data class TweaksNavState(
    val categoryId: String? = null,
    val query: String = "",
    val filter: TweaksFilter = TweaksFilter(),
)

data class SystemNavState(
    val pane: SystemPane = SystemPane.OVERVIEW,
    val journalTweakId: String? = null,
    /** Incremented when another screen asks to expand the «Как включить Root» guide. */
    val prereqFocusTick: Int = 0,
)

data class NavState(
    val tab: KollaTab = KollaTab.HOME,
    /** True while the pushed Root-инструменты screen is on top of the current tab. */
    val rootTools: Boolean = false,
    val tweaks: TweaksNavState = TweaksNavState(),
    val system: SystemNavState = SystemNavState(),
    /** Incremented when Home's search button opens the Tweaks tab and should focus the field. */
    val focusSearchTick: Int = 0,
    /** Incremented when the already selected dock tab is tapped again (scroll lists to top). */
    val tabReselectTick: Int = 0,
)

// ---------------------------------------------------------------------------------------------
// Filters
// ---------------------------------------------------------------------------------------------

enum class StatusFilter(val label: String) {
    ENABLED("Включённые"),
    PENDING("Ждут перезапуск"),
    DIRTY("С изменениями"),
    ERROR("С ошибкой"),
    UNAVAILABLE("Недоступные"),
}

/** Filter of the Tweaks hub. Groups combine with AND; empty group = no constraint. */
data class TweaksFilter(
    val status: StatusFilter? = null,
    val sources: Set<Backend> = emptySet(),
    val risks: Set<Risk> = emptySet(),
) {
    /** Number of non-default filter groups (0..3) shown on the filter button badge. */
    val activeGroupCount: Int
        get() = (if (status != null) 1 else 0) +
            (if (sources.isNotEmpty()) 1 else 0) +
            (if (risks.isNotEmpty()) 1 else 0)

    val isActive: Boolean get() = activeGroupCount > 0

    fun toggleStatus(value: StatusFilter): TweaksFilter =
        copy(status = if (status == value) null else value)

    fun toggleSource(value: Backend): TweaksFilter =
        copy(sources = if (value in sources) sources - value else sources + value)

    fun toggleRisk(value: Risk): TweaksFilter =
        copy(risks = if (value in risks) risks - value else risks + value)

    companion object {
        val NONE = TweaksFilter()
    }
}

// ---------------------------------------------------------------------------------------------
// Feature card model
// ---------------------------------------------------------------------------------------------

enum class BusyKind { APPLYING, ROLLING_BACK }

/** Single status chip of a card, in priority order (design.md §3.7). OFF renders no chip. */
enum class TweakStatus {
    APPLYING,
    ROLLING_BACK,
    UNAVAILABLE,
    ERROR,
    NEEDS_RESTART,
    DRAFT_DIRTY,
    APPLIED,
    OFF,
}

/**
 * Everything [com.kolla.tweaks.ui.components.FeatureToggleCard] needs, derived purely from the
 * engine state + local UI state by [AppUiState.cardUi]. Never contains fake runtime data.
 */
data class TweakCardUi(
    val spec: FeatureSpec,
    /** Visible switch position: saved intent, or the in-flight target while busy. */
    val checked: Boolean,
    val applied: Boolean,
    val pendingRestart: RestartTarget?,
    val error: String?,
    val rollbackFailed: Boolean,
    val unavailable: String?,
    val unavailableAction: UnavailableAction,
    val residual: String?,
    val savedOptions: TweakConfig,
    val draft: TweakConfig,
    val draftDirty: Boolean,
    val expanded: Boolean,
    val busy: BusyKind?,
    val status: TweakStatus,
    val canRollback: Boolean,
    /** Switch / footer / options editable. */
    val canInteract: Boolean,
    /** Rollback / retry rollback allowed (also in safe mode and when unavailable). */
    val canRollbackNow: Boolean,
    val safeMode: Boolean,
    val globalLocked: Boolean,
    val ready: Boolean,
    val showTechnicalIds: Boolean,
    val verifiedAt: Long?,
    val detail: List<Pair<String, String>>,
    val lastTxId: String?,
) {
    val canApplyDraft: Boolean get() = draftDirty && canInteract
}

// ---------------------------------------------------------------------------------------------
// Confirmations
// ---------------------------------------------------------------------------------------------

enum class ConfirmTone { PRIMARY, WARNING, DESTRUCTIVE, INFO, NEUTRAL }

enum class ConfirmKind {
    ENABLE,
    APPLY_OPTIONS,
    ROLLBACK,
    RESTART,
    SOFT_REBOOT,
    COLD_REBOOT,
    DISABLE_ALL,
    SAFE_MODE,
    RESTORE_POINT,
    CLEAR_RESTORE_POINTS,
    CLEAR_JOURNAL,
    OTHER,
}

/** One «old → new» row inside a confirmation dialog. Built from live state, never fabricated. */
data class DiffRow(val label: String, val from: String, val to: String)

/**
 * Pending confirmation shown through [com.kolla.tweaks.ui.components.KollaConfirmDialog].
 * Nothing changes on the device until [AppViewModel.confirmPending] runs [action].
 */
data class ConfirmRequest(
    val kind: ConfirmKind,
    val title: String,
    val body: String? = null,
    val icon: ImageVector? = null,
    /** Category id or `root_tools`: paints the header icon tile with the family tint. */
    val familyId: String? = null,
    val rows: List<DiffRow> = emptyList(),
    val rowsTitle: String? = null,
    /** Key/value summary rows (global reset, safe mode, restore point). */
    val summary: List<Pair<String, String>> = emptyList(),
    val backends: Set<Backend> = emptySet(),
    val risk: Risk? = null,
    val restartNote: String? = null,
    val warning: String? = null,
    val note: String? = null,
    val residualNote: String? = null,
    val requireRiskCheckbox: Boolean = false,
    val checkboxLabel: String = "Понимаю риск и хочу продолжить",
    val primaryLabel: String,
    val secondaryLabel: String = "Отмена",
    val tone: ConfirmTone = ConfirmTone.PRIMARY,
    val action: UiAction,
)

/** Executable intent behind a confirmation or a snackbar action. */
sealed interface UiAction {
    data class Enable(val featureId: String, val options: TweakConfig, val dropDraft: Boolean = false) : UiAction
    data class ApplyOptions(val featureId: String, val options: TweakConfig, val dropDraft: Boolean = false) : UiAction
    data class Rollback(val featureId: String) : UiAction
    data class UndoEnable(val featureId: String) : UiAction
    data class Reenable(val featureId: String) : UiAction
    data class RestartTarget(val target: com.kolla.tweaks.feature.RestartTarget) : UiAction
    data object SoftReboot : UiAction
    data class ColdReboot(val featureId: String? = null) : UiAction
    data object DisableAll : UiAction
    data class SetSafeMode(val enabled: Boolean) : UiAction
    data class GrantScopes(val scopes: List<String>) : UiAction
    data object GrantRecommendedScopes : UiAction
    data class OpenJournal(val featureId: String? = null) : UiAction
    data class RestorePointRestore(val id: String) : UiAction
    data object ClearRestorePoints : UiAction
    data object ClearJournal : UiAction
    data object Refresh : UiAction
}

enum class MessageTone { INFO, ERROR, SUCCESS }

/** Snackbar request. Only one is shown at a time; a newer one replaces the older. */
data class UiMessage(
    val id: Long,
    val text: String,
    val actionLabel: String? = null,
    val action: UiAction? = null,
    val tone: MessageTone = MessageTone.INFO,
)

// ---------------------------------------------------------------------------------------------
// Complete UI state
// ---------------------------------------------------------------------------------------------

data class AppUiState(
    val engine: EngineState = EngineState(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val showTechnicalIds: Boolean = false,
    val lastBackupAt: Long? = null,
    val nav: NavState = NavState(),
    /** Per-feature option drafts; absent = saved options. */
    val drafts: Map<String, TweakConfig> = emptyMap(),
    val expanded: Set<String> = emptySet(),
    /** Target switch positions while an enable/disable transaction is in flight. */
    val pendingTargets: Map<String, Boolean> = emptyMap(),
    val busyKinds: Map<String, BusyKind> = emptyMap(),
    val filterSheetOpen: Boolean = false,
    val confirm: ConfirmRequest? = null,
    val snackbar: UiMessage? = null,
    /** Overlay started by the UI itself (restarts / reboots); engine.globalOperation wins if set. */
    val localOverlay: GlobalOperation? = null,
    val importPreview: ImportPreview? = null,
    val importBusy: Boolean = false,
) {
    /**
     * Blocking overlay to render on top of everything, if any. UI-started operations (restarts,
     * reboots, import) carry the exact design copy and win while they are running; engine-initiated
     * operations (bulk rollback restart, AOD soft reboot) fall back to `engine.globalOperation`.
     */
    val overlay: GlobalOperation? get() = localOverlay ?: engine.globalOperation

    val safeMode: Boolean get() = engine.safeMode

    /** True when the hardware/system back should be consumed by UI state (dialog, pushed route, search, category). */
    val canHandleBack: Boolean
        get() = confirm != null ||
            filterSheetOpen ||
            nav.rootTools ||
            (nav.tab == KollaTab.TWEAKS && (nav.tweaks.query.isNotBlank() || nav.tweaks.categoryId != null)) ||
            (nav.tab == KollaTab.SYSTEM && nav.system.journalTweakId != null)

    /** Saved options resolved against the catalog defaults. */
    fun savedConfig(spec: FeatureSpec): TweakConfig =
        (engine.features[spec.id]?.options ?: spec.optionDefaults).resolved(spec.options)

    /** Draft options resolved against the catalog defaults (equals saved options when clean). */
    fun draftConfig(spec: FeatureSpec): TweakConfig =
        (drafts[spec.id] ?: savedConfig(spec)).resolved(spec.options)

    /** Derives the complete card model for [spec] from engine state + local UI state. */
    fun cardUi(spec: FeatureSpec): TweakCardUi {
        val fs: FeatureState? = engine.features[spec.id]
        val ready = engine.initialized && fs != null
        val saved = (fs?.options ?: spec.optionDefaults).resolved(spec.options)
        val draft = (drafts[spec.id] ?: saved).resolved(spec.options)
        val dirty = spec.options.isNotEmpty() && draft != saved
        val busy = busyKinds[spec.id] ?: if (fs?.busy == true) BusyKind.APPLYING else null
        val checked = pendingTargets[spec.id] ?: (fs?.enabled ?: false)
        val applied = fs?.applied ?: false
        val pendingRestart = fs?.pendingRestart
        val error = fs?.error
        val rollbackFailed = fs?.rollbackFailed ?: false
        val hasError = error != null || rollbackFailed
        val unavailable = fs?.unavailable
        val safeMode = engine.safeMode
        // Global lock: a blocking overlay is up, or any root transaction is running right now
        // (all mutations are serialized by the engine Mutex, so other cards wait their turn).
        val anyBusy = busyKinds.isNotEmpty() || engine.features.values.any { it.busy }
        val globalLocked = engine.globalOperation != null || localOverlay != null || anyBusy

        val status = when {
            busy != null -> if (busy == BusyKind.ROLLING_BACK) TweakStatus.ROLLING_BACK else TweakStatus.APPLYING
            unavailable != null -> TweakStatus.UNAVAILABLE
            hasError -> TweakStatus.ERROR
            pendingRestart != null -> TweakStatus.NEEDS_RESTART
            dirty -> TweakStatus.DRAFT_DIRTY
            checked && applied -> TweakStatus.APPLIED
            else -> TweakStatus.OFF
        }
        val canRollback = (fs?.enabled ?: false) || applied || pendingRestart != null || rollbackFailed
        val canInteract = ready && !safeMode && unavailable == null && !rollbackFailed &&
            busy == null && !anyBusy && engine.globalOperation == null && localOverlay == null
        val canRollbackNow = ready && canRollback && busy == null && !anyBusy &&
            engine.globalOperation == null && localOverlay == null

        return TweakCardUi(
            spec = spec,
            checked = checked,
            applied = applied,
            pendingRestart = pendingRestart,
            error = error,
            rollbackFailed = rollbackFailed,
            unavailable = unavailable,
            unavailableAction = fs?.unavailableAction ?: UnavailableAction.NONE,
            residual = fs?.residual,
            savedOptions = saved,
            draft = draft,
            draftDirty = dirty,
            expanded = spec.id in expanded,
            busy = busy,
            status = status,
            canRollback = canRollback,
            canInteract = canInteract,
            canRollbackNow = canRollbackNow,
            safeMode = safeMode,
            globalLocked = globalLocked,
            ready = ready,
            showTechnicalIds = showTechnicalIds,
            verifiedAt = fs?.verifiedAt,
            detail = fs?.detail.orEmpty(),
            lastTxId = fs?.lastTxId,
        )
    }

    fun cardsFor(specs: List<FeatureSpec>): List<TweakCardUi> = specs.map(::cardUi)
}
