package com.kolla.tweaks.ui.components

import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.ui.enabledTweaksPhrase
import com.kolla.tweaks.ui.formatTime
import com.kolla.tweaks.ui.pendingVerbPhrase
import com.kolla.tweaks.ui.scopeCount
import com.kolla.tweaks.ui.snapshotCount

/**
 * Pure presentation logic of the System Pulse hero (design.md §4.1 content matrix).
 * No Compose or Android imports here so the whole matrix is unit-testable on the JVM.
 */

enum class PulseDot { PRIMARY, WARNING, OUTLINE, NONE }

/** One of the three hero cells: label, value, hint, status dot. */
data class PulseCell(
    val label: String,
    val value: String,
    val hint: String? = null,
    val dot: PulseDot = PulseDot.NONE,
    val dimmed: Boolean = false,
)

enum class PulseTone { NORMAL, WARNING }

/** Aggregated counts shown by the hero; computed by the screen from [EngineState]. */
data class SystemPulseCounts(
    val enabledCount: Int = 0,
    val pendingRestarts: Int = 0,
    val errors: Int = 0,
    val restorePointCount: Int = 0,
    val lastRestoreAt: Long? = null,
    val safeMode: Boolean = false,
)

/** Everything [SystemPulseCard] renders. Always derived from live engine state. */
data class SystemPulseUi(
    val eyebrow: String,
    val headline: String,
    val subtitle: String,
    /** Text of the live pill: «Проверено сейчас», «Проверено 18:42» or «Проверяю…». */
    val checkedLabel: String,
    /** True while a check is running or before the first result — the live pill shows a spinner. */
    val checking: Boolean,
    /** True when the pill should pulse (fresh, non-checking result). */
    val live: Boolean,
    val tone: PulseTone,
    val root: PulseCell,
    val vector: PulseCell,
    val rollback: PulseCell,
) {
    companion object {
        const val EYEBROW: String = "Состояние системы"
        private const val FRESH_WINDOW_MS = 60_000L

        /**
         * Maps [system] + [counts] onto the design matrix, in priority order:
         * first check → safe mode → root missing → Vector missing/disabled → other OriginOS build →
         * errors → pending restarts → healthy (0 on / with tweaks).
         */
        fun from(
            system: SystemState,
            counts: SystemPulseCounts,
            now: Long = System.currentTimeMillis(),
        ): SystemPulseUi {
            val firstCheck = system.checkedAt == null
            val checking = system.checking || firstCheck
            val safeMode = system.safeMode || counts.safeMode
            val errors = counts.errors.coerceAtLeast(0)
            val pending = counts.pendingRestarts.coerceAtLeast(0)

            val checkedAt = system.checkedAt
            val checkedLabel = when {
                checking || checkedAt == null -> "Проверяю…"
                now - checkedAt < FRESH_WINDOW_MS -> "Проверено сейчас"
                else -> "Проверено ${formatTime(checkedAt)}"
            }
            val live = !checking && checkedAt != null

            val rootPlaceholder = PulseCell(label = "Root", value = "…", dot = PulseDot.NONE, dimmed = true)
            val vectorPlaceholder = PulseCell(label = "Vector", value = "…", dot = PulseDot.NONE, dimmed = true)
            val rollbackCached = rollbackCell(counts, errors)

            // Row 1: first check, no cache yet.
            if (firstCheck) {
                return SystemPulseUi(
                    eyebrow = EYEBROW,
                    headline = "Проверяю систему…",
                    subtitle = "Root, Vector и OriginOS",
                    checkedLabel = checkedLabel,
                    checking = true,
                    live = false,
                    tone = PulseTone.NORMAL,
                    root = rootPlaceholder,
                    vector = vectorPlaceholder,
                    rollback = rollbackCached,
                )
            }

            // Cached data while a refresh is running: cells dim to 60 %.
            val dimCached = system.checking
            val rootCell = rootActual(system).let { if (dimCached) it.copy(dimmed = true) else it }
            val vectorCell = vectorActual(system).let { if (dimCached) it.copy(dimmed = true) else it }

            fun ui(
                headline: String,
                subtitle: String,
                tone: PulseTone,
                rollback: PulseCell = rollbackCached,
            ) = SystemPulseUi(
                eyebrow = EYEBROW,
                headline = headline,
                subtitle = subtitle,
                checkedLabel = checkedLabel,
                checking = checking,
                live = live,
                tone = tone,
                root = rootCell,
                vector = vectorCell,
                rollback = rollback,
            )

            // Row 2: safe mode.
            if (safeMode) {
                return ui(
                    headline = "Безопасный режим",
                    subtitle = "Твики отключены, применение заблокировано",
                    tone = PulseTone.WARNING,
                )
            }

            // Row 3: root missing.
            if (!system.rootActive) {
                return ui(
                    headline = "Нужен Root",
                    subtitle = "Без Root доступны только диагностика и откат",
                    tone = PulseTone.WARNING,
                )
            }

            // Row 4: root active, Vector missing or module disabled.
            if (system.vectorMissing || system.moduleDisabled) {
                return ui(
                    headline = if (system.vectorMissing) "Vector не найден" else "Vector выключен",
                    subtitle = "Доступны Root-твики; Vector-твики ждут подключения",
                    tone = PulseTone.WARNING,
                )
            }

            // Row 5: partial / unsupported build.
            if (!system.buildSupported) {
                return ui(
                    headline = "Другая сборка OriginOS",
                    subtitle = "Проверьте список поддерживаемых сборок в разделе «Система»",
                    tone = PulseTone.WARNING,
                )
            }

            // Row 6: errors > 0.
            if (errors > 0) {
                return ui(
                    headline = "Требует внимания",
                    subtitle = "Ошибок: $errors · откройте «Откат» или журнал",
                    tone = PulseTone.WARNING,
                    rollback = rollbackCell(counts, errors),
                )
            }

            // Row 7: pending restarts, no errors.
            if (pending > 0) {
                return ui(
                    headline = "Всё под контролем",
                    subtitle = "${enabledTweaksPhrase(counts.enabledCount)} · ${pendingVerbPhrase(pending)}",
                    tone = PulseTone.NORMAL,
                )
            }

            // Row 8: healthy, nothing enabled.
            if (counts.enabledCount <= 0) {
                return ui(
                    headline = "Всё под контролем",
                    subtitle = "Пока ничего не включено — начните с каталога",
                    tone = PulseTone.NORMAL,
                )
            }

            // Row 9: healthy, tweaks on.
            return ui(
                headline = "Всё под контролем",
                subtitle = "${enabledTweaksPhrase(counts.enabledCount)} · root временный",
                tone = PulseTone.NORMAL,
            )
        }

        private fun rootActual(system: SystemState): PulseCell = if (system.rootActive) {
            PulseCell(label = "Root", value = "Активен", hint = "до перезагрузки", dot = PulseDot.PRIMARY)
        } else {
            PulseCell(label = "Root", value = "Нет доступа", hint = "нажмите, чтобы включить", dot = PulseDot.WARNING)
        }

        private fun vectorActual(system: SystemState): PulseCell = when {
            system.vectorMissing -> PulseCell(
                label = "Vector",
                value = "Не найден",
                hint = "подключите Vector",
                dot = PulseDot.OUTLINE,
            )
            system.moduleDisabled -> PulseCell(
                label = "Vector",
                value = "Модуль выключен",
                hint = "включите модуль в Vector",
                dot = PulseDot.OUTLINE,
            )
            else -> PulseCell(
                label = "Vector",
                value = "Подключён",
                hint = scopeCount(system.vector.scopes.size),
                dot = PulseDot.PRIMARY,
            )
        }

        private fun rollbackCell(counts: SystemPulseCounts, errors: Int): PulseCell {
            val hint = when {
                errors > 0 -> "есть ошибки"
                counts.lastRestoreAt != null -> "последний в ${formatTime(counts.lastRestoreAt)}"
                else -> null
            }
            return PulseCell(
                label = "Откат",
                value = snapshotCount(counts.restorePointCount.coerceAtLeast(0)),
                hint = hint,
                dot = if (errors > 0) PulseDot.WARNING else PulseDot.NONE,
            )
        }
    }
}
