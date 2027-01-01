package com.kolla.tweaks.ui

import android.app.Application
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kolla.tweaks.KollaApp
import com.kolla.tweaks.core.KollaEngine
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.GlobalOperation
import com.kolla.tweaks.core.model.ImportPreview
import com.kolla.tweaks.core.model.OperationResult
import com.kolla.tweaks.core.model.UnavailableAction
import com.kolla.tweaks.data.SettingsStore
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.Risk
import com.kolla.tweaks.feature.TweakConfig
import com.kolla.tweaks.ui.components.categoryIcon
import com.kolla.tweaks.ui.components.formatOptionValue
import com.kolla.tweaks.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Single state holder of the Kolla Tweaks UI.
 *
 * - Engine access: `(application as KollaApp).container.engine` (the [KollaEngine] contract).
 * - [state] carries the latest `EngineState` plus all UI-only state (navigation, drafts, dialogs,
 *   snackbar, overlay). Screens never call the engine directly: they call methods of this VM so the
 *   confirmation matrix, snackbars, drafts and global locks stay in one place.
 * - Other UI agents (Rollback / System / Settings / Root tools) use:
 *   navigation: [openRollback], [openSystem], [openRootTools], [closeRootTools], [setSystemPane];
 *   requests with confirmation: [rollback], [restartTarget], [softReboot], [coldReboot],
 *   [disableAll], [setSafeMode], [restorePoint], [clearJournal], [clearRestorePoints],
 *   [grantScopes], [grantRecommendedScopes];
 *   direct calls: [refresh], [checkRoot], [hotReload], [runChecks], [fetchModuleLog],
 *   [createRestorePoint], [deleteRestorePoint], [setRestorePointLimit], [exportBackup],
 *   [markBackupExported], [previewImport], [applyImport], [clearImportPreview];
 *   custom confirmation: [requestConfirm] + [dismissConfirm] + any [UiAction];
 *   feedback: [showMessage] (via [perform] or the UiAction overload).
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application = application
    private val engine: KollaEngine = (application as KollaApp).container.engine
    private val uiPrefs = SettingsStore.ui(application)

    private val initialThemeMode = ThemeMode.fromStorage(readUiString(KEY_THEME_MODE))

    private val _state = MutableStateFlow(
        AppUiState(
            engine = engine.state.value,
            themeMode = initialThemeMode,
            showTechnicalIds = readUiBool(KEY_SHOW_TECH_IDS, false),
            lastBackupAt = readUiLong(KEY_LAST_BACKUP_AT),
        ),
    )

    /** Complete UI state. Collect with `collectAsStateWithLifecycle()` in screens / the shell. */
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val _themeMode = MutableStateFlow(initialThemeMode)

    /** Theme mode only, so `MainActivity` does not recompose the whole tree on every state change. */
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private var messageSeq: Long = 0L
    private var lastResumeRefreshAt: Long = 0L

    init {
        viewModelScope.launch {
            engine.state.collect { engineState ->
                _state.update { current -> current.copy(engine = engineState) }
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Local preferences
    // -----------------------------------------------------------------------------------------

    private fun readUiString(key: String): String? =
        runCatching { uiPrefs.getString(key, null) }.getOrNull()

    private fun readUiBool(key: String, default: Boolean): Boolean =
        runCatching { uiPrefs.getBoolean(key, default) }.getOrDefault(default)

    private fun readUiLong(key: String): Long? =
        runCatching { uiPrefs.getLong(key, 0L) }.getOrNull()?.takeIf { it > 0L }

    // -----------------------------------------------------------------------------------------
    // Navigation
    // -----------------------------------------------------------------------------------------

    /** Dock tab tap: switches `backStack = [Tab(tab)]`; re-tapping the active tab bumps [NavState.tabReselectTick]. */
    fun selectTab(tab: KollaTab) {
        _state.update { s ->
            val nav = s.nav
            if (nav.tab == tab && !nav.rootTools) {
                s.copy(filterSheetOpen = false, nav = nav.copy(tabReselectTick = nav.tabReselectTick + 1))
            } else {
                s.copy(filterSheetOpen = false, nav = nav.copy(tab = tab, rootTools = false))
            }
        }
    }

    /** Opens the Tweaks tab; [categoryId] = null shows the overview. Clears search + filters by default. */
    fun openTweaks(categoryId: String? = null, clearSearch: Boolean = true) {
        _state.update { s ->
            val tweaks = s.nav.tweaks
            s.copy(
                filterSheetOpen = false,
                nav = s.nav.copy(
                    tab = KollaTab.TWEAKS,
                    rootTools = false,
                    tweaks = tweaks.copy(
                        categoryId = categoryId,
                        query = if (clearSearch) "" else tweaks.query,
                        filter = if (clearSearch) TweaksFilter.NONE else tweaks.filter,
                    ),
                ),
            )
        }
    }

    /** Home search button: switches to Tweaks, clears category + filters and focuses the search field. */
    fun openTweaksSearch() {
        _state.update { s ->
            s.copy(
                filterSheetOpen = false,
                nav = s.nav.copy(
                    tab = KollaTab.TWEAKS,
                    rootTools = false,
                    tweaks = TweaksNavState(categoryId = null, query = "", filter = TweaksFilter.NONE),
                    focusSearchTick = s.nav.focusSearchTick + 1,
                ),
            )
        }
    }

    /** Active tweak row on Home: opens the Tweaks tab on the feature's category and expands its card. */
    fun openTweaksForFeature(featureId: String) {
        val spec = KollaCatalog.feature(featureId) ?: return
        _state.update { s ->
            s.copy(
                filterSheetOpen = false,
                expanded = s.expanded + featureId,
                nav = s.nav.copy(
                    tab = KollaTab.TWEAKS,
                    rootTools = false,
                    tweaks = TweaksNavState(categoryId = spec.categoryId, query = "", filter = TweaksFilter.NONE),
                ),
            )
        }
    }

    fun openRollback() {
        _state.update { it.copy(filterSheetOpen = false, nav = it.nav.copy(tab = KollaTab.ROLLBACK, rootTools = false)) }
    }

    /** System tab. [focusPrereq] bumps the tick used by System → Обзор to expand the root / Vector guide. */
    fun openSystem(
        pane: SystemPane = SystemPane.OVERVIEW,
        journalTweakId: String? = null,
        focusPrereq: Boolean = false,
    ) {
        _state.update { s ->
            val sys = s.nav.system
            s.copy(
                filterSheetOpen = false,
                nav = s.nav.copy(
                    tab = KollaTab.SYSTEM,
                    rootTools = false,
                    system = sys.copy(
                        pane = pane,
                        journalTweakId = journalTweakId,
                        prereqFocusTick = if (focusPrereq) sys.prereqFocusTick + 1 else sys.prereqFocusTick,
                    ),
                ),
            )
        }
    }

    fun setSystemPane(pane: SystemPane, journalTweakId: String? = null) {
        _state.update {
            it.copy(nav = it.nav.copy(system = it.nav.system.copy(pane = pane, journalTweakId = journalTweakId)))
        }
    }

    fun openRootTools() {
        _state.update { it.copy(filterSheetOpen = false, nav = it.nav.copy(rootTools = true)) }
    }

    fun closeRootTools() {
        _state.update { it.copy(nav = it.nav.copy(rootTools = false)) }
    }

    /**
     * Back precedence (design.md §2.3): close dialog/sheet → pop pushed route → clear search →
     * leave category to overview → clear journal tweak filter → false (system handles back).
     */
    fun handleBack(): Boolean {
        val s = _state.value
        return when {
            s.confirm != null -> {
                dismissConfirm()
                true
            }
            s.filterSheetOpen -> {
                setFilterSheetOpen(false)
                true
            }
            s.nav.rootTools -> {
                closeRootTools()
                true
            }
            s.nav.tab == KollaTab.TWEAKS && s.nav.tweaks.query.isNotBlank() -> {
                setTweaksQuery("")
                true
            }
            s.nav.tab == KollaTab.TWEAKS && s.nav.tweaks.categoryId != null -> {
                setTweaksCategory(null)
                true
            }
            s.nav.tab == KollaTab.SYSTEM && s.nav.system.journalTweakId != null -> {
                setSystemPane(SystemPane.JOURNAL, null)
                true
            }
            else -> false
        }
    }

    // -----------------------------------------------------------------------------------------
    // Tweaks hub state
    // -----------------------------------------------------------------------------------------

    fun setTweaksQuery(query: String) {
        _state.update { it.copy(nav = it.nav.copy(tweaks = it.nav.tweaks.copy(query = query))) }
    }

    fun setTweaksCategory(categoryId: String?) {
        _state.update { it.copy(nav = it.nav.copy(tweaks = it.nav.tweaks.copy(categoryId = categoryId))) }
    }

    fun setTweaksFilter(filter: TweaksFilter) {
        _state.update { it.copy(nav = it.nav.copy(tweaks = it.nav.tweaks.copy(filter = filter))) }
    }

    fun clearTweaksFilters() = setTweaksFilter(TweaksFilter.NONE)

    fun setFilterSheetOpen(open: Boolean) {
        _state.update { it.copy(filterSheetOpen = open) }
    }

    fun toggleExpanded(featureId: String) {
        _state.update { s ->
            s.copy(expanded = if (featureId in s.expanded) s.expanded - featureId else s.expanded + featureId)
        }
    }

    fun setExpanded(featureId: String, expanded: Boolean) {
        _state.update { s ->
            s.copy(expanded = if (expanded) s.expanded + featureId else s.expanded - featureId)
        }
    }

    /** Replaces the local option draft of a feature; drops the draft when it equals the saved config. */
    fun setDraft(featureId: String, config: TweakConfig) {
        val spec = KollaCatalog.feature(featureId) ?: return
        _state.update { s ->
            val saved = s.savedConfig(spec)
            val resolved = config.resolved(spec.options)
            s.copy(drafts = if (resolved == saved) s.drafts - featureId else s.drafts + (featureId to resolved))
        }
    }

    fun resetDraft(featureId: String) {
        _state.update { it.copy(drafts = it.drafts - featureId) }
    }

    // -----------------------------------------------------------------------------------------
    // Appearance / local settings
    // -----------------------------------------------------------------------------------------

    fun setThemeMode(mode: ThemeMode) {
        uiPrefs.edit().putString(KEY_THEME_MODE, mode.storageValue).apply()
        _themeMode.value = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setShowTechnicalIds(enabled: Boolean) {
        uiPrefs.edit().putBoolean(KEY_SHOW_TECH_IDS, enabled).apply()
        _state.update { it.copy(showTechnicalIds = enabled) }
    }

    // -----------------------------------------------------------------------------------------
    // Snackbar + confirmations
    // -----------------------------------------------------------------------------------------

    /** Shows a snackbar; a newer message replaces the current one. Action labels use the long duration. */
    fun showMessage(
        text: String,
        actionLabel: String? = null,
        action: UiAction? = null,
        tone: MessageTone = MessageTone.INFO,
    ) {
        val id = ++messageSeq
        val hasAction = actionLabel != null && action != null
        _state.update {
            it.copy(
                snackbar = UiMessage(
                    id = id,
                    text = text,
                    actionLabel = if (hasAction) actionLabel else null,
                    action = if (hasAction) action else null,
                    tone = tone,
                ),
            )
        }
    }

    /** Called by the snackbar host once the message is gone (timeout, swipe or action). */
    fun consumeMessage(id: Long) {
        _state.update { s -> if (s.snackbar?.id == id) s.copy(snackbar = null) else s }
    }

    /** Called by the snackbar host when the user pressed the action button. */
    fun onSnackbarAction(id: Long) {
        val msg = _state.value.snackbar ?: return
        if (msg.id != id) return
        _state.update { it.copy(snackbar = null) }
        msg.action?.let { perform(it) }
    }

    /** Shows [KollaConfirmDialog] with a custom request (other screens may build their own). */
    fun requestConfirm(request: ConfirmRequest) {
        _state.update { it.copy(confirm = request) }
    }

    fun dismissConfirm() {
        _state.update { it.copy(confirm = null) }
    }

    /** Executes the pending confirmation's action. Nothing happens without this call. */
    fun confirmPending() {
        val request = _state.value.confirm ?: return
        _state.update { it.copy(confirm = null) }
        perform(request.action)
    }

    /** Runs any [UiAction] (from a confirmation, a snackbar action or a screen). */
    fun perform(action: UiAction) {
        when (action) {
            is UiAction.Enable -> {
                val spec = KollaCatalog.feature(action.featureId) ?: return
                launchEnable(spec, action.options, action.dropDraft)
            }
            is UiAction.ApplyOptions -> {
                val spec = KollaCatalog.feature(action.featureId) ?: return
                launchApplyOptions(spec, action.options, action.dropDraft)
            }
            is UiAction.Rollback -> {
                val spec = KollaCatalog.feature(action.featureId) ?: return
                launchRollback(spec, undoAvailable = false)
            }
            is UiAction.UndoEnable -> {
                val spec = KollaCatalog.feature(action.featureId) ?: return
                launchRollback(spec, undoAvailable = false)
            }
            is UiAction.Reenable -> setEnabled(action.featureId, true)
            is UiAction.RestartTarget -> launchRestartTarget(action.target)
            UiAction.SoftReboot -> launchSoftReboot()
            is UiAction.ColdReboot -> launchColdReboot()
            UiAction.DisableAll -> launchDisableAll()
            is UiAction.SetSafeMode -> launchSetSafeMode(action.enabled)
            is UiAction.GrantScopes -> grantScopes(action.scopes)
            UiAction.GrantRecommendedScopes -> grantRecommendedScopes()
            is UiAction.OpenJournal -> openSystem(pane = SystemPane.JOURNAL, journalTweakId = action.featureId)
            is UiAction.RestorePointRestore -> launchRestorePoint(action.id)
            UiAction.ClearRestorePoints -> launchClearRestorePoints()
            UiAction.ClearJournal -> launchClearJournal()
            UiAction.Refresh -> refresh()
        }
    }

    // -----------------------------------------------------------------------------------------
    // Feature operations (confirmation matrix, design.md §4.2)
    // -----------------------------------------------------------------------------------------

    /**
     * Switch handler. ON: low risk applies immediately (snackbar with «Отменить»), medium/high open
     * [KollaConfirmDialog] (high risk requires the checkbox; SOFT_REBOOT primary is «Включить и
     * перезагрузить»). OFF: same rules as [rollback].
     */
    fun setEnabled(featureId: String, enabled: Boolean) {
        val spec = KollaCatalog.feature(featureId) ?: return
        val card = _state.value.cardUi(spec)
        if (!card.canInteract) return
        if (enabled == card.checked) return
        if (enabled) {
            val fromDraft = card.draftDirty
            requestEnable(spec, card, if (fromDraft) card.draft else card.savedOptions, fromDraft = fromDraft)
        } else {
            requestRollback(spec, card)
        }
    }

    /**
     * «Применить изменения» / «Включить с этими настройками» in the draft footer.
     * OFF → same matrix as enabling with draft options; ON → low risk immediate, medium only with
     * a restart line, high always confirms with the risk checkbox.
     */
    fun applyDraft(featureId: String) {
        val spec = KollaCatalog.feature(featureId) ?: return
        val card = _state.value.cardUi(spec)
        if (!card.draftDirty) return
        if (!card.checked) {
            if (!card.canInteract) return
            requestEnable(spec, card, card.draft, fromDraft = true)
            return
        }
        if (!card.canInteract) return
        val options = card.draft
        val needConfirm = when (spec.risk) {
            Risk.LOW -> false
            Risk.MEDIUM -> spec.restart != RestartTarget.NONE
            Risk.HIGH -> true
        }
        if (!needConfirm) {
            launchApplyOptions(spec, options, dropDraft = true)
            return
        }
        val high = spec.risk == Risk.HIGH
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.APPLY_OPTIONS,
                title = "Применить изменения «${spec.title}»?",
                body = "Kolla применит новые значения и проверит результат.",
                icon = KollaIconsEdit,
                familyId = spec.categoryId,
                rows = optionsDiffRows(spec, card.savedOptions, options),
                rowsTitle = "Что изменится",
                backends = spec.backends,
                risk = spec.risk,
                restartNote = applyRestartNote(spec.restart),
                warning = if (high) HIGH_RISK_WARNING else null,
                note = if (spec.restart != RestartTarget.NONE) "Текущие настройки продолжат работать до перезапуска." else null,
                requireRiskCheckbox = high,
                primaryLabel = "Применить",
                tone = if (high) ConfirmTone.WARNING else ConfirmTone.PRIMARY,
                action = UiAction.ApplyOptions(spec.id, options, dropDraft = true),
            ),
        )
    }

    /** «Откатить» / switch OFF. Applies the rollback rules of the confirmation matrix. */
    fun rollback(featureId: String) {
        val spec = KollaCatalog.feature(featureId) ?: return
        requestRollback(spec, _state.value.cardUi(spec))
    }

    private fun requestEnable(spec: FeatureSpec, card: TweakCardUi, options: TweakConfig, fromDraft: Boolean) {
        if (spec.risk == Risk.LOW) {
            launchEnable(spec, options, dropDraft = fromDraft)
            return
        }
        val high = spec.risk == Risk.HIGH
        val rows = buildList {
            add(DiffRow(label = "Состояние твика", from = if (card.checked) "включён" else "выключен", to = "включён"))
            addAll(optionsDiffRows(spec, card.savedOptions, options))
        }
        val restart = spec.restart
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.ENABLE,
                title = "Включить «${spec.title}»?",
                body = enableDialogBody(spec),
                icon = categoryIcon(spec.categoryId),
                familyId = spec.categoryId,
                rows = rows,
                rowsTitle = "Что изменится",
                backends = spec.backends,
                risk = spec.risk,
                restartNote = enableRestartNote(restart),
                warning = if (high) HIGH_RISK_WARNING else null,
                requireRiskCheckbox = high,
                primaryLabel = if (restart == RestartTarget.SOFT_REBOOT) "Включить и перезагрузить" else "Включить",
                tone = if (high) ConfirmTone.WARNING else ConfirmTone.PRIMARY,
                action = UiAction.Enable(spec.id, options, dropDraft = fromDraft),
            ),
        )
    }

    private fun requestRollback(spec: FeatureSpec, card: TweakCardUi) {
        if (!card.canRollbackNow) return
        val needsHostRestart = spec.restart == RestartTarget.SYSTEM_UI || spec.restart == RestartTarget.GAMECUBE
        val needConfirm = card.rollbackFailed || spec.risk == Risk.HIGH || needsHostRestart
        if (!needConfirm) {
            launchRollback(spec, undoAvailable = true)
            return
        }
        val rows = buildList {
            add(
                DiffRow(
                    label = "Состояние твика",
                    from = when {
                        card.rollbackFailed -> "откат не завершён"
                        card.pendingRestart != null -> "ждёт перезапуска"
                        card.checked -> "включён"
                        else -> "изменён"
                    },
                    to = if (card.rollbackFailed) "как было до Kolla" else "выключен",
                ),
            )
            for (option in spec.options) {
                val current = formatOptionValue(option, card.savedOptions)
                val initial = formatOptionValue(option, spec.optionDefaults)
                if (current != initial) {
                    add(DiffRow(label = option.title, from = current, to = "как было до Kolla"))
                }
            }
        }
        val restartSentence = rollbackRestartSentence(spec.restart)
        val warning = if (card.rollbackFailed) {
            "Откат не завершён. Значения могут остаться изменёнными. Kolla попробует вернуть исходные значения ещё раз."
        } else {
            null
        }
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.ROLLBACK,
                title = "Откатить «${spec.title}»?",
                body = "Kolla Tweaks вернёт значения, которые были до первого включения твика. " +
                    "Перед откатом автоматически создаётся точка восстановления.",
                icon = KollaRollbackIcon,
                familyId = spec.categoryId,
                rows = rows,
                rowsTitle = "Что изменится",
                backends = spec.backends,
                risk = spec.risk.takeIf { card.rollbackFailed },
                restartNote = restartSentence,
                warning = warning,
                residualNote = card.residual,
                primaryLabel = if (card.rollbackFailed) "Повторить откат" else "Откатить",
                tone = if (restartSentence != null || card.rollbackFailed) ConfirmTone.WARNING else ConfirmTone.PRIMARY,
                action = UiAction.Rollback(spec.id),
            ),
        )
    }

    private fun launchEnable(spec: FeatureSpec, options: TweakConfig, dropDraft: Boolean) {
        markBusy(spec.id, BusyKind.APPLYING, target = true)
        // A soft-reboot tweak (Fullscreen AOD) restarts Android inside the engine call: show the
        // blocking overlay right away instead of only a spinner on the card.
        val softReboot = spec.restart == RestartTarget.SOFT_REBOOT
        if (softReboot) setLocalOverlay(softRebootOverlay())
        viewModelScope.launch {
            val result = safeCall { engine.setEnabled(spec.id, true, options) }
            if (softReboot) clearLocalOverlay()
            clearBusy(spec.id)
            if (result.ok) {
                if (dropDraft) _state.update { it.copy(drafts = it.drafts - spec.id) }
                // Read the engine flow directly: the UI collector may not have processed the latest
                // emission yet at the moment the suspend call returns.
                val pending = engine.state.value.features[spec.id]?.pendingRestart
                when {
                    pending != null -> showPendingRestartMessage(spec, pending)
                    spec.risk == Risk.LOW -> showMessage(
                        text = "Включено: «${spec.title}»",
                        actionLabel = "Отменить",
                        action = UiAction.UndoEnable(spec.id),
                    )
                    else -> showMessage("Включено: «${spec.title}»")
                }
            } else {
                showOperationError(result, spec.id)
            }
        }
    }

    private fun launchApplyOptions(spec: FeatureSpec, options: TweakConfig, dropDraft: Boolean) {
        markBusy(spec.id, BusyKind.APPLYING, target = null)
        viewModelScope.launch {
            val result = safeCall { engine.applyOptions(spec.id, options) }
            clearBusy(spec.id)
            if (result.ok) {
                if (dropDraft) _state.update { it.copy(drafts = it.drafts - spec.id) }
                val pending = engine.state.value.features[spec.id]?.pendingRestart
                if (pending != null) {
                    showPendingRestartMessage(spec, pending)
                } else {
                    showMessage("Применено: «${spec.title}»")
                }
            } else {
                showOperationError(result, spec.id)
            }
        }
    }

    private fun launchRollback(spec: FeatureSpec, undoAvailable: Boolean) {
        markBusy(spec.id, BusyKind.ROLLING_BACK, target = false)
        viewModelScope.launch {
            val result = safeCall { engine.rollback(spec.id) }
            clearBusy(spec.id)
            if (result.ok) {
                val canUndo = undoAvailable && spec.risk == Risk.LOW
                showMessage(
                    text = "Выключено: «${spec.title}»",
                    actionLabel = if (canUndo) "Вернуть" else null,
                    action = if (canUndo) UiAction.Reenable(spec.id) else null,
                )
            } else {
                showOperationError(result, spec.id)
            }
        }
    }

    private fun showPendingRestartMessage(spec: FeatureSpec, target: RestartTarget) {
        showMessage(
            text = "Изменения записаны · нужен перезапуск ${restartTargetShort(target)}",
            actionLabel = if (target == RestartTarget.SOFT_REBOOT) "Перезагрузить" else "Перезапустить",
            action = UiAction.RestartTarget(target),
        )
    }

    /** «Недоступно» CTA: grant scopes via Vector CLI, or open System for Root / Vector guidance. */
    fun onUnavailableAction(featureId: String) {
        KollaCatalog.feature(featureId) ?: return
        val fs: FeatureState? = _state.value.engine.features[featureId]
        when (fs?.unavailableAction) {
            UnavailableAction.GRANT_SCOPES -> grantRecommendedScopes()
            UnavailableAction.GRANT_ROOT, UnavailableAction.OPEN_VECTOR ->
                openSystem(pane = SystemPane.OVERVIEW, focusPrereq = true)
            UnavailableAction.NONE, null -> refresh()
        }
    }

    // -----------------------------------------------------------------------------------------
    // Engine calls: refresh, diagnostics, Vector
    // -----------------------------------------------------------------------------------------

    /** Re-probes root, device, Vector and every feature. */
    fun refresh() {
        viewModelScope.launch { safeCall { engine.refresh(); OperationResult(true, "") } }
    }

    /** Called from the activity on every ON_RESUME; debounced to one refresh per 1.5 s. */
    fun onAppResume() {
        val now = System.currentTimeMillis()
        if (now - lastResumeRefreshAt < 1500L) return
        lastResumeRefreshAt = now
        refresh()
    }

    /** Root tools «Проверить root»: refreshes and reports whether temporary Root is active. */
    fun checkRoot() {
        viewModelScope.launch {
            safeCall { engine.refresh(); OperationResult(true, "") }
            val system = engine.state.value.system
            if (system.rootActive) {
                showMessage("Root активен · временно, до перезагрузки")
            } else {
                showMessage("Root не активен — запустите временный Root в KernelSU Manager")
            }
        }
    }

    fun grantScopes(scopes: List<String>) {
        if (scopes.isEmpty()) return
        viewModelScope.launch {
            val result = safeCall { engine.grantScopes(scopes) }
            if (result.ok) {
                showMessage(result.message.takeIf { it.isNotBlank() } ?: "Доступы выданы. Проверьте статус твиков.")
            } else {
                showOperationError(result)
            }
        }
    }

    fun grantRecommendedScopes() = grantScopes(KollaCatalog.RECOMMENDED_SCOPES)

    fun hotReload() {
        viewModelScope.launch {
            val result = safeCall { engine.hotReload() }
            if (result.ok) {
                showMessage(result.message.takeIf { it.isNotBlank() } ?: "Модуль перезагружен в запущенных процессах")
            } else {
                showOperationError(result)
            }
        }
    }

    fun runChecks() {
        viewModelScope.launch { safeCall { engine.runChecks(); OperationResult(true, "") } }
    }

    fun fetchModuleLog() {
        viewModelScope.launch { runCatching { engine.fetchModuleLog() } }
    }

    // -----------------------------------------------------------------------------------------
    // Service actions: restarts and reboots (always confirmed first)
    // -----------------------------------------------------------------------------------------

    /** Host restart of SYSTEM_UI / GAMECUBE, or soft reboot for SOFT_REBOOT: asks for confirmation. */
    fun restartTarget(target: RestartTarget) {
        when (target) {
            RestartTarget.NONE -> Unit
            RestartTarget.SOFT_REBOOT -> requestSoftReboot()
            RestartTarget.SYSTEM_UI, RestartTarget.GAMECUBE -> requestHostRestart(target)
        }
    }

    private fun requestHostRestart(target: RestartTarget) {
        val s = _state.value
        if (s.overlay != null) return
        val names = s.engine.pendingRestarts
            .filter { it.pendingRestart == target }
            .mapNotNull { KollaCatalog.feature(it.id)?.title }
        val isSystemUi = target == RestartTarget.SYSTEM_UI
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.RESTART,
                title = if (isSystemUi) "Перезапустить System UI?" else "Перезапустить GameCube?",
                body = if (isSystemUi) {
                    "Экран может моргнуть на несколько секунд."
                } else {
                    "Процесс GameCube будет перезапущен. Активные игровые сессии GameCube могут прерваться."
                },
                icon = KollaRestartIcon,
                summary = if (names.isNotEmpty()) listOf("Будет применено" to summarizeNames(names)) else emptyList(),
                note = if (names.isNotEmpty()) {
                    "После перезапуска Kolla проверит каждый твик. Если проверка не пройдёт, изменения будут отменены автоматически."
                } else {
                    null
                },
                primaryLabel = "Перезапустить",
                tone = ConfirmTone.WARNING,
                action = UiAction.RestartTarget(target),
            ),
        )
    }

    /** Soft reboot (`ksud soft-reboot`): keeps temporary Root and ro.* properties. */
    fun softReboot() = requestSoftReboot()

    private fun requestSoftReboot() {
        val s = _state.value
        if (s.overlay != null) return
        val names = s.engine.pendingRestarts
            .filter { it.pendingRestart == RestartTarget.SOFT_REBOOT }
            .mapNotNull { KollaCatalog.feature(it.id)?.title }
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.SOFT_REBOOT,
                title = "Мягкая перезагрузка?",
                body = "System UI и приложения закроются. Root и Vector сохранятся. Обычно занимает 20–40 секунд.",
                icon = KollaRestartIcon,
                summary = if (names.isNotEmpty()) listOf("Будет применено" to summarizeNames(names)) else emptyList(),
                primaryLabel = "Перезагрузить",
                tone = ConfirmTone.WARNING,
                action = UiAction.SoftReboot,
            ),
        )
    }

    /** Full reboot: temporary Root is lost until the next Root session. */
    fun coldReboot() = requestColdReboot()

    private fun requestColdReboot() {
        val s = _state.value
        if (s.overlay != null) return
        val residualNotes = s.engine.features.values.mapNotNull { it.residual }.distinct()
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.COLD_REBOOT,
                title = "Перезагрузить устройство?",
                body = "Root будет потерян до следующего запуска. Root-твики и Vector-хуки перестанут работать; " +
                    "понадобится снова запустить Root.",
                icon = KollaPowerIcon,
                residualNote = if (residualNotes.isNotEmpty()) {
                    "После перезагрузки свойства, которые не сбрасываются на ходу, вернутся к исходным значениям."
                } else {
                    null
                },
                primaryLabel = "Перезагрузить устройство",
                tone = ConfirmTone.DESTRUCTIVE,
                action = UiAction.ColdReboot(),
            ),
        )
    }

    private fun launchRestartTarget(target: RestartTarget) {
        val overlay = when (target) {
            RestartTarget.SYSTEM_UI -> GlobalOperation(
                title = "Перезапускаю System UI…",
                detail = "Обычно занимает несколько секунд.",
                kind = GlobalOperation.Kind.RESTART,
            )
            RestartTarget.GAMECUBE -> GlobalOperation(
                title = "Перезапускаю GameCube…",
                detail = "Обычно занимает несколько секунд.",
                kind = GlobalOperation.Kind.RESTART,
            )
            RestartTarget.SOFT_REBOOT -> softRebootOverlay()
            RestartTarget.NONE -> return
        }
        setLocalOverlay(overlay)
        viewModelScope.launch {
            val result = safeCall {
                if (target == RestartTarget.SOFT_REBOOT) engine.softReboot() else engine.restartTarget(target)
            }
            clearLocalOverlay()
            if (result.ok) {
                val fallback = when (target) {
                    RestartTarget.SYSTEM_UI -> "System UI перезапущен"
                    RestartTarget.GAMECUBE -> "GameCube перезапущен"
                    RestartTarget.SOFT_REBOOT -> "Мягкая перезагрузка запущена"
                    RestartTarget.NONE -> "Готово"
                }
                showMessage(result.message.takeIf { it.isNotBlank() } ?: fallback)
            } else {
                showOperationError(result)
            }
        }
    }

    private fun launchSoftReboot() {
        setLocalOverlay(softRebootOverlay())
        viewModelScope.launch {
            val result = safeCall { engine.softReboot() }
            clearLocalOverlay()
            if (result.ok) {
                showMessage(result.message.takeIf { it.isNotBlank() } ?: "Мягкая перезагрузка запущена")
            } else {
                showOperationError(result)
            }
        }
    }

    private fun launchColdReboot() {
        setLocalOverlay(
            GlobalOperation(
                title = "Перезагружаю устройство…",
                detail = "Экран выключится. После запуска понадобится снова включить Root.",
                kind = GlobalOperation.Kind.GENERIC,
            ),
        )
        viewModelScope.launch {
            val result = safeCall { engine.coldReboot() }
            if (!result.ok) {
                clearLocalOverlay()
                showOperationError(result)
            } else {
                // Brief overlay while the screen turns off; the device reboots regardless.
                delay(1500)
                clearLocalOverlay()
            }
        }
    }

    private fun softRebootOverlay(): GlobalOperation = GlobalOperation(
        title = "Перезагрузка Android…",
        detail = "Обычно занимает 20–40 секунд. Root и Vector сохранятся.",
        kind = GlobalOperation.Kind.SOFT_REBOOT,
    )

    // -----------------------------------------------------------------------------------------
    // Global reset + safe mode (always confirmed)
    // -----------------------------------------------------------------------------------------

    /** «Отключить все твики»: asks for confirmation with counts and restart targets. */
    fun disableAll() = requestDisableAll()

    private fun requestDisableAll() {
        val s = _state.value
        if (s.overlay != null) return
        val features = s.engine.features.values
        val active = features.filter { it.enabled || it.applied || it.pendingRestart != null || it.rollbackFailed }
        if (active.isEmpty()) return
        val failed = active.count { it.rollbackFailed }
        val targets = restartTargetsOf(active.map { it.id })
        val body = buildString {
            append("Kolla Tweaks вернёт штатные значения для ${tweakCount(active.size)}. Root и Vector останутся включены.")
            if (failed > 0) {
                append(" Не удалось откатить: $failed — Kolla повторит попытку.")
            }
        }
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.DISABLE_ALL,
                title = "Отключить все твики?",
                body = body,
                icon = KollaRollbackIcon,
                summary = listOf(
                    "Будет отключено" to tweakCount(active.size),
                    "Перезапуски" to restartsText(targets),
                    "Точка восстановления" to "будет создана автоматически",
                ),
                note = "Если проверка отката не пройдёт, твик останется в разделе «Ошибки» с кнопкой «Повторить откат».",
                primaryLabel = "Отключить все твики",
                tone = ConfirmTone.DESTRUCTIVE,
                action = UiAction.DisableAll,
            ),
        )
    }

    private fun launchDisableAll() {
        viewModelScope.launch {
            val result = safeCall { engine.disableAll() }
            if (result.ok) {
                showMessage(
                    text = result.message.takeIf { it.isNotBlank() } ?: "Твики отключены",
                    actionLabel = "Журнал",
                    action = UiAction.OpenJournal(),
                )
            } else {
                showOperationError(result)
            }
        }
    }

    /** Safe mode ON disables everything and blocks applying; OFF only clears the flag. Both confirm. */
    fun setSafeMode(enabled: Boolean) = requestSetSafeMode(enabled)

    private fun requestSetSafeMode(enabled: Boolean) {
        val s = _state.value
        if (s.overlay != null) return
        val engineState = s.engine
        if (engineState.safeMode == enabled) return
        if (enabled) {
            val active = engineState.features.values.filter { it.enabled || it.applied || it.pendingRestart != null || it.rollbackFailed }
            val targets = restartTargetsOf(active.map { it.id })
            requestConfirm(
                ConfirmRequest(
                    kind = ConfirmKind.SAFE_MODE,
                    title = "Включить безопасный режим?",
                    body = "Все твики будут отключены, применение новых заблокируется до выхода из режима. Root и Vector останутся включены.",
                    icon = KollaRollbackIcon,
                    summary = listOf(
                        "Будет отключено" to tweakCount(active.size),
                        "Перезапуски" to restartsText(targets),
                    ),
                    note = "Если System UI не запускается, отключите модуль Kolla в Vector Manager и перезагрузите устройство.",
                    primaryLabel = "Включить безопасный режим",
                    tone = ConfirmTone.WARNING,
                    action = UiAction.SetSafeMode(true),
                ),
            )
        } else {
            requestConfirm(
                ConfirmRequest(
                    kind = ConfirmKind.SAFE_MODE,
                    title = "Выйти из безопасного режима?",
                    body = "Твики останутся выключенными. Вы сможете включать их снова вручную или восстановить копию.",
                    icon = KollaRollbackIcon,
                    primaryLabel = "Выйти",
                    tone = ConfirmTone.PRIMARY,
                    action = UiAction.SetSafeMode(false),
                ),
            )
        }
    }

    private fun launchSetSafeMode(enabled: Boolean) {
        viewModelScope.launch {
            val result = safeCall { engine.setSafeMode(enabled) }
            if (result.ok) {
                showMessage(
                    result.message.takeIf { it.isNotBlank() }
                        ?: if (enabled) "Безопасный режим включён" else "Безопасный режим выключен",
                )
            } else {
                showOperationError(result)
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Restore points, journal
    // -----------------------------------------------------------------------------------------

    fun createRestorePoint(label: String? = null) {
        viewModelScope.launch {
            val point = runCatching { engine.createRestorePoint(label) }.getOrNull()
            if (point != null) {
                showMessage("Точка восстановления создана")
            } else {
                showMessage("Не удалось создать точку восстановления", tone = MessageTone.ERROR)
            }
        }
    }

    /** Restoring a local restore point shows a confirmation with the diff first. */
    fun restorePoint(id: String) = requestRestorePoint(id)

    private fun requestRestorePoint(id: String) {
        val s = _state.value
        if (s.overlay != null) return
        val engineState = s.engine
        val point = engineState.restorePoints.firstOrNull { it.id == id }
        if (point == null) {
            showMessage("Точка восстановления не найдена", tone = MessageTone.ERROR)
            return
        }
        val rows = buildList {
            val ids = (KollaCatalog.features.map { it.id } + point.features.keys).distinct()
            for (fid in ids) {
                val spec = KollaCatalog.feature(fid) ?: continue
                val currentEnabled = engineState.features[fid]?.enabled ?: false
                val currentOptions = s.savedConfig(spec)
                val target = point.features[fid]
                val targetEnabled = target?.enabled ?: false
                val targetOptions = (target?.options ?: spec.optionDefaults).resolved(spec.options)
                val optionsDiffer = spec.options.isNotEmpty() && currentOptions != targetOptions
                if (currentEnabled != targetEnabled) {
                    add(
                        DiffRow(
                            label = spec.title,
                            from = if (currentEnabled) "включён" else "выключен",
                            to = if (targetEnabled) "включён" else "выключен",
                        ),
                    )
                }
                if (optionsDiffer) {
                    add(
                        DiffRow(
                            label = "${spec.title} · настройки",
                            from = "текущие",
                            to = "из снимка",
                        ),
                    )
                }
            }
        }
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.RESTORE_POINT,
                title = "Восстановить из точки?",
                body = "Kolla вернёт настройки из снимка «${point.reason}» от ${formatDateTime(point.timestamp)}. " +
                    "Перед восстановлением будет создана новая точка восстановления.",
                icon = KollaRestoreIcon,
                rows = rows,
                rowsTitle = "Что изменится",
                note = if (rows.isEmpty()) {
                    "Текущие настройки уже совпадают со снимком."
                } else {
                    "Если проверка не пройдёт, изменения отменятся автоматически."
                },
                primaryLabel = "Восстановить",
                tone = ConfirmTone.WARNING,
                action = UiAction.RestorePointRestore(point.id),
            ),
        )
    }

    private fun launchRestorePoint(id: String) {
        viewModelScope.launch {
            val result = safeCall { engine.restorePoint(id) }
            if (result.ok) {
                showMessage(
                    text = result.message.takeIf { it.isNotBlank() } ?: "Настройки восстановлены из снимка",
                    actionLabel = "Журнал",
                    action = UiAction.OpenJournal(),
                )
            } else {
                showOperationError(result)
            }
        }
    }

    fun deleteRestorePoint(id: String) {
        viewModelScope.launch {
            runCatching { engine.deleteRestorePoint(id) }
            showMessage("Точка восстановления удалена")
        }
    }

    /** Asks for confirmation before deleting every restore point. */
    fun clearRestorePoints() = requestClearRestorePoints()

    private fun requestClearRestorePoints() {
        val s = _state.value
        if (s.overlay != null) return
        val count = s.engine.restorePoints.size
        if (count == 0) return
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.CLEAR_RESTORE_POINTS,
                title = "Удалить все точки восстановления?",
                body = "Будет удалено ${snapshotCount(count)}. Текущие настройки твиков и журнал останутся без изменений.",
                icon = KollaDeleteIcon,
                primaryLabel = "Удалить точки",
                tone = ConfirmTone.DESTRUCTIVE,
                action = UiAction.ClearRestorePoints,
            ),
        )
    }

    private fun launchClearRestorePoints() {
        viewModelScope.launch {
            runCatching { engine.clearRestorePoints() }
            showMessage("Точки восстановления удалены")
        }
    }

    /** Asks for confirmation before clearing the journal. */
    fun clearJournal() = requestClearJournal()

    private fun requestClearJournal() {
        val s = _state.value
        if (s.overlay != null) return
        if (s.engine.journal.isEmpty()) return
        requestConfirm(
            ConfirmRequest(
                kind = ConfirmKind.CLEAR_JOURNAL,
                title = "Очистить журнал?",
                body = "Записи о применении, откатах и перезапусках будут удалены. Точки восстановления и настройки останутся.",
                icon = KollaDeleteIcon,
                primaryLabel = "Очистить",
                tone = ConfirmTone.DESTRUCTIVE,
                action = UiAction.ClearJournal,
            ),
        )
    }

    private fun launchClearJournal() {
        viewModelScope.launch {
            runCatching { engine.clearJournal() }
            showMessage("Журнал очищен")
        }
    }

    fun setRestorePointLimit(limit: Int) {
        viewModelScope.launch {
            runCatching { engine.setRestorePointLimit(limit) }
            showMessage("Лимит точек восстановления: $limit")
        }
    }

    // -----------------------------------------------------------------------------------------
    // Backup / import
    // -----------------------------------------------------------------------------------------

    /** Serializes the current backup JSON (schema 1). Returns an empty string on failure. */
    fun exportBackup(includeJournal: Boolean): String =
        runCatching { engine.exportBackup(includeJournal) }.getOrDefault("")

    /** Call after the SAF write succeeded: stores `ui_last_backup_at` and updates the UI state. */
    fun markBackupExported(now: Long = System.currentTimeMillis()) {
        uiPrefs.edit().putLong(KEY_LAST_BACKUP_AT, now).apply()
        _state.update { it.copy(lastBackupAt = now) }
    }

    /** Parses + validates a backup JSON into an [ImportPreview]; also cached in [AppUiState.importPreview]. */
    fun previewImport(json: String): ImportPreview {
        val preview = runCatching { engine.previewImport(json) }.getOrElse { error ->
            ImportPreview(valid = false, error = error.message ?: "Не удалось прочитать файл")
        }
        _state.update { it.copy(importPreview = preview) }
        return preview
    }

    /** Applies a validated preview transactionally; shows the blocking overlay while it runs. */
    fun applyImport(preview: ImportPreview) {
        if (!preview.valid) return
        _state.update {
            it.copy(
                importBusy = true,
                importPreview = null,
                localOverlay = GlobalOperation(
                    title = "Восстанавливаю из копии…",
                    detail = "Kolla применяет настройки и проверяет результат.",
                    kind = GlobalOperation.Kind.GENERIC,
                ),
            )
        }
        viewModelScope.launch {
            val result = safeCall { engine.applyImport(preview) }
            _state.update { it.copy(importBusy = false, localOverlay = null) }
            if (result.ok) {
                showMessage(
                    text = result.message.takeIf { it.isNotBlank() } ?: "Настройки восстановлены из копии",
                    actionLabel = "Журнал",
                    action = UiAction.OpenJournal(),
                )
            } else {
                showOperationError(result)
            }
        }
    }

    fun clearImportPreview() {
        _state.update { it.copy(importPreview = null) }
    }

    // -----------------------------------------------------------------------------------------
    // Internals
    // -----------------------------------------------------------------------------------------

    private fun markBusy(featureId: String, kind: BusyKind, target: Boolean?) {
        _state.update { s ->
            s.copy(
                busyKinds = s.busyKinds + (featureId to kind),
                pendingTargets = if (target != null) s.pendingTargets + (featureId to target) else s.pendingTargets,
            )
        }
    }

    private fun clearBusy(featureId: String) {
        _state.update { s ->
            s.copy(busyKinds = s.busyKinds - featureId, pendingTargets = s.pendingTargets - featureId)
        }
    }

    private fun setLocalOverlay(operation: GlobalOperation) {
        _state.update { it.copy(localOverlay = operation) }
    }

    private fun clearLocalOverlay() {
        _state.update { it.copy(localOverlay = null) }
    }

    private fun showOperationError(result: OperationResult, featureId: String? = null) {
        val raw = result.message.takeIf { it.isNotBlank() } ?: "не удалось выполнить операцию"
        val text = if (raw.startsWith("Ошибка", ignoreCase = true)) raw else "Ошибка: $raw"
        showMessage(
            text = text,
            actionLabel = "Журнал",
            action = UiAction.OpenJournal(featureId),
            tone = MessageTone.ERROR,
        )
    }

    private suspend fun safeCall(block: suspend () -> OperationResult): OperationResult = try {
        block()
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        OperationResult(false, t.message?.takeIf { it.isNotBlank() } ?: "неизвестная ошибка")
    }

    private fun optionsDiffRows(spec: FeatureSpec, from: TweakConfig, to: TweakConfig): List<DiffRow> = buildList {
        for (option in spec.options) {
            val before = formatOptionValue(option, from)
            val after = formatOptionValue(option, to)
            if (before != after) add(DiffRow(label = option.title, from = before, to = after))
        }
    }

    private fun enableDialogBody(spec: FeatureSpec): String =
        spec.summary.trimEnd('.', ' ', '!') + "."

    private fun enableRestartNote(target: RestartTarget): String? = when (target) {
        RestartTarget.SYSTEM_UI -> "После включения перезапустите System UI, чтобы применить изменения."
        RestartTarget.GAMECUBE -> "После включения перезапустите GameCube, чтобы применить изменения."
        RestartTarget.SOFT_REBOOT -> "После включения Android мягко перезагрузится (20–40 секунд), Root и Vector сохранятся."
        RestartTarget.NONE -> null
    }

    private fun applyRestartNote(target: RestartTarget): String? = when (target) {
        RestartTarget.SYSTEM_UI -> "После применения перезапустите System UI, чтобы изменения вступили в силу."
        RestartTarget.GAMECUBE -> "После применения перезапустите GameCube, чтобы изменения вступили в силу."
        RestartTarget.SOFT_REBOOT -> "После применения Android мягко перезагрузится (20–40 секунд), Root и Vector сохранятся."
        RestartTarget.NONE -> null
    }

    private fun rollbackRestartSentence(target: RestartTarget): String? = when (target) {
        RestartTarget.SYSTEM_UI -> "После отката System UI перезапустится, чтобы изменения вступили в силу."
        RestartTarget.GAMECUBE -> "После отката GameCube перезапустится, чтобы изменения вступили в силу."
        else -> null
    }

    private fun restartTargetsOf(featureIds: List<String>): List<RestartTarget> =
        featureIds.mapNotNull { KollaCatalog.feature(it)?.restart }
            .filter { it == RestartTarget.SYSTEM_UI || it == RestartTarget.GAMECUBE }
            .distinct()

    private fun restartsText(targets: List<RestartTarget>): String =
        if (targets.isEmpty()) "не требуются" else targets.joinToString(", ") { restartTargetShort(it) }

    private fun summarizeNames(names: List<String>): String {
        val head = names.take(3).joinToString(", ")
        val rest = names.size - 3
        return if (rest > 0) "$head и ещё $rest" else head
    }

    companion object {
        const val KEY_THEME_MODE = "ui_theme_mode"
        const val KEY_SHOW_TECH_IDS = "ui_show_technical_ids"
        const val KEY_LAST_BACKUP_AT = "ui_last_backup_at"

        /** High-risk warning banner inside confirmation dialogs (design.md §4.6). */
        const val HIGH_RISK_WARNING: String =
            "Твик меняет системный интерфейс. Если после перезапуска что-то пойдёт не так, откройте " +
                "Kolla Tweaks → «Откат» → «Отключить все твики». Если приложение не открывается — " +
                "отключите модуль Kolla в Vector Manager и перезагрузите устройство."

        /** Factory for `by viewModels { AppViewModel.factory(application) }`. */
        fun factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer { AppViewModel(application) }
        }
    }
}

// Icons used by confirmation requests (kept here so AppViewModel does not depend on screens).
private val KollaIconsEdit: ImageVector get() = com.kolla.tweaks.ui.components.KollaIcons.Edit
private val KollaRollbackIcon: ImageVector get() = com.kolla.tweaks.ui.components.KollaIcons.Rollback
private val KollaRestartIcon: ImageVector get() = com.kolla.tweaks.ui.components.KollaIcons.Restart
private val KollaPowerIcon: ImageVector get() = com.kolla.tweaks.ui.components.KollaIcons.Power
private val KollaRestoreIcon: ImageVector get() = com.kolla.tweaks.ui.components.KollaIcons.Restore
private val KollaDeleteIcon: ImageVector get() = com.kolla.tweaks.ui.components.KollaIcons.Delete
