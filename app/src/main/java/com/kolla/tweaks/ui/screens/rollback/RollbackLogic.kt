package com.kolla.tweaks.ui.screens.rollback

import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.ImportPreview
import com.kolla.tweaks.core.model.RestorePoint
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import com.kolla.tweaks.ui.AppUiState
import com.kolla.tweaks.ui.DiffRow
import com.kolla.tweaks.ui.TweakStatus
import com.kolla.tweaks.ui.components.formatOptionValue
import com.kolla.tweaks.ui.formatDateTime
import com.kolla.tweaks.ui.formatRelative
import com.kolla.tweaks.ui.formatTime
import com.kolla.tweaks.ui.tweakCount
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure, unit-testable model of the Rollback centre (design.md §4.7, §5.3 flows D/E/F).
 *
 * Everything the screen shows is derived here from [AppUiState]: hero headline and counters,
 * error rows (rollback-failed pinned first), pending-restart groups per [RestartTarget], active
 * rows with their rollback chip, residual notes, restore-point subtitles and import/export
 * summaries. No Android or Compose runtime dependencies.
 */

/** Maximum size of an imported backup file read through SAF (design.md §5.5). */
const val MAX_IMPORT_BYTES: Int = 2 * 1024 * 1024

/** Label used in the rollback preview for the stock values restored by the handler. */
const val ROLLBACK_TARGET_LABEL: String = "как было до Kolla"

enum class ErrorAction { RETRY_ROLLBACK, RETRY_APPLY }

data class RollbackStats(
    val activeCount: Int,
    val pendingCount: Int,
    val errorCount: Int,
    val rollbackFailedCount: Int,
    /** True when «Отключить все твики» has something to roll back or retry. */
    val hasRollbackTargets: Boolean,
)

data class ErrorItem(
    val spec: FeatureSpec,
    val feature: FeatureState,
    val action: ErrorAction,
    val actionEnabled: Boolean,
)

data class PendingItem(
    val spec: FeatureSpec,
    val feature: FeatureState,
    val canRollback: Boolean,
)

data class PendingGroup(
    val target: RestartTarget,
    val items: List<PendingItem>,
    val actionEnabled: Boolean,
)

data class ActiveItem(
    val spec: FeatureSpec,
    val feature: FeatureState,
    /** Status shown in the row: [TweakStatus.OFF] renders the neutral «Выключено» chip. */
    val chip: TweakStatus,
    val saved: TweakConfig,
    val subtitle: String?,
    val canRollback: Boolean,
)

data class ImportSummary(
    val willEnable: Int,
    val willChange: Int,
)

object RollbackLogic {

    /** True while a global operation, a per-tweak transaction or an import is in flight. */
    fun isLocked(state: AppUiState): Boolean =
        state.overlay != null ||
            state.importBusy ||
            state.busyKinds.isNotEmpty() ||
            state.engine.features.values.any { it.busy }

    private fun isError(fs: FeatureState): Boolean = fs.error != null || fs.rollbackFailed

    private fun isListed(fs: FeatureState): Boolean =
        fs.enabled || fs.applied || fs.pendingRestart != null || isError(fs)

    private fun canGlobalRollback(fs: FeatureState): Boolean =
        fs.enabled || fs.applied || fs.pendingRestart != null || fs.rollbackFailed

    fun stats(state: AppUiState): RollbackStats {
        val features = state.engine.features.values
        return RollbackStats(
            activeCount = features.count { it.enabled || it.applied },
            pendingCount = features.count { it.pendingRestart != null },
            errorCount = features.count { isError(it) },
            rollbackFailedCount = features.count { it.rollbackFailed },
            hasRollbackTargets = features.any { canGlobalRollback(it) },
        )
    }

    fun heroHeadline(safeMode: Boolean, stats: RollbackStats): String = when {
        safeMode -> "Безопасный режим включён"
        stats.errorCount > 0 -> "Есть что исправить"
        stats.activeCount > 0 || stats.pendingCount > 0 -> "Всё можно вернуть"
        else -> "Пока нечего откатывать"
    }

    fun heroSubtitle(safeMode: Boolean, stats: RollbackStats): String = when {
        safeMode -> "Твики отключены, применение новых заблокировано до выхода из режима."
        stats.rollbackFailedCount > 0 -> "Откат не завершён. Повторите попытку или откройте журнал."
        stats.errorCount > 0 -> "Есть ошибки применения. Подробности — в журнале."
        stats.activeCount > 0 || stats.pendingCount > 0 -> "Твики можно вернуть к значениям, которые были до Kolla Tweaks."
        else -> "Включите первый твик — Kolla сохранит точку восстановления перед применением."
    }

    /** Which retry action an error row offers: rollback when anything may remain changed, else apply. */
    fun errorAction(fs: FeatureState): ErrorAction = when {
        fs.rollbackFailed -> ErrorAction.RETRY_ROLLBACK
        fs.enabled || fs.applied || fs.pendingRestart != null -> ErrorAction.RETRY_ROLLBACK
        else -> ErrorAction.RETRY_APPLY
    }

    fun errorMessage(fs: FeatureState): String =
        fs.error?.takeIf { it.isNotBlank() }
            ?: if (fs.rollbackFailed) "Откат не завершён. Значения могут остаться изменёнными." else "Не удалось выполнить операцию."

    /** Error rows in catalog order with rollback-failed tweaks pinned first. */
    fun errorItems(state: AppUiState): List<ErrorItem> {
        val engine = state.engine
        val locked = isLocked(state)
        val ordered = KollaCatalog.features.mapNotNull { spec ->
            val fs = engine.features[spec.id] ?: return@mapNotNull null
            if (isError(fs)) spec to fs else null
        }.sortedBy { (_, fs) -> if (fs.rollbackFailed) 0 else 1 }
        return ordered.map { (spec, fs) ->
            val card = state.cardUi(spec)
            val action = errorAction(fs)
            val enabled = !locked && when (action) {
                ErrorAction.RETRY_ROLLBACK -> card.canRollbackNow
                ErrorAction.RETRY_APPLY -> card.canInteract
            }
            ErrorItem(spec = spec, feature = fs, action = action, actionEnabled = enabled)
        }
    }

    /** Pending-restart groups in target order: System UI, GameCube, soft reboot. */
    fun pendingGroups(state: AppUiState): List<PendingGroup> {
        val engine = state.engine
        val locked = isLocked(state)
        val order = listOf(RestartTarget.SYSTEM_UI, RestartTarget.GAMECUBE, RestartTarget.SOFT_REBOOT)
        return order.mapNotNull { target ->
            val items = KollaCatalog.features.mapNotNull { spec ->
                val fs = engine.features[spec.id] ?: return@mapNotNull null
                if (fs.pendingRestart != target) return@mapNotNull null
                val card = state.cardUi(spec)
                PendingItem(spec = spec, feature = fs, canRollback = !locked && card.canRollbackNow)
            }
            if (items.isEmpty()) null else PendingGroup(target = target, items = items, actionEnabled = !locked)
        }
    }

    /** Non-blank residual notes (e.g. the Fullscreen AOD property surviving until a cold reboot). */
    fun residualNotes(state: AppUiState): List<Pair<FeatureSpec, String>> =
        KollaCatalog.features.mapNotNull { spec ->
            val residual = state.engine.features[spec.id]?.residual?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            spec to residual
        }

    fun activeSubtitle(fs: FeatureState): String? = when {
        fs.pendingRestart != null -> "Изменения записаны · нужен перезапуск"
        isError(fs) -> null
        fs.verifiedAt != null -> "Проверено в ${formatTime(fs.verifiedAt)}"
        fs.enabled && fs.unavailable != null -> "Конфигурация сохранена, но не активна"
        else -> null
    }

    /**
     * The rollback centre does not edit drafts, so a dirty draft must not turn the row into
     * «Есть изменения»: it shows the verified state of the tweak instead.
     */
    fun activeChip(cardStatus: TweakStatus, fs: FeatureState): TweakStatus = when (cardStatus) {
        TweakStatus.DRAFT_DIRTY -> if (fs.enabled && fs.applied) TweakStatus.APPLIED else TweakStatus.OFF
        else -> cardStatus
    }

    /** Rows of the «Активные» group: enabled, applied, pending-restart or errored tweaks. */
    fun activeItems(state: AppUiState): List<ActiveItem> {
        val engine = state.engine
        val locked = isLocked(state)
        return KollaCatalog.features.mapNotNull { spec ->
            val fs = engine.features[spec.id] ?: return@mapNotNull null
            if (!isListed(fs)) return@mapNotNull null
            val card = state.cardUi(spec)
            ActiveItem(
                spec = spec,
                feature = fs,
                chip = activeChip(card.status, fs),
                saved = state.savedConfig(spec),
                subtitle = activeSubtitle(fs),
                canRollback = !locked && card.canRollbackNow,
            )
        }
    }

    /** Empty-state rule: nothing active/pending/errored/residual and no restore points either. */
    fun shouldShowEmptyState(state: AppUiState): Boolean =
        activeItems(state).isEmpty() &&
            errorItems(state).isEmpty() &&
            pendingGroups(state).isEmpty() &&
            residualNotes(state).isEmpty() &&
            state.engine.restorePoints.isEmpty()

    // ---------------------------------------------------------------------------------------
    // Active row detail
    // ---------------------------------------------------------------------------------------

    /** Saved options as `<title> to "<key> = <value>"` lines in mono. */
    fun savedOptionLines(spec: FeatureSpec, saved: TweakConfig): List<Pair<String, String>> =
        spec.options.map { option -> option.title to "${option.key} = ${formatOptionValue(option, saved)}" }

    /** Setting keys are single tokens with `_` or `.` (`full_screen_aod_enabled`, `ro.vivo.…`); diagnostics have spaces. */
    private fun looksLikeSettingKey(label: String): Boolean =
        (label.contains('_') || label.contains('.')) && !label.contains(' ')

    /**
     * Current → «как было до Kolla» rows shown inside an expanded active row. Only options that
     * differ from the catalog defaults are listed (same rule as the VM's rollback preview) plus
     * technical baseline keys from [FeatureState.detail] (labels that look like setting keys).
     */
    fun rollbackPreviewRows(
        spec: FeatureSpec,
        saved: TweakConfig,
        detail: List<Pair<String, String>>,
    ): List<DiffRow> {
        val rows = ArrayList<DiffRow>()
        for (option in spec.options) {
            val current = formatOptionValue(option, saved)
            val initial = formatOptionValue(option, spec.optionDefaults)
            if (current != initial) {
                rows += DiffRow(label = option.title, from = current, to = ROLLBACK_TARGET_LABEL)
            }
        }
        for ((label, value) in detail) {
            if (looksLikeSettingKey(label) && value.isNotBlank()) {
                rows += DiffRow(label = label, from = value, to = ROLLBACK_TARGET_LABEL)
            }
        }
        return rows
    }

    // ---------------------------------------------------------------------------------------
    // Backup / restore points
    // ---------------------------------------------------------------------------------------

    fun enabledTweakCount(state: AppUiState): Int = state.engine.features.values.count { it.enabled }

    /** Tweaks that will be written to the backup: enabled ones plus those with non-default options. */
    fun configuredTweakCount(state: AppUiState): Int = KollaCatalog.features.count { spec ->
        val fs = state.engine.features[spec.id] ?: return@count false
        fs.enabled || state.savedConfig(spec) != spec.optionDefaults
    }

    fun lastBackupLabel(lastBackupAt: Long?, now: Long = System.currentTimeMillis()): String =
        if (lastBackupAt == null) "Ещё не экспортировали" else "Последний экспорт: ${formatRelative(lastBackupAt, now)}"

    fun suggestedBackupFileName(now: Long = System.currentTimeMillis(), locale: Locale = Locale.US): String =
        "kolla-tweaks-${SimpleDateFormat("yyyyMMdd-HHmm", locale).format(Date(now))}.json"

    fun formatBackupSize(bytes: Int, locale: Locale = Locale.getDefault()): String {
        val b = bytes.coerceAtLeast(0)
        if (b < 1024) return "$b Б"
        val kb = b / 1024.0
        return if (kb < 100.0) String.format(locale, "%.1f КБ", kb) else "${Math.round(kb)} КБ"
    }

    fun restorePointSubtitle(point: RestorePoint, now: Long = System.currentTimeMillis()): String {
        val enabled = point.features.values.count { it.enabled }
        return "${tweakCount(enabled)} · ${formatRelative(point.timestamp, now)}"
    }

    // ---------------------------------------------------------------------------------------
    // Import preview
    // ---------------------------------------------------------------------------------------

    fun importSummary(preview: ImportPreview): ImportSummary {
        val willEnable = preview.imported.count { (id, cfg) ->
            cfg.enabled && preview.current[id]?.enabled != true
        }
        return ImportSummary(willEnable = willEnable, willChange = preview.changes.size)
    }

    fun importSummaryRows(preview: ImportPreview): List<Pair<String, String>> {
        val summary = importSummary(preview)
        return listOf(
            "Будет включено" to tweakCount(summary.willEnable),
            "Будет изменено" to tweakCount(summary.willChange),
        )
    }

    fun importDiffRows(preview: ImportPreview): List<DiffRow> =
        preview.changes.map { change ->
            val featureTitle = KollaCatalog.feature(change.featureId)?.title
            val label = if (featureTitle != null && featureTitle != change.title) {
                "$featureTitle · ${change.title}"
            } else {
                change.title
            }
            DiffRow(label = label, from = change.from, to = change.to)
        }

    fun importSourceLine(preview: ImportPreview, now: Long = System.currentTimeMillis()): String? {
        val parts = ArrayList<String>()
        preview.createdAt?.let { parts += "Создана ${formatDateTime(it, now)}" }
        preview.savedAtVersion?.takeIf { it.isNotBlank() }?.let { parts += "Kolla Tweaks $it" }
        preview.schema?.let { parts += "схема $it" }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** Importing an enabled Fullscreen AOD triggers the normal soft-reboot flow in the engine. */
    fun importNeedsSoftReboot(preview: ImportPreview): Boolean =
        preview.imported[FeatureIds.FULLSCREEN_AOD]?.enabled == true
}
