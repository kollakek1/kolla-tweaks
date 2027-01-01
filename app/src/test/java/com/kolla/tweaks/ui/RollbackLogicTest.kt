package com.kolla.tweaks.ui

import com.kolla.tweaks.core.model.EngineState
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.GlobalOperation
import com.kolla.tweaks.core.model.ImportChange
import com.kolla.tweaks.core.model.ImportPreview
import com.kolla.tweaks.core.model.RestorePoint
import com.kolla.tweaks.core.model.SavedFeatureConfig
import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.OptionKeys
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import com.kolla.tweaks.ui.components.styledLogLines
import com.kolla.tweaks.ui.screens.rollback.ErrorAction
import com.kolla.tweaks.ui.screens.rollback.ErrorItem
import com.kolla.tweaks.ui.screens.rollback.ROLLBACK_TARGET_LABEL
import com.kolla.tweaks.ui.screens.rollback.RollbackLogic
import com.kolla.tweaks.ui.screens.rollback.pendingGroupTitle
import com.kolla.tweaks.ui.theme.KollaCodePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure logic of the Rollback centre (design.md §4.7, §5.3 flows D/E/F): hero headline and counts,
 * error ordering/actions, pending-restart grouping, active rows and chips, residual notes, backup
 * and import summaries, plus the log console prefix colouring.
 */
class RollbackLogicTest {

    private val aod = KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD)
    private val banner = KollaCatalog.featureOrThrow(FeatureIds.NOTIF_GAP_FIX)
    private val callBanner = KollaCatalog.featureOrThrow(FeatureIds.COMPACT_CALL_BANNER)
    private val dualSim = KollaCatalog.featureOrThrow(FeatureIds.DUAL_SIM_SIGNAL_STACK)
    private val temps = KollaCatalog.featureOrThrow(FeatureIds.GAMECUBE_PANEL_TEMPS)
    private val stats = KollaCatalog.featureOrThrow(FeatureIds.GAMECUBE_PERF_STATS)

    private val now = 1_767_225_600_000L // fixed timestamp for deterministic formatting

    private fun state(
        vararg features: FeatureState,
        safeMode: Boolean = false,
        restorePoints: List<RestorePoint> = emptyList(),
        restorePointLimit: Int = 10,
        overlay: GlobalOperation? = null,
        importBusy: Boolean = false,
        busyKinds: Map<String, BusyKind> = emptyMap(),
        drafts: Map<String, TweakConfig> = emptyMap(),
    ): AppUiState = AppUiState(
        engine = EngineState(
            initialized = true,
            system = SystemState(safeMode = safeMode),
            features = features.associateBy { it.id },
            restorePoints = restorePoints,
            restorePointLimit = restorePointLimit,
            globalOperation = overlay,
        ),
        importBusy = importBusy,
        busyKinds = busyKinds,
        drafts = drafts,
    )

    private fun fs(
        id: String,
        enabled: Boolean = false,
        applied: Boolean = false,
        pending: RestartTarget? = null,
        error: String? = null,
        rollbackFailed: Boolean = false,
        unavailable: String? = null,
        residual: String? = null,
        verifiedAt: Long? = null,
        detail: List<Pair<String, String>> = emptyList(),
        options: TweakConfig? = null,
    ): FeatureState = FeatureState(
        id = id,
        enabled = enabled,
        applied = applied,
        pendingRestart = pending,
        error = error,
        rollbackFailed = rollbackFailed,
        unavailable = unavailable,
        residual = residual,
        verifiedAt = verifiedAt,
        detail = detail,
        options = options ?: KollaCatalog.feature(id)?.optionDefaults ?: TweakConfig.EMPTY,
    )

    // ------------------------------------------------------------------ hero + stats

    @Test
    fun emptyState_hasZeroStatsAndCalmHeadline() {
        val s = state()
        val stats = RollbackLogic.stats(s)
        assertEquals(0, stats.activeCount)
        assertEquals(0, stats.pendingCount)
        assertEquals(0, stats.errorCount)
        assertEquals(0, stats.rollbackFailedCount)
        assertFalse(stats.hasRollbackTargets)
        assertEquals("Пока нечего откатывать", RollbackLogic.heroHeadline(false, stats))
        assertTrue(RollbackLogic.shouldShowEmptyState(s))
    }

    @Test
    fun heroHeadline_priority_safeMode_thenErrors_thenActiveOrPending() {
        val active = fs(callBanner.id, enabled = true, applied = true)
        val pending = fs(banner.id, enabled = true, pending = RestartTarget.SYSTEM_UI)
        val errored = fs(temps.id, error = "Не удалось применить изменения")

        assertEquals(
            "Всё можно вернуть",
            RollbackLogic.heroHeadline(false, RollbackLogic.stats(state(active))),
        )
        assertEquals(
            "Всё можно вернуть",
            RollbackLogic.heroHeadline(false, RollbackLogic.stats(state(pending))),
        )
        assertEquals(
            "Есть что исправить",
            RollbackLogic.heroHeadline(false, RollbackLogic.stats(state(active, errored))),
        )
        // Safe mode wins even when stale errors are still present.
        assertEquals(
            "Безопасный режим включён",
            RollbackLogic.heroHeadline(true, RollbackLogic.stats(state(errored, safeMode = true))),
        )
        assertTrue(RollbackLogic.heroSubtitle(true, RollbackLogic.stats(state(safeMode = true))).contains("заблокировано"))
    }

    @Test
    fun stats_countActivePendingErrorsAndRollbackTargets() {
        val s = state(
            fs(aod.id, enabled = true, applied = true),
            fs(dualSim.id, enabled = true, pending = RestartTarget.SYSTEM_UI),
            fs(temps.id, error = "ошибка применения"),
            fs(stats.id, enabled = true, error = "Откат не завершён", rollbackFailed = true),
        )
        val st = RollbackLogic.stats(s)
        assertEquals(3, st.activeCount) // aod, dualSim, perf_stats (temps is off)
        assertEquals(1, st.pendingCount)
        assertEquals(2, st.errorCount)
        assertEquals(1, st.rollbackFailedCount)
        assertTrue(st.hasRollbackTargets)
    }

    @Test
    fun disableAllTarget_onlyWhenSomethingCanBeRolledBack() {
        // An error from an apply that already auto-rolled back leaves nothing to roll back.
        val onlyError = state(fs(temps.id, error = "Не удалось применить изменения"))
        assertFalse(RollbackLogic.stats(onlyError).hasRollbackTargets)
        // rollbackFailed alone counts (global reset retries failed rollbacks).
        val failed = state(fs(temps.id, error = "Откат не завершён", rollbackFailed = true))
        assertTrue(RollbackLogic.stats(failed).hasRollbackTargets)
    }

    // ------------------------------------------------------------------ errors

    @Test
    fun errorItems_pinRollbackFailedFirst_andPickActions() {
        val s = state(
            fs(callBanner.id, error = "Не удалось применить изменения"), // catalog before stats, but retry-apply
            fs(stats.id, enabled = true, error = "Откат не завершён", rollbackFailed = true),
            fs(temps.id, error = "ошибка"),
            fs(aod.id, enabled = true, applied = true), // no error, not listed
        )
        val items = RollbackLogic.errorItems(s)
        assertEquals(listOf(stats.id, callBanner.id, temps.id), items.map { it.spec.id })
        assertEquals(ErrorAction.RETRY_ROLLBACK, items[0].action)
        assertEquals(ErrorAction.RETRY_APPLY, items[1].action)
        assertEquals(ErrorAction.RETRY_APPLY, items[2].action)
        assertTrue(items.all { it.actionEnabled })
        assertTrue(items.all { it.feature.rollbackFailed || it.feature.error != null })
        assertEquals("Откат не завершён", RollbackLogic.errorMessage(items[0].feature))
    }

    @Test
    fun errorItems_safeMode_keepsRollbackRetry_enablesNothingElse() {
        val s = state(
            fs(stats.id, enabled = true, error = "Откат не завершён", rollbackFailed = true),
            fs(temps.id, error = "Не удалось применить изменения"),
            safeMode = true,
        )
        val items = RollbackLogic.errorItems(s)
        val failed: ErrorItem = items.first { it.spec.id == stats.id }
        val applyError: ErrorItem = items.first { it.spec.id == temps.id }
        assertTrue(failed.actionEnabled)
        assertFalse(applyError.actionEnabled)
    }

    @Test
    fun errorItems_overlayOrBusy_disablesEverything() {
        val op = GlobalOperation(title = "Отключаю твики…")
        val busy = state(fs(temps.id, error = "ошибка"), overlay = op)
        assertTrue(RollbackLogic.errorItems(busy).none { it.actionEnabled })

        val lockedByBusy = state(fs(temps.id, error = "ошибка"), busyKinds = mapOf(aod.id to BusyKind.APPLYING))
        assertTrue(RollbackLogic.errorItems(lockedByBusy).none { it.actionEnabled })
    }

    // ------------------------------------------------------------------ pending groups

    @Test
    fun pendingGroups_groupByTargetInFixedOrder() {
        val s = state(
            fs(aod.id, enabled = true, pending = RestartTarget.SOFT_REBOOT),
            fs(temps.id, enabled = true, pending = RestartTarget.GAMECUBE),
            fs(callBanner.id, enabled = true, pending = RestartTarget.SYSTEM_UI),
            fs(banner.id, enabled = true, pending = RestartTarget.SYSTEM_UI),
            fs(dualSim.id, enabled = true, applied = true), // not pending
        )
        val groups = RollbackLogic.pendingGroups(s)
        assertEquals(
            listOf(RestartTarget.SYSTEM_UI, RestartTarget.GAMECUBE, RestartTarget.SOFT_REBOOT),
            groups.map { it.target },
        )
        assertEquals(listOf(banner.id, callBanner.id), groups[0].items.map { it.spec.id })
        assertEquals(listOf(temps.id), groups[1].items.map { it.spec.id })
        assertEquals(listOf(aod.id), groups[2].items.map { it.spec.id })
        assertTrue(groups.all { it.actionEnabled })
        assertTrue(groups.flatMap { it.items }.all { it.canRollback })
        assertEquals("Нужен перезапуск System UI", pendingGroupTitle(RestartTarget.SYSTEM_UI))
        assertEquals("Нужен перезапуск GameCube", pendingGroupTitle(RestartTarget.GAMECUBE))
        assertEquals("Нужен мягкий перезапуск", pendingGroupTitle(RestartTarget.SOFT_REBOOT))
    }

    @Test
    fun pendingGroups_lockedOverlay_disablesRestartAndRollback() {
        val s = state(
            fs(banner.id, enabled = true, pending = RestartTarget.SYSTEM_UI),
            overlay = GlobalOperation(title = "Перезапускаю System UI…"),
        )
        val group = RollbackLogic.pendingGroups(s).single()
        assertFalse(group.actionEnabled)
        assertFalse(group.items.single().canRollback)
    }

    // ------------------------------------------------------------------ active rows

    @Test
    fun activeItems_listRules_chipsAndSubtitles() {
        val verifiedAt = now - 3_600_000L
        val s = state(
            // Enabled + applied → Включено, verified subtitle.
            fs(callBanner.id, enabled = true, applied = true, verifiedAt = verifiedAt),
            // Pending restart → Нужен перезапуск.
            fs(dualSim.id, enabled = true, pending = RestartTarget.SYSTEM_UI),
            // Saved config while unavailable stays listed → Недоступно.
            fs(banner.id, enabled = true, unavailable = "Нужен Root"),
            // Error without saved config → Ошибка, nothing to roll back from the row button.
            fs(temps.id, error = "Не удалось применить изменения"),
            // Residual-only AOD (disabled) is not part of the active list.
            fs(aod.id, residual = "Fullscreen AOD выключен. Свойство … сбросится после полной перезагрузки устройства."),
            // Untouched off tweak is not listed.
            fs(stats.id),
        )
        val items = RollbackLogic.activeItems(s)
        assertEquals(listOf(banner.id, callBanner.id, dualSim.id, temps.id), items.map { it.spec.id })

        val call = items.first { it.spec.id == callBanner.id }
        assertEquals(TweakStatus.APPLIED, call.chip)
        assertEquals("Проверено в ${formatTime(verifiedAt)}", call.subtitle)
        assertTrue(call.canRollback)
        assertEquals(callBanner.optionDefaults, call.saved)

        val dual = items.first { it.spec.id == dualSim.id }
        assertEquals(TweakStatus.NEEDS_RESTART, dual.chip)
        assertEquals("Изменения записаны · нужен перезапуск", dual.subtitle)
        assertTrue(dual.canRollback)

        val unavailable = items.first { it.spec.id == banner.id }
        assertEquals(TweakStatus.UNAVAILABLE, unavailable.chip)
        assertEquals("Конфигурация сохранена, но не активна", unavailable.subtitle)
        assertTrue("rollback stays available for saved config", unavailable.canRollback)

        val errored = items.first { it.spec.id == temps.id }
        assertEquals(TweakStatus.ERROR, errored.chip)
        assertNull(errored.subtitle)
        assertFalse(errored.canRollback)
    }

    @Test
    fun activeItems_dirtyDraftDoesNotShowDraftChipOnRollbackScreen() {
        val saved = fs(callBanner.id, enabled = true, applied = true)
        val dirty = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false))
        val applied = RollbackLogic.activeItems(state(saved, drafts = mapOf(callBanner.id to dirty))).single()
        assertEquals(TweakStatus.APPLIED, applied.chip)

        // Draft while not applied must not claim «Включено».
        val notApplied = fs(callBanner.id, enabled = false, applied = false)
        val off = RollbackLogic.activeItems(
            state(notApplied.copy(error = "ошибка"), drafts = mapOf(callBanner.id to dirty)),
        ).single()
        assertEquals(TweakStatus.ERROR, off.chip)
        assertEquals(
            TweakStatus.OFF,
            RollbackLogic.activeChip(TweakStatus.DRAFT_DIRTY, fs(callBanner.id, enabled = true, applied = false)),
        )
    }

    @Test
    fun activeItems_lockedState_disablesRollbackButtons() {
        val s = state(
            fs(callBanner.id, enabled = true, applied = true),
            importBusy = true,
        )
        assertFalse(RollbackLogic.activeItems(s).single().canRollback)
        assertTrue(RollbackLogic.isLocked(s))
    }

    @Test
    fun isLocked_coversOverlayImportBusyAndFeatureBusy() {
        assertFalse(RollbackLogic.isLocked(state()))
        assertTrue(RollbackLogic.isLocked(state(overlay = GlobalOperation(title = "…"))))
        assertTrue(RollbackLogic.isLocked(state(importBusy = true)))
        assertTrue(RollbackLogic.isLocked(state(busyKinds = mapOf(aod.id to BusyKind.ROLLING_BACK))))
        assertTrue(RollbackLogic.isLocked(state(fs(aod.id, enabled = true).copy(busy = true))))
    }

    @Test
    fun residualNotes_onlyNonBlankResiduals() {
        val s = state(
            fs(aod.id, residual = "Fullscreen AOD выключен. Свойство ro.vivo.keyguard_full_aod.enable=1 сбросится после полной перезагрузки устройства."),
            fs(temps.id, residual = "   "),
            fs(stats.id, residual = null),
        )
        val notes = RollbackLogic.residualNotes(s)
        assertEquals(1, notes.size)
        assertEquals(aod.id, notes.single().first.id)
        assertTrue(notes.single().second.startsWith("Fullscreen AOD выключен"))
    }

    // ------------------------------------------------------------------ empty state

    @Test
    fun emptyState_hiddenWhenAnythingIsActivePendingErroredResidualOrRestorePointExists() {
        val point = RestorePoint(
            id = "p1",
            timestamp = now,
            reason = "Перед включением",
            auto = true,
            safeMode = false,
            features = emptyMap(),
        )
        assertFalse(RollbackLogic.shouldShowEmptyState(state(restorePoints = listOf(point))))
        assertFalse(
            RollbackLogic.shouldShowEmptyState(
                state(fs(aod.id, residual = "Fullscreen AOD выключен.")),
            ),
        )
        assertFalse(
            RollbackLogic.shouldShowEmptyState(
                state(fs(callBanner.id, enabled = true, applied = true)),
            ),
        )
        assertFalse(
            RollbackLogic.shouldShowEmptyState(
                state(fs(temps.id, error = "ошибка")),
            ),
        )
        assertFalse(
            RollbackLogic.shouldShowEmptyState(
                state(fs(banner.id, enabled = true, pending = RestartTarget.SYSTEM_UI)),
            ),
        )
        assertTrue(RollbackLogic.shouldShowEmptyState(state(fs(stats.id))))
    }

    // ------------------------------------------------------------------ active row detail

    @Test
    fun savedOptionLines_areMonoKeyValuePairs() {
        val lines = RollbackLogic.savedOptionLines(dualSim, dualSim.optionDefaults)
        assertEquals(
            listOf(
                "Скрыть тип сети (4G/5G)" to "signal_stack_hide_type = выключено",
                "Размер индикатора сети" to "signal_stack_type_scale = 100%",
            ),
            lines,
        )
        assertTrue(RollbackLogic.savedOptionLines(aod, TweakConfig.EMPTY).isEmpty())
    }

    @Test
    fun rollbackPreviewRows_listsChangedOptionsAndSettingKeyDetails() {
        val saved = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false))
        val rows = RollbackLogic.rollbackPreviewRows(
            spec = callBanner,
            saved = saved,
            detail = listOf(
                "Scope" to "com.android.systemui (выдан)",
                "Scope_key" to "",
            ),
        )
        assertEquals(1, rows.size)
        assertEquals("Применять ко всем приложениям", rows[0].label)
        assertEquals("выключено", rows[0].from)
        assertEquals(ROLLBACK_TARGET_LABEL, rows[0].to)

        // Default options produce no option rows.
        assertTrue(RollbackLogic.rollbackPreviewRows(callBanner, callBanner.optionDefaults, emptyList()).isEmpty())

        // Detail rows only when the label looks like a setting key (contains `_` or `.`).
        val aodRows = RollbackLogic.rollbackPreviewRows(
            spec = aod,
            saved = TweakConfig.EMPTY,
            detail = listOf(
                "Root" to "uid=0",
                "full_screen_aod_enabled" to "0",
                "doze_always_on" to "не задано",
                "ro.vivo.keyguard_full_aod.enable" to "1",
                "AOD panel" to "full_screen_enable=0",
                "system_server pid" to "1234",
            ),
        )
        assertEquals(
            listOf("full_screen_aod_enabled", "doze_always_on", "ro.vivo.keyguard_full_aod.enable"),
            aodRows.map { it.label },
        )
        assertEquals(listOf("0", "не задано", "1"), aodRows.map { it.from })
        assertTrue(aodRows.all { it.to == ROLLBACK_TARGET_LABEL })
    }

    // ------------------------------------------------------------------ backup / restore points

    @Test
    fun configuredAndEnabledCounts() {
        val nonDefault = TweakConfig(booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true))
        val s = state(
            fs(callBanner.id, enabled = true, applied = true),
            fs(dualSim.id, enabled = false, options = nonDefault),
            fs(stats.id, enabled = false),
        )
        assertEquals(1, RollbackLogic.enabledTweakCount(s))
        // Enabled call banner + disabled dual-SIM with non-default options.
        assertEquals(2, RollbackLogic.configuredTweakCount(s))
    }

    @Test
    fun lastBackupLabel_formatsMissingAndRecentExport() {
        assertEquals("Ещё не экспортировали", RollbackLogic.lastBackupLabel(null, now))
        assertEquals("Последний экспорт: 2 мин назад", RollbackLogic.lastBackupLabel(now - 120_000L, now))
        val old = RollbackLogic.lastBackupLabel(now - 3 * 24 * 3_600_000L, now)
        assertTrue(old.startsWith("Последний экспорт: "))
        assertFalse(old.contains("назад"))
    }

    @Test
    fun suggestedBackupFileName_matchesPattern() {
        val name = RollbackLogic.suggestedBackupFileName(now, Locale.US)
        assertTrue(Regex("""kolla-tweaks-\d{8}-\d{4}\.json""").matches(name))
        val expected = "kolla-tweaks-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now)) + ".json"
        assertEquals(expected, name)
    }

    @Test
    fun formatBackupSize_unitsAndLocale() {
        assertEquals("0 Б", RollbackLogic.formatBackupSize(0, Locale.US))
        assertEquals("512 Б", RollbackLogic.formatBackupSize(512, Locale.US))
        assertEquals("1.5 КБ", RollbackLogic.formatBackupSize(1536, Locale.US))
        assertEquals("1,2 КБ", RollbackLogic.formatBackupSize(1200, Locale.GERMANY))
        assertEquals("250 КБ", RollbackLogic.formatBackupSize(250 * 1024, Locale.US))
        assertEquals("0 Б", RollbackLogic.formatBackupSize(-10, Locale.US))
    }

    @Test
    fun restorePointSubtitle_countsEnabledTweaksAndFormatsTime() {
        val point = RestorePoint(
            id = "p1",
            timestamp = now - 120_000L,
            reason = "Перед включением «Компактный баннер звонка»",
            auto = true,
            safeMode = false,
            features = mapOf(
                FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
                FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
                FeatureIds.GAMECUBE_PERF_STATS to SavedFeatureConfig(enabled = false, options = TweakConfig.EMPTY),
            ),
        )
        assertEquals("2 твика · 2 мин назад", RollbackLogic.restorePointSubtitle(point, now))
        val empty = point.copy(features = emptyMap())
        assertEquals("0 твиков · 2 мин назад", RollbackLogic.restorePointSubtitle(empty, now))
    }

    // ------------------------------------------------------------------ import preview

    @Test
    fun importSummary_countsNewlyEnabledTweaksAndChanges() {
        val preview = ImportPreview(
            valid = true,
            createdAt = now,
            schema = 1,
            savedAtVersion = "2.0.0",
            current = mapOf(
                FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(enabled = true, options = callBanner.optionDefaults),
                FeatureIds.GAMECUBE_PERF_STATS to SavedFeatureConfig(enabled = false, options = stats.optionDefaults),
            ),
            imported = mapOf(
                // Already enabled now → not counted as newly enabled.
                FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(
                    enabled = true,
                    options = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false)),
                ),
                // Newly enabled.
                FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(enabled = true, options = dualSim.optionDefaults),
                // Remains disabled.
                FeatureIds.GAMECUBE_PERF_STATS to SavedFeatureConfig(enabled = false, options = stats.optionDefaults),
                // Absent from current → newly enabled.
                FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
            ),
            changes = listOf(
                ImportChange(FeatureIds.COMPACT_CALL_BANNER, callBanner.title, "включено", "включено"),
                ImportChange(FeatureIds.DUAL_SIM_SIGNAL_STACK, dualSim.title, "выключено", "включено"),
                ImportChange(FeatureIds.DUAL_SIM_SIGNAL_STACK, "Размер индикатора сети", "100%", "110%"),
            ),
        )
        val summary = RollbackLogic.importSummary(preview)
        assertEquals(2, summary.willEnable)
        assertEquals(3, summary.willChange)
        assertEquals(
            listOf("Будет включено" to "2 твика", "Будет изменено" to "3 твика"),
            RollbackLogic.importSummaryRows(preview),
        )
    }

    @Test
    fun importDiffRows_labelsFeatureAndOptionChanges() {
        val preview = ImportPreview(
            valid = true,
            changes = listOf(
                ImportChange(FeatureIds.DUAL_SIM_SIGNAL_STACK, dualSim.title, "выключено", "включено"),
                ImportChange(FeatureIds.DUAL_SIM_SIGNAL_STACK, "Размер индикатора сети", "100%", "110%"),
                ImportChange("unknown_feature", "Неизвестный твик", "a", "b"),
            ),
        )
        val rows = RollbackLogic.importDiffRows(preview)
        assertEquals(3, rows.size)
        assertEquals(DiffRow(dualSim.title, "выключено", "включено"), rows[0])
        assertEquals(DiffRow("${dualSim.title} · Размер индикатора сети", "100%", "110%"), rows[1])
        assertEquals(DiffRow("Неизвестный твик", "a", "b"), rows[2])
    }

    @Test
    fun importSourceLine_combinesDateVersionAndSchema() {
        val preview = ImportPreview(
            valid = true,
            createdAt = now - 120_000L,
            schema = 1,
            savedAtVersion = "2.0.0",
        )
        val line = RollbackLogic.importSourceLine(preview, now) ?: error("source line expected")
        assertTrue(line.startsWith("Создана "))
        assertTrue(line.contains("Kolla Tweaks 2.0.0"))
        assertTrue(line.contains("схема 1"))
        assertNotNull(line)
        assertNull(RollbackLogic.importSourceLine(ImportPreview(valid = true), now))
    }

    @Test
    fun importNeedsSoftReboot_onlyWhenImportedAodIsEnabled() {
        val enabled = ImportPreview(
            valid = true,
            imported = mapOf(FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = true)),
        )
        val disabled = ImportPreview(
            valid = true,
            imported = mapOf(FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = false)),
        )
        val other = ImportPreview(
            valid = true,
            imported = mapOf(FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(enabled = true)),
        )
        assertTrue(RollbackLogic.importNeedsSoftReboot(enabled))
        assertFalse(RollbackLogic.importNeedsSoftReboot(disabled))
        assertFalse(RollbackLogic.importNeedsSoftReboot(other))
        assertFalse(RollbackLogic.importNeedsSoftReboot(ImportPreview(valid = true)))
    }

    // ------------------------------------------------------------------ LogConsole styling

    @Test
    fun styledLogLines_coloursKnownPrefixesAndKeepsText() {
        val text = "$ echo hi\n✓ done\n! warn\n× fail\nplain line"
        val annotated = styledLogLines(text, KollaCodePalette)
        assertEquals(text, annotated.text)

        fun spanColorAt(index: Int): androidx.compose.ui.graphics.Color? =
            annotated.spanStyles.firstOrNull { index >= it.start && index < it.end }?.item?.color

        assertEquals(KollaCodePalette.command, spanColorAt(text.indexOf("$ ")))
        assertEquals(KollaCodePalette.success, spanColorAt(text.indexOf("✓ ")))
        assertEquals(KollaCodePalette.warning, spanColorAt(text.indexOf("! ")))
        assertEquals(KollaCodePalette.error, spanColorAt(text.indexOf("× ")))
        assertEquals(KollaCodePalette.foreground, spanColorAt(text.indexOf("plain line")))
        // The rest of a prefixed line uses the foreground colour.
        assertEquals(KollaCodePalette.foreground, spanColorAt(text.indexOf("echo hi")))
    }

    @Test
    fun styledLogLines_normalizesWindowsLineEndings() {
        val annotated = styledLogLines("a\r\nb\rc", KollaCodePalette)
        assertEquals("a\nb\nc", annotated.text)
    }
}
