package com.kolla.tweaks.ui

import com.kolla.tweaks.core.model.CheckStatus
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.HealthCheck
import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.JournalKind
import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.core.model.VectorTargetInfo
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.ui.screens.system.JOURNAL_EXPORT_MAX_BYTES
import com.kolla.tweaks.ui.screens.system.JOURNAL_EXPORT_MAX_ENTRIES
import com.kolla.tweaks.ui.screens.system.JournalFilter
import com.kolla.tweaks.ui.screens.system.JournalListItem
import com.kolla.tweaks.ui.screens.system.buildChecksReport
import com.kolla.tweaks.ui.screens.system.buildJournalExport
import com.kolla.tweaks.ui.screens.system.buildJournalList
import com.kolla.tweaks.ui.screens.system.checksSummary
import com.kolla.tweaks.ui.screens.system.featureStateLabel
import com.kolla.tweaks.ui.screens.system.filterJournal
import com.kolla.tweaks.ui.screens.system.journalDayLabel
import com.kolla.tweaks.ui.screens.system.journalEntryTitle
import com.kolla.tweaks.ui.screens.system.journalExportFileName
import com.kolla.tweaks.ui.screens.system.pendingRestartsSummary
import com.kolla.tweaks.ui.screens.system.vectorFrameworkLine
import com.kolla.tweaks.ui.screens.system.vectorModuleStateLabel
import com.kolla.tweaks.ui.screens.system.vectorStatusLabel
import com.kolla.tweaks.ui.screens.system.vectorTargetStateLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

/**
 * Pure logic of Система / Root tools: journal filtering + day grouping + text export (caps included),
 * checks summary + clipboard report, Vector / feature labels.
 */
class SystemFormatTest {

    private val ru: Locale = Locale("ru")

    private fun stamp(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(ru).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun entry(
        id: String,
        ts: Long,
        kind: JournalKind = JournalKind.APPLY,
        featureId: String? = null,
        title: String = "Запись",
        detail: String = "",
        success: Boolean = true,
    ) = JournalEntry(id = id, timestamp = ts, kind = kind, featureId = featureId, title = title, detail = detail, success = success)

    // ------------------------------------------------------------------------------- journal filters

    @Test
    fun filterJournal_byKindErrorAndTweak() {
        val base = stamp(2027, Calendar.JANUARY, 1, 18, 0)
        val entries = listOf(
            entry("1", base + 1, JournalKind.APPLY, FeatureIds.FULLSCREEN_AOD),
            entry("2", base + 2, JournalKind.OPTIONS, FeatureIds.FULLSCREEN_AOD),
            entry("3", base + 3, JournalKind.ROLLBACK, FeatureIds.FULLSCREEN_AOD),
            entry("4", base + 4, JournalKind.RESTART, null, "Перезапуск System UI"),
            entry("5", base + 5, JournalKind.SYSTEM, null, "Выдача scope"),
            entry("6", base + 6, JournalKind.SAFE_MODE, null, "Безопасный режим включён"),
            entry("7", base + 7, JournalKind.IMPORT, null, "Импорт копии", success = false),
            entry("8", base + 8, JournalKind.APPLY, FeatureIds.NOTIF_GAP_FIX, "Зазор под виджетом", success = false),
        )

        assertEquals(entries, filterJournal(entries, JournalFilter.ALL, null))
        assertEquals(listOf("1", "2", "8"), filterJournal(entries, JournalFilter.APPLY, null).map { it.id })
        assertEquals(listOf("3"), filterJournal(entries, JournalFilter.ROLLBACK, null).map { it.id })
        assertEquals(listOf("4"), filterJournal(entries, JournalFilter.RESTART, null).map { it.id })
        assertEquals(listOf("7", "8"), filterJournal(entries, JournalFilter.ERROR, null).map { it.id })
        assertEquals(listOf("5", "6", "7"), filterJournal(entries, JournalFilter.SYSTEM, null).map { it.id })

        // Tweak filter combines with the kind filter.
        assertEquals(listOf("1", "2", "3"), filterJournal(entries, JournalFilter.ALL, FeatureIds.FULLSCREEN_AOD).map { it.id })
        assertEquals(listOf("3"), filterJournal(entries, JournalFilter.ROLLBACK, FeatureIds.FULLSCREEN_AOD).map { it.id })
        assertTrue(filterJournal(entries, JournalFilter.ERROR, FeatureIds.FULLSCREEN_AOD).isEmpty())
    }

    @Test
    fun journalEntryTitle_featureEntriesGetActionPrefix_systemEntriesStayAsIs() {
        val apply = entry("1", 1L, JournalKind.APPLY, FeatureIds.FULLSCREEN_AOD, "Fullscreen AOD")
        assertEquals("Применение · Fullscreen AOD", journalEntryTitle(apply))

        val rollbackFailed = entry("2", 2L, JournalKind.ROLLBACK, FeatureIds.FULLSCREEN_AOD, "Fullscreen AOD", success = false)
        assertEquals("Ошибка отката · Fullscreen AOD", journalEntryTitle(rollbackFailed))

        val options = entry("3", 3L, JournalKind.OPTIONS, FeatureIds.NOTIF_GAP_FIX, "Зазор под виджетом в шторке")
        assertEquals("Настройки · Зазор под виджетом в шторке", journalEntryTitle(options))

        val restart = entry("4", 4L, JournalKind.RESTART, null, "Перезапуск System UI")
        assertEquals("Перезапуск System UI", journalEntryTitle(restart))

        val safeMode = entry("5", 5L, JournalKind.SAFE_MODE, null, "Безопасный режим включён")
        assertEquals("Безопасный режим включён", journalEntryTitle(safeMode))

        // Unknown feature id is treated as a system entry (no invented prefix).
        val unknown = entry("6", 6L, JournalKind.SYSTEM, "removed_feature", "Старый твик")
        assertEquals("Старый твик", journalEntryTitle(unknown))
    }

    // ------------------------------------------------------------------------------- day grouping

    @Test
    fun journalDayLabel_todayYesterdayAndDates() {
        val now = stamp(2027, Calendar.JANUARY, 2, 12, 0)
        assertEquals("Сегодня", journalDayLabel(stamp(2027, Calendar.JANUARY, 2, 0, 5), now, ru))
        assertEquals("Вчера", journalDayLabel(stamp(2027, Calendar.JANUARY, 1, 23, 59), now, ru))
        assertEquals("30 декабря 2026", journalDayLabel(stamp(2026, Calendar.DECEMBER, 30, 10, 0), now, ru))
        assertEquals("5 марта 2025", journalDayLabel(stamp(2025, Calendar.MARCH, 5, 10, 0), now, ru))
    }

    @Test
    fun buildJournalList_insertsDayHeadersAndKeepsNewestFirst() {
        val now = stamp(2027, Calendar.JANUARY, 2, 12, 0)
        val entries = listOf(
            // newest first, as the engine keeps them
            entry("a", stamp(2027, Calendar.JANUARY, 2, 11, 0), title = "Сегодня 2"),
            entry("b", stamp(2027, Calendar.JANUARY, 2, 9, 0), title = "Сегодня 1"),
            entry("c", stamp(2027, Calendar.JANUARY, 1, 20, 0), title = "Вчера"),
            entry("d", stamp(2026, Calendar.DECEMBER, 30, 8, 0), title = "30 декабря"),
        )
        val list = buildJournalList(entries, now, ru)
        val headers = list.filterIsInstance<JournalListItem.DayHeader>().map { it.label }
        assertEquals(listOf("Сегодня", "Вчера", "30 декабря 2026"), headers)
        val rows = list.filterIsInstance<JournalListItem.EntryRow>().map { it.entry.id }
        assertEquals(listOf("a", "b", "c", "d"), rows)
        // Flattening order: header, rows of that day, next header, ...
        assertTrue(list[0] is JournalListItem.DayHeader)
        assertTrue(list[1] is JournalListItem.EntryRow)
        assertTrue(list[2] is JournalListItem.EntryRow)
        assertTrue(list[3] is JournalListItem.DayHeader)
        assertTrue(list[4] is JournalListItem.EntryRow)
        assertTrue(list[5] is JournalListItem.DayHeader)
        assertTrue(list[6] is JournalListItem.EntryRow)
        // Keys are unique for LazyColumn.
        assertEquals(list.size, list.map { it.key }.toSet().size)

        assertTrue(buildJournalList(emptyList(), now, ru).isEmpty())
    }

    // ------------------------------------------------------------------------------- journal export

    @Test
    fun journalExportFileName_hasDateAndTxtExtension() {
        val now = stamp(2027, Calendar.JANUARY, 1, 18, 42)
        assertEquals("kolla-tweaks-journal-20270101.txt", journalExportFileName(now, Locale.US))
    }

    @Test
    fun buildJournalExport_smallExportContainsHeaderEntriesAndIndentedDetail() {
        val now = stamp(2027, Calendar.JANUARY, 1, 18, 42)
        val entries = listOf(
            entry(
                "1",
                stamp(2027, Calendar.JANUARY, 1, 18, 40),
                JournalKind.APPLY,
                FeatureIds.FULLSCREEN_AOD,
                "Fullscreen AOD",
                "Проверено: твик активен.\nlog line",
            ),
            entry("2", stamp(2027, Calendar.JANUARY, 1, 18, 41), JournalKind.RESTART, null, "Перезапуск System UI"),
        )
        val export = buildJournalExport(entries, now, ru)
        assertFalse(export.truncated)
        assertEquals(2, export.included)
        assertEquals(2, export.total)
        val text = export.text
        assertTrue(text.startsWith("Kolla Tweaks — журнал действий"))
        assertTrue(text.contains("Приложение: Kolla Tweaks 2.0.0"))
        assertTrue(text.contains("Записей в файле: 2 из 2"))
        assertFalse(text.contains("Внимание"))
        // Newest first: restart (18:41) appears before apply (18:40).
        val restartIndex = text.indexOf("Перезапуск System UI")
        val applyIndex = text.indexOf("Применение · Fullscreen AOD")
        assertTrue(restartIndex in 0 until applyIndex)
        assertTrue(text.contains("    Проверено: твик активен.\n    log line\n"))
        assertTrue(text.contains("· успешно"))
    }

    @Test
    fun buildJournalExport_emptyJournalSaysNoEntries() {
        val export = buildJournalExport(emptyList(), stamp(2027, Calendar.JANUARY, 1, 18, 42), ru)
        assertTrue(export.text.contains("Записей нет."))
        assertFalse(export.truncated)
        assertEquals(0, export.included)
    }

    @Test
    fun buildJournalExport_capsAt500NewestEntriesAndMentionsTruncation() {
        val base = stamp(2027, Calendar.JANUARY, 1, 0, 0)
        // i = 0 oldest … i = 619 newest
        val entries = (0 until 620).map { i ->
            entry("id$i", base + i * 1000L, title = "Запись $i", detail = "детали $i")
        }
        val export = buildJournalExport(entries, base + 1_000_000L, ru)
        assertTrue(export.truncated)
        assertEquals(JOURNAL_EXPORT_MAX_ENTRIES, export.included)
        assertEquals(620, export.total)
        val text = export.text
        assertTrue(text.contains("Внимание"))
        assertTrue(text.contains("Записей в файле: 500 из 620"))
        assertTrue(text.contains("] Запись 619 ·"))
        assertTrue(text.contains("] Запись 120 ·"))
        assertFalse(text.contains("] Запись 119 ·"))
        assertFalse(text.contains("] Запись 0 ·"))
    }

    @Test
    fun buildJournalExport_respectsByteCapForHugeDetail() {
        val now = stamp(2027, Calendar.JANUARY, 1, 19, 0)
        val base = stamp(2027, Calendar.JANUARY, 1, 0, 0)
        val huge = "x".repeat(200_000)
        val entries = (0 until 3).map { i ->
            entry("id$i", base + i * 1000L, title = "Запись $i", detail = huge)
        }
        val export = buildJournalExport(entries, now, ru)
        assertTrue(export.truncated)
        assertEquals(1, export.included)
        assertEquals(3, export.total)
        assertTrue(export.text.toByteArray(Charsets.UTF_8).size <= JOURNAL_EXPORT_MAX_BYTES)
        assertTrue(export.text.contains("Внимание"))

        // A single block larger than the budget is skipped entirely and the file stays valid.
        val monster = listOf(entry("m", base, title = "Огромная", detail = "y".repeat(400_000)))
        val monsterExport = buildJournalExport(monster, now, ru)
        assertTrue(monsterExport.truncated)
        assertEquals(0, monsterExport.included)
        assertEquals(1, monsterExport.total)
        assertTrue(monsterExport.text.toByteArray(Charsets.UTF_8).size <= JOURNAL_EXPORT_MAX_BYTES)
        assertTrue(monsterExport.text.contains("Внимание"))
    }

    // ------------------------------------------------------------------------------- checks summary + report

    @Test
    fun checksSummary_countsStatusesAndBuildsExactLine() {
        val checks = listOf(
            HealthCheck("a", "A", CheckStatus.PASS, "ok"),
            HealthCheck("b", "B", CheckStatus.PASS, "ok"),
            HealthCheck("c", "C", CheckStatus.WARN, "warn"),
            HealthCheck("d", "D", CheckStatus.FAIL, "fail"),
            HealthCheck("e", "E", CheckStatus.RUNNING, "…"),
        )
        val summary = checksSummary(checks)
        assertEquals(2, summary.passed)
        assertEquals(1, summary.warnings)
        assertEquals(1, summary.errors)
        assertEquals(1, summary.running)
        assertEquals(5, summary.total)
        assertEquals("Пройдено 2 · Предупреждений 1 · Ошибок 1", summary.line)

        val empty = checksSummary(emptyList())
        assertEquals("Пройдено 0 · Предупреждений 0 · Ошибок 0", empty.line)
        assertEquals(0, empty.total)
    }

    @Test
    fun vectorLabels_coverBoundCliAndMissingStates() {
        assertEquals("Не найден", vectorStatusLabel(VectorSnapshot()))
        assertEquals("Состояние неизвестно", vectorModuleStateLabel(VectorSnapshot()))
        assertEquals("", vectorFrameworkLine(VectorSnapshot()))

        val cliOnly = VectorSnapshot(cliAvailable = true)
        assertEquals("Только CLI (binder не подключён)", vectorStatusLabel(cliOnly))

        val cliDisabled = VectorSnapshot(cliAvailable = true, moduleEnabled = false)
        assertEquals("Модуль выключен", vectorModuleStateLabel(cliDisabled))

        val bound = VectorSnapshot(
            bound = true,
            frameworkName = "Vector",
            frameworkVersion = "v2.2",
            apiVersion = 102,
            moduleEnabled = true,
        )
        assertEquals("Vector подключён", vectorStatusLabel(bound))
        assertEquals("Модуль включён", vectorModuleStateLabel(bound))
        assertEquals("Vector · v2.2 · API 102", vectorFrameworkLine(bound))
        assertEquals("API 102", vectorFrameworkLine(VectorSnapshot(bound = true, apiVersion = 102)))
    }

    @Test
    fun vectorTargetStateLabel_mapsKnownStates() {
        assertEquals("Актуально", vectorTargetStateLabel("UP_TO_DATE"))
        assertEquals("Устарело", vectorTargetStateLabel("STALE"))
        assertEquals("Перезагрузка…", vectorTargetStateLabel("RELOADING"))
        assertEquals("Ошибка", vectorTargetStateLabel("FAILED"))
        assertEquals("Актуально", vectorTargetStateLabel("up_to_date"))
        assertEquals("Странное", vectorTargetStateLabel("Странное"))
        assertEquals("Неизвестно", vectorTargetStateLabel(""))
    }

    @Test
    fun featureStateLabel_variants() {
        assertEquals("нет данных", featureStateLabel(null))
        assertEquals("выключен", featureStateLabel(FeatureState(id = "x")))
        assertEquals("включён и проверен", featureStateLabel(FeatureState(id = "x", enabled = true, applied = true)))
        assertEquals("включён, не подтверждён", featureStateLabel(FeatureState(id = "x", enabled = true)))
        assertEquals(
            "ждёт перезапуска (System UI)",
            featureStateLabel(FeatureState(id = "x", enabled = true, pendingRestart = RestartTarget.SYSTEM_UI)),
        )
        assertEquals(
            "ждёт перезапуска (мягкая перезагрузка)",
            featureStateLabel(FeatureState(id = "x", enabled = true, pendingRestart = RestartTarget.SOFT_REBOOT)),
        )
        assertEquals("ошибка: сломалось", featureStateLabel(FeatureState(id = "x", error = "сломалось")))
        assertEquals(
            "недоступно: Нужен Root",
            featureStateLabel(FeatureState(id = "x", enabled = true, unavailable = "Нужен Root")),
        )
        assertEquals(
            "откат не завершён: не вышло",
            featureStateLabel(FeatureState(id = "x", rollbackFailed = true, error = "не вышло")),
        )
        assertEquals("откат не завершён", featureStateLabel(FeatureState(id = "x", rollbackFailed = true)))
    }

    @Test
    fun buildChecksReport_containsSystemChecksFeaturesAndSummary() {
        val now = stamp(2027, Calendar.JANUARY, 1, 18, 42)
        val vector = VectorSnapshot(
            bound = true,
            frameworkName = "Vector",
            frameworkVersion = "v2.2",
            apiVersion = 102,
            serviceScopes = listOf("com.android.systemui", "com.vivo.gamecube"),
            moduleEnabled = true,
            errors = listOf("Vector: старая ошибка"),
            targets = listOf(
                VectorTargetInfo(
                    processName = "com.android.systemui",
                    pid = 4242,
                    uid = 1000,
                    state = "UP_TO_DATE",
                    loadedVersionCode = 2,
                ),
            ),
        )
        val system = SystemState(
            checking = false,
            rootActive = true,
            deviceModel = "iQOO Neo10",
            deviceName = "iQOO Neo10",
            osVersion = "OriginOS 7 · Android 17",
            buildId = KollaCatalog.TARGET_BUILD,
            buildSupported = true,
            vector = vector,
            checkedAt = now,
            errors = listOf("Vector: старая ошибка", "Root: таймаут"),
        )
        val checks = listOf(
            HealthCheck(
                id = "root_access",
                title = "Root-доступ",
                status = CheckStatus.PASS,
                summary = "Root активен (временно)",
            ),
            HealthCheck(
                id = "device_build",
                title = "Сборка устройства",
                status = CheckStatus.WARN,
                summary = "Другая сборка OriginOS",
                guidance = "Проверяйте каждый твик",
                detail = "Модель: iQOO Neo10\nСборка: X",
            ),
        )
        val features = mapOf(
            FeatureIds.FULLSCREEN_AOD to FeatureState(
                id = FeatureIds.FULLSCREEN_AOD,
                enabled = true,
                applied = true,
            ),
            FeatureIds.NOTIF_GAP_FIX to FeatureState(
                id = FeatureIds.NOTIF_GAP_FIX,
                enabled = true,
                pendingRestart = RestartTarget.SYSTEM_UI,
            ),
        )
        val report = buildChecksReport(checks, system, features, now = now, locale = ru)

        assertTrue(report.startsWith("Kolla Tweaks 2.0.0 — отчёт о проверках"))
        assertTrue(report.contains("Устройство: iQOO Neo10"))
        assertTrue(report.contains("ОС: OriginOS 7 · Android 17"))
        assertTrue(report.contains("Сборка: ${KollaCatalog.TARGET_BUILD} (поддерживается)"))
        assertTrue(report.contains("Root: активен · временно, до перезагрузки"))
        assertTrue(report.contains("Vector: Vector подключён"))
        assertTrue(report.contains("Фреймворк: Vector · v2.2 · API 102"))
        assertTrue(report.contains("Scope: com.android.systemui, com.vivo.gamecube"))
        assertTrue(report.contains("Модуль: включён"))
        assertTrue(report.contains("com.android.systemui — Актуально (PID 4242, v2)"))
        assertTrue(report.contains("Ошибки Vector:\n  • Vector: старая ошибка"))
        assertTrue(report.contains("Ошибки проверки системы:\n• Root: таймаут"))
        assertTrue(report.contains("Итог: Пройдено 1 · Предупреждений 1 · Ошибок 0"))
        assertTrue(report.contains("[OK] Root-доступ — Root активен (временно)"))
        assertTrue(report.contains("[ВНИМАНИЕ] Сборка устройства — Другая сборка OriginOS"))
        assertTrue(report.contains("Рекомендация: Проверяйте каждый твик"))
        assertTrue(report.contains("    Модель: iQOO Neo10\n    Сборка: X"))
        assertTrue(report.contains("- Fullscreen AOD [fullscreen_aod]: включён и проверен"))
        assertTrue(report.contains("- Зазор под виджетом в шторке [notif_gap_fix]: ждёт перезапуска (System UI)"))
        // Vector errors are listed once (not duplicated as generic system errors).
        assertEquals(1, Regex("Vector: старая ошибка").findAll(report).count())
    }

    @Test
    fun buildChecksReport_withoutChecksSaysNotRunYet() {
        val system = SystemState(checking = false, buildSupported = false, buildId = "OTHER_BUILD")
        val report = buildChecksReport(emptyList(), system, emptyMap(), now = stamp(2027, Calendar.JANUARY, 1, 18, 42), locale = ru)
        assertTrue(report.contains("Проверки ещё не запускались."))
        assertTrue(report.contains("Root: не активен"))
        assertTrue(report.contains("Vector: Не найден"))
        assertTrue(report.contains("(не поддерживается)"))
        assertTrue(report.contains("Итог: Пройдено 0 · Предупреждений 0 · Ошибок 0"))
        // All catalog features are listed even without feature state.
        assertTrue(report.contains("[fullscreen_aod]: нет данных"))
    }

    // ------------------------------------------------------------------------------- pending summary

    @Test
    fun pendingRestartsSummary_groupsByTargetAndHandlesEmpty() {
        assertNull(pendingRestartsSummary(listOf(FeatureState(id = "a"))))
        val pending = listOf(
            FeatureState(id = "a", enabled = true, pendingRestart = RestartTarget.SYSTEM_UI),
            FeatureState(id = "b", enabled = true, pendingRestart = RestartTarget.SYSTEM_UI),
            FeatureState(id = "c", enabled = true, pendingRestart = RestartTarget.SOFT_REBOOT),
        )
        assertEquals(
            "Ждут перезапуска: System UI — 2, мягкая перезагрузка — 1",
            pendingRestartsSummary(pending),
        )
    }
}
