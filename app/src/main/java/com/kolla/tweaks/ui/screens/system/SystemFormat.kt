package com.kolla.tweaks.ui.screens.system

import com.kolla.tweaks.core.model.CheckStatus
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.HealthCheck
import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.JournalKind
import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.ui.restartTargetShort
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Pure presentation logic of Система → Обзор / Журнал / Проверки and the Root tools diagnostics.
 *
 * No Compose or Android imports here, so filtering, day grouping, export text and the checks report
 * are unit-testable on the JVM.
 */

// ---------------------------------------------------------------------------------------------
// Journal filters and titles
// ---------------------------------------------------------------------------------------------

/** Filter chips of the journal: Все / Применения / Откаты / Перезапуски / Ошибки / Система. */
enum class JournalFilter(val label: String) {
    ALL("Все"),
    APPLY("Применения"),
    ROLLBACK("Откаты"),
    RESTART("Перезапуски"),
    ERROR("Ошибки"),
    SYSTEM("Система"),
}

fun journalKindLabel(kind: JournalKind): String = when (kind) {
    JournalKind.APPLY -> "Применение"
    JournalKind.OPTIONS -> "Настройки"
    JournalKind.ROLLBACK -> "Откат"
    JournalKind.RESTART -> "Перезапуск"
    JournalKind.SAFE_MODE -> "Безопасный режим"
    JournalKind.IMPORT -> "Импорт"
    JournalKind.SYSTEM -> "Система"
}

/** Action phrase of a journal entry; failures name the failed action explicitly. */
fun journalActionLabel(entry: JournalEntry): String = when (entry.kind) {
    JournalKind.APPLY -> if (entry.success) "Применение" else "Ошибка применения"
    JournalKind.OPTIONS -> if (entry.success) "Настройки" else "Ошибка настроек"
    JournalKind.ROLLBACK -> if (entry.success) "Откат" else "Ошибка отката"
    JournalKind.RESTART -> if (entry.success) "Перезапуск" else "Ошибка перезапуска"
    JournalKind.SAFE_MODE -> if (entry.success) "Безопасный режим" else "Ошибка безопасного режима"
    JournalKind.IMPORT -> if (entry.success) "Импорт копии" else "Ошибка импорта"
    JournalKind.SYSTEM -> if (entry.success) "Система" else "Ошибка системы"
}

/**
 * Row title. Feature entries carry only the tweak title from the engine («Fullscreen AOD»), so the
 * action prefix is added: «Применение · Fullscreen AOD». System entries already are full sentences
 * («Перезапуск System UI», «Безопасный режим включён») and are shown as-is.
 */
fun journalEntryTitle(entry: JournalEntry): String {
    val isFeature = entry.featureId != null && KollaCatalog.feature(entry.featureId) != null
    return if (isFeature) "${journalActionLabel(entry)} · ${entry.title}" else entry.title
}

/**
 * Kind bucket of [filter] (ERROR is special: any entry with `success == false`). IMPORT, SAFE_MODE
 * and SYSTEM live under «Система»; OPTIONS counts as an apply.
 */
fun journalEntryMatches(entry: JournalEntry, filter: JournalFilter, tweakId: String?): Boolean {
    if (tweakId != null && entry.featureId != tweakId) return false
    return when (filter) {
        JournalFilter.ALL -> true
        JournalFilter.APPLY -> entry.kind == JournalKind.APPLY || entry.kind == JournalKind.OPTIONS
        JournalFilter.ROLLBACK -> entry.kind == JournalKind.ROLLBACK
        JournalFilter.RESTART -> entry.kind == JournalKind.RESTART
        JournalFilter.ERROR -> !entry.success
        JournalFilter.SYSTEM ->
            entry.kind == JournalKind.SYSTEM || entry.kind == JournalKind.SAFE_MODE || entry.kind == JournalKind.IMPORT
    }
}

fun filterJournal(entries: List<JournalEntry>, filter: JournalFilter, tweakId: String?): List<JournalEntry> =
    entries.filter { journalEntryMatches(it, filter, tweakId) }

// ---------------------------------------------------------------------------------------------
// Day grouping
// ---------------------------------------------------------------------------------------------

private val MONTHS_FULL_RU = arrayOf(
    "января", "февраля", "марта", "апреля", "мая", "июня",
    "июля", "августа", "сентября", "октября", "ноября", "декабря",
)

private fun startOfDay(epochMs: Long, locale: Locale): Calendar =
    Calendar.getInstance(locale).apply {
        timeInMillis = epochMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

private fun sameCalendarDay(a: Calendar, b: Calendar): Boolean =
    a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

/** Local start-of-day millis used as the grouping bucket key. */
fun journalDayBucket(timestamp: Long, locale: Locale = Locale.getDefault()): Long =
    startOfDay(timestamp, locale).timeInMillis

/** Group header: «Сегодня», «Вчера», «1 января» (adds the year when it differs from [now]). */
fun journalDayLabel(timestamp: Long, now: Long, locale: Locale = Locale.getDefault()): String {
    val cal = Calendar.getInstance(locale).apply { timeInMillis = timestamp }
    val today = Calendar.getInstance(locale).apply { timeInMillis = now }
    val yesterday = Calendar.getInstance(locale).apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, -1)
    }
    return when {
        sameCalendarDay(cal, today) -> "Сегодня"
        sameCalendarDay(cal, yesterday) -> "Вчера"
        cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) ->
            "${cal.get(Calendar.DAY_OF_MONTH)} ${MONTHS_FULL_RU[cal.get(Calendar.MONTH)]}"
        else ->
            "${cal.get(Calendar.DAY_OF_MONTH)} ${MONTHS_FULL_RU[cal.get(Calendar.MONTH)]} ${cal.get(Calendar.YEAR)}"
    }
}

/** Flat list item of the journal list: either a day header or an entry row. */
sealed interface JournalListItem {
    val key: String

    data class DayHeader(val label: String, val bucket: Long) : JournalListItem {
        override val key: String get() = "day_$bucket"
    }

    data class EntryRow(val entry: JournalEntry) : JournalListItem {
        override val key: String get() = "entry_${entry.id}"
    }
}

/**
 * Flattens journal entries (newest first) into day headers + rows. Entries are stably sorted by
 * timestamp descending, so the order inside one day stays reverse-chronological.
 */
fun buildJournalList(
    entries: List<JournalEntry>,
    now: Long,
    locale: Locale = Locale.getDefault(),
): List<JournalListItem> {
    val result = ArrayList<JournalListItem>(entries.size + 4)
    var lastBucket: Long? = null
    for (entry in entries.sortedByDescending { it.timestamp }) {
        val bucket = journalDayBucket(entry.timestamp, locale)
        if (bucket != lastBucket) {
            result += JournalListItem.DayHeader(journalDayLabel(entry.timestamp, now, locale), bucket)
            lastBucket = bucket
        }
        result += JournalListItem.EntryRow(entry)
    }
    return result
}

// ---------------------------------------------------------------------------------------------
// Journal export (SAF text file)
// ---------------------------------------------------------------------------------------------

const val JOURNAL_EXPORT_MAX_ENTRIES: Int = 500
const val JOURNAL_EXPORT_MAX_BYTES: Int = 256 * 1024

/** Suggested SAF file name: `kolla-tweaks-journal-YYYYMMDD.txt`. */
fun journalExportFileName(now: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String =
    "kolla-tweaks-journal-${SimpleDateFormat("yyyyMMdd", locale).format(Date(now))}.txt"

data class JournalExport(
    val text: String,
    val included: Int,
    val total: Int,
    val truncated: Boolean,
)

/**
 * Plain-text journal export: header + `[dd.MM.yyyy HH:mm:ss] action · title · status` lines with
 * indented detail. Capped to the newest [JOURNAL_EXPORT_MAX_ENTRIES] entries and
 * [JOURNAL_EXPORT_MAX_BYTES] UTF-8 bytes; the header states it when anything was left out.
 */
fun buildJournalExport(
    entries: List<JournalEntry>,
    now: Long,
    locale: Locale = Locale.getDefault(),
    versionName: String = "2.0.0",
): JournalExport {
    val sorted = entries.sortedByDescending { it.timestamp }
    val capped = sorted.take(JOURNAL_EXPORT_MAX_ENTRIES)
    val stamp = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", locale)
    fun block(entry: JournalEntry): String = buildString {
        append('[').append(stamp.format(Date(entry.timestamp))).append("] ")
        append(journalEntryTitle(entry))
        append(if (entry.success) " · успешно" else " · ошибка")
        append('\n')
        val detail = entry.detail.trimEnd()
        if (detail.isNotEmpty()) {
            for (line in detail.lines()) {
                append("    ").append(line).append('\n')
            }
        }
    }

    // The header is short but Cyrillic costs 2 bytes per char in UTF-8, so reserve some room.
    val headerReserve = 1536
    val budget = JOURNAL_EXPORT_MAX_BYTES - headerReserve
    val blocks = ArrayList<String>()
    var usedBytes = 0
    for (entry in capped) {
        val block = block(entry)
        val size = block.toByteArray(Charsets.UTF_8).size
        if (usedBytes + size > budget) break
        blocks += block
        usedBytes += size
    }
    val included = blocks.size
    val truncated = included < sorted.size
    val exportedAt = SimpleDateFormat("dd.MM.yyyy HH:mm", locale).format(Date(now))
    val header = buildString {
        appendLine("Kolla Tweaks — журнал действий")
        appendLine("Приложение: Kolla Tweaks $versionName")
        appendLine("Экспорт: $exportedAt")
        appendLine("Записей в файле: $included из ${sorted.size}")
        appendLine("Порядок: от новых к старым")
        if (truncated) {
            appendLine(
                "Внимание: файл сокращён (лимит $JOURNAL_EXPORT_MAX_ENTRIES записей / " +
                    "${JOURNAL_EXPORT_MAX_BYTES / 1024} КБ), включены только последние записи.",
            )
        }
        appendLine()
    }
    val body = if (blocks.isEmpty()) {
        if (sorted.isEmpty()) "Записей нет.\n" else ""
    } else {
        blocks.joinToString(separator = "")
    }
    return JournalExport(text = header + body, included = included, total = sorted.size, truncated = truncated)
}

// ---------------------------------------------------------------------------------------------
// System status labels
// ---------------------------------------------------------------------------------------------

/** Vector status in the System glossary: «Vector подключён» / «Только CLI…» / «Не найден». */
fun vectorStatusLabel(vector: VectorSnapshot): String = when {
    vector.bound -> "Vector подключён"
    vector.cliAvailable -> "Только CLI (binder не подключён)"
    else -> "Не найден"
}

/** «Vector v2.2 · API 102» from the snapshot fields; empty when nothing is known. */
fun vectorFrameworkLine(vector: VectorSnapshot): String = buildList {
    vector.frameworkName?.takeIf { it.isNotBlank() }?.let { add(it.trim()) }
    vector.frameworkVersion?.takeIf { it.isNotBlank() }?.let { add(it.trim()) }
    vector.apiVersion?.let { add("API $it") }
}.joinToString(" · ")

/** Module flag: «Модуль включён» / «Модуль выключен» / «Состояние неизвестно». */
fun vectorModuleStateLabel(vector: VectorSnapshot): String = when (vector.effectiveEnabled) {
    true -> "Модуль включён"
    false -> "Модуль выключен"
    null -> "Состояние неизвестно"
}

/** Target state of a running Vector process (raw HookedTarget state name → Russian label). */
fun vectorTargetStateLabel(state: String): String = when (state.uppercase(Locale.ROOT)) {
    "UP_TO_DATE" -> "Актуально"
    "STALE" -> "Устарело"
    "RELOADING" -> "Перезагрузка…"
    "FAILED" -> "Ошибка"
    else -> state.ifBlank { "Неизвестно" }
}

/** Human feature state used by the checks report. */
fun featureStateLabel(fs: FeatureState?): String {
    if (fs == null) return "нет данных"
    return when {
        fs.rollbackFailed -> "откат не завершён" + (fs.error?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
        fs.pendingRestart != null -> "ждёт перезапуска (${restartTargetShort(fs.pendingRestart)})"
        fs.error != null -> "ошибка: ${fs.error}"
        fs.unavailable != null -> "недоступно: ${fs.unavailable}"
        fs.enabled && fs.applied -> "включён и проверен"
        fs.enabled -> "включён, не подтверждён"
        else -> "выключен"
    }
}

// ---------------------------------------------------------------------------------------------
// Health checks summary + text report
// ---------------------------------------------------------------------------------------------

data class ChecksSummary(
    val passed: Int = 0,
    val warnings: Int = 0,
    val errors: Int = 0,
    val running: Int = 0,
) {
    val total: Int get() = passed + warnings + errors + running

    /** Exact summary line: «Пройдено X · Предупреждений Y · Ошибок Z». */
    val line: String get() = "Пройдено $passed · Предупреждений $warnings · Ошибок $errors"
}

fun checksSummary(checks: List<HealthCheck>): ChecksSummary {
    var passed = 0
    var warnings = 0
    var errors = 0
    var running = 0
    for (check in checks) {
        when (check.status) {
            CheckStatus.PASS -> passed++
            CheckStatus.WARN -> warnings++
            CheckStatus.FAIL -> errors++
            CheckStatus.RUNNING -> running++
        }
    }
    return ChecksSummary(passed = passed, warnings = warnings, errors = errors, running = running)
}

/** Short Russian status word of one check. */
fun checkStatusLabel(status: CheckStatus): String = when (status) {
    CheckStatus.PASS -> "Пройдено"
    CheckStatus.WARN -> "Предупреждение"
    CheckStatus.FAIL -> "Ошибка"
    CheckStatus.RUNNING -> "Выполняется…"
}

/**
 * Clipboard report built from checks + system snapshot + features (design.md §2.5 #11).
 * Plain text, stable ordering, safe to paste into a chat or issue.
 */
fun buildChecksReport(
    checks: List<HealthCheck>,
    system: SystemState,
    features: Map<String, FeatureState>,
    now: Long = System.currentTimeMillis(),
    locale: Locale = Locale.getDefault(),
    versionName: String = "2.0.0",
): String {
    val summary = checksSummary(checks)
    val vector = system.vector
    val stamp = SimpleDateFormat("dd.MM.yyyy HH:mm", locale).format(Date(now))
    val device = listOf(system.deviceName, system.deviceModel)
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(" · ")
        .ifBlank { "—" }
    return buildString {
        appendLine("Kolla Tweaks $versionName — отчёт о проверках")
        appendLine("Дата: $stamp")
        appendLine("Устройство: $device")
        appendLine("ОС: ${system.osVersion.ifBlank { "—" }}")
        appendLine(
            "Сборка: ${system.buildId.ifBlank { "—" }} " +
                "(${if (system.buildSupported) "поддерживается" else "не поддерживается"})",
        )
        appendLine("Root: ${if (system.rootActive) "активен · временно, до перезагрузки" else "не активен"}")
        appendLine("Vector: ${vectorStatusLabel(vector)}")
        vectorFrameworkLine(vector).takeIf { it.isNotEmpty() }?.let { appendLine("Фреймворк: $it") }
        appendLine("Scope: ${vector.scopes.joinToString(", ").ifBlank { "нет" }}")
        appendLine(
            "Модуль: " + when (vector.effectiveEnabled) {
                true -> "включён"
                false -> "выключен"
                null -> "неизвестно"
            },
        )
        if (system.safeMode) appendLine("Безопасный режим: включён")
        if (vector.targets.isNotEmpty()) {
            appendLine("Цели Vector:")
            for (target in vector.targets) {
                appendLine(
                    "  ${target.processName} — ${vectorTargetStateLabel(target.state)} " +
                        "(PID ${target.pid}, v${target.loadedVersionCode})",
                )
            }
        }
        if (vector.errors.isNotEmpty()) {
            appendLine("Ошибки Vector:")
            vector.errors.forEach { appendLine("  • $it") }
        }
        appendLine("Итог: ${summary.line}")
        appendLine()
        appendLine("Проверки:")
        if (checks.isEmpty()) {
            appendLine("  Проверки ещё не запускались.")
        } else {
            for (check in checks) {
                val tag = when (check.status) {
                    CheckStatus.PASS -> "[OK]"
                    CheckStatus.WARN -> "[ВНИМАНИЕ]"
                    CheckStatus.FAIL -> "[ОШИБКА]"
                    CheckStatus.RUNNING -> "[…]"
                }
                appendLine("$tag ${check.title} — ${check.summary}")
                check.guidance?.takeIf { it.isNotBlank() }?.let { appendLine("  Рекомендация: $it") }
                check.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                    appendLine("  Детали:")
                    detail.lines().forEach { line -> appendLine("    $line") }
                }
            }
        }
        appendLine()
        appendLine("Твики:")
        for (spec in KollaCatalog.features) {
            appendLine("- ${spec.title} [${spec.id}]: ${featureStateLabel(features[spec.id])}")
        }
        val systemOnlyErrors = system.errors.filterNot { it in vector.errors }
        if (systemOnlyErrors.isNotEmpty()) {
            appendLine()
            appendLine("Ошибки проверки системы:")
            systemOnlyErrors.forEach { appendLine("• $it") }
        }
    }.trimEnd() + "\n"
}

// ---------------------------------------------------------------------------------------------
// Pending restarts summary (Root tools)
// ---------------------------------------------------------------------------------------------

/**
 * «Ждут перезапуска: System UI — 2, мягкая перезагрузка — 1» for the pending info line of the
 * Root tools screen; null when nothing is pending.
 */
fun pendingRestartsSummary(features: Collection<FeatureState>): String? {
    val pending = features.filter { it.pendingRestart != null }
    if (pending.isEmpty()) return null
    val parts = pending
        .groupBy { it.pendingRestart }
        .map { (target, list) -> "${restartTargetShort(target)} — ${list.size}" }
    return "Ждут перезапуска: ${parts.joinToString(", ")}"
}
