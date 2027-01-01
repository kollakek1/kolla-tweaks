package com.kolla.tweaks.ui

import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.ui.components.PulseDot
import com.kolla.tweaks.ui.components.PulseTone
import com.kolla.tweaks.ui.components.SystemPulseCounts
import com.kolla.tweaks.ui.components.SystemPulseUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Design matrix of System Pulse (unified/research/design.md §4.1).
 * Covers every row: first check, safe mode, root missing, Vector missing/disabled, other build,
 * errors, pending restarts, healthy with 0 / with tweaks, plus the live pill label and dimming.
 */
class SystemPulseUiTest {

    private val now = 1_800_000_000_000L

    private fun connectedVector(scopes: Int = 4): VectorSnapshot = VectorSnapshot(
        bound = true,
        frameworkName = "Vector",
        frameworkVersion = "2.2",
        apiVersion = 102,
        serviceScopes = List(scopes) { "scope.$it" },
    )

    private fun system(
        checking: Boolean = false,
        checkedAt: Long? = now - 10_000L,
        root: Boolean = true,
        vector: VectorSnapshot = connectedVector(),
        safeMode: Boolean = false,
        buildSupported: Boolean = true,
    ): SystemState = SystemState(
        checking = checking,
        rootActive = root,
        deviceModel = "iQOO Neo10",
        deviceName = "PD2425",
        osVersion = "OriginOS 7",
        buildId = "PD2425_A_17.2.15.3.W10",
        buildSupported = buildSupported,
        vector = vector,
        safeMode = safeMode,
        checkedAt = checkedAt,
    )

    private fun counts(
        enabled: Int = 0,
        pending: Int = 0,
        errors: Int = 0,
        points: Int = 0,
        lastPointAt: Long? = null,
    ): SystemPulseCounts = SystemPulseCounts(
        enabledCount = enabled,
        pendingRestarts = pending,
        errors = errors,
        restorePointCount = points,
        lastRestoreAt = lastPointAt,
    )

    // ---------------------------------------------------------------- row 1: first check

    @Test
    fun firstCheck_noCache_showsCheckingPlaceholdersAndCachedRollbackCount() {
        val ui = SystemPulseUi.from(
            system = system(checking = true, checkedAt = null, root = false, vector = VectorSnapshot()),
            counts = counts(points = 3, lastPointAt = now - 120_000L),
            now = now,
        )
        assertEquals("Проверяю систему…", ui.headline)
        assertEquals("Root, Vector и OriginOS", ui.subtitle)
        assertEquals("Проверяю…", ui.checkedLabel)
        assertTrue(ui.checking)
        assertFalse(ui.live)
        assertEquals(PulseTone.NORMAL, ui.tone)

        assertEquals("…", ui.root.value)
        assertTrue(ui.root.dimmed)
        assertEquals(PulseDot.NONE, ui.root.dot)
        assertEquals("…", ui.vector.value)
        assertTrue(ui.vector.dimmed)

        // Cached rollback count stays visible and is not dimmed.
        assertEquals("3 снимка", ui.rollback.value)
        assertFalse(ui.rollback.dimmed)
        assertEquals("последний в ${formatTime(now - 120_000L)}", ui.rollback.hint)
    }

    @Test
    fun firstCheck_noCacheWithZeroPoints() {
        val ui = SystemPulseUi.from(
            system = system(checking = true, checkedAt = null, root = false, vector = VectorSnapshot()),
            counts = counts(),
            now = now,
        )
        assertEquals("0 снимков", ui.rollback.value)
        assertNull(ui.rollback.hint)
    }

    // ---------------------------------------------------------------- row 2: safe mode

    @Test
    fun safeMode_headlineAndBlockedSubtitle_rootAndVectorActual() {
        val ui = SystemPulseUi.from(
            system = system(safeMode = true),
            counts = counts(points = 2),
            now = now,
        )
        assertEquals("Безопасный режим", ui.headline)
        assertEquals("Твики отключены, применение заблокировано", ui.subtitle)
        assertEquals(PulseTone.WARNING, ui.tone)
        assertEquals("Активен", ui.root.value)
        assertEquals("до перезагрузки", ui.root.hint)
        assertEquals(PulseDot.PRIMARY, ui.root.dot)
        assertEquals("Подключён", ui.vector.value)
        assertEquals("2 снимка", ui.rollback.value)
    }

    @Test
    fun safeModeFlagFromCountsIsAlsoHonoured() {
        val ui = SystemPulseUi.from(
            system = system(safeMode = false),
            counts = counts(points = 1).copy(safeMode = true),
            now = now,
        )
        assertEquals("Безопасный режим", ui.headline)
    }

    // ---------------------------------------------------------------- row 3: root missing

    @Test
    fun rootMissing_warningHeadlineAndActionableRootCell() {
        val ui = SystemPulseUi.from(
            system = system(root = false, vector = connectedVector(scopes = 2)),
            counts = counts(points = 4, lastPointAt = now - 1000L),
            now = now,
        )
        assertEquals("Нужен Root", ui.headline)
        assertEquals("Без Root доступны только диагностика и откат", ui.subtitle)
        assertEquals(PulseTone.WARNING, ui.tone)

        assertEquals("Нет доступа", ui.root.value)
        assertEquals(PulseDot.WARNING, ui.root.dot)
        assertEquals("нажмите, чтобы включить", ui.root.hint)

        // Vector is still reported truthfully (actual status).
        assertEquals("Подключён", ui.vector.value)
        assertEquals("2 области", ui.vector.hint)
        assertEquals(PulseDot.PRIMARY, ui.vector.dot)

        assertEquals("4 снимка", ui.rollback.value)
        assertEquals("последний в ${formatTime(now - 1000L)}", ui.rollback.hint)
        assertNull(ui.rollback.dot.takeIf { it != PulseDot.NONE })
    }

    @Test
    fun rootMissing_vectorMissing_rollbackHintShowsErrors() {
        val ui = SystemPulseUi.from(
            system = system(root = false, vector = VectorSnapshot()),
            counts = counts(points = 1, errors = 2),
            now = now,
        )
        assertEquals("Нужен Root", ui.headline)
        assertEquals("Не найден", ui.vector.value)
        assertEquals(PulseDot.OUTLINE, ui.vector.dot)
        assertEquals("есть ошибки", ui.rollback.hint)
        assertEquals(PulseDot.WARNING, ui.rollback.dot)
    }

    // ---------------------------------------------------------------- row 4: Vector missing / disabled

    @Test
    fun vectorMissing_rootActive() {
        val ui = SystemPulseUi.from(
            system = system(vector = VectorSnapshot(bound = false, cliAvailable = false)),
            counts = counts(enabled = 1, points = 1),
            now = now,
        )
        assertEquals("Vector не найден", ui.headline)
        assertEquals("Доступны Root-твики; Vector-твики ждут подключения", ui.subtitle)
        assertEquals(PulseTone.WARNING, ui.tone)
        assertEquals("Активен", ui.root.value)
        assertEquals("до перезагрузки", ui.root.hint)
        assertEquals("Не найден", ui.vector.value)
        assertEquals(PulseDot.OUTLINE, ui.vector.dot)
        assertEquals("1 снимок", ui.rollback.value)
    }

    @Test
    fun vectorModuleDisabled_rootActive() {
        val disabled = VectorSnapshot(bound = true, moduleEnabled = false)
        val ui = SystemPulseUi.from(
            system = system(vector = disabled),
            counts = counts(enabled = 2, points = 5),
            now = now,
        )
        assertEquals("Vector выключен", ui.headline)
        assertEquals("Доступны Root-твики; Vector-твики ждут подключения", ui.subtitle)
        assertEquals("Модуль выключен", ui.vector.value)
        assertEquals(PulseDot.OUTLINE, ui.vector.dot)
        assertEquals("5 снимков", ui.rollback.value)
    }

    @Test
    fun vectorConnected_scopePlurals() {
        val one = SystemPulseUi.from(system(checkedAt = now - 1000L, vector = connectedVector(1)), counts(enabled = 1, points = 1), now)
        assertEquals("Подключён", one.vector.value)
        assertEquals("1 область", one.vector.hint)
        assertEquals("1 твик включён · root временный", one.subtitle)

        val five = SystemPulseUi.from(system(vector = connectedVector(5)), counts(enabled = 1, points = 1), now)
        assertEquals("5 областей", five.vector.hint)
    }

    // ---------------------------------------------------------------- row 5: other OriginOS build

    @Test
    fun unsupportedBuild_winsOverErrorsAndPending() {
        val ui = SystemPulseUi.from(
            system = system(buildSupported = false),
            counts = counts(enabled = 3, pending = 1, errors = 2, points = 2),
            now = now,
        )
        assertEquals("Другая сборка OriginOS", ui.headline)
        assertEquals("Проверьте список поддерживаемых сборок в разделе «Система»", ui.subtitle)
        assertEquals(PulseTone.WARNING, ui.tone)
        assertEquals("Активен", ui.root.value)
        assertEquals("Подключён", ui.vector.value)
        assertEquals("2 снимка", ui.rollback.value)
        assertEquals("есть ошибки", ui.rollback.hint)
    }

    // ---------------------------------------------------------------- row 6: errors

    @Test
    fun errors_requireAttentionWithCount() {
        val ui = SystemPulseUi.from(
            system = system(),
            counts = counts(enabled = 2, pending = 1, errors = 3, points = 6, lastPointAt = now - 60_000L),
            now = now,
        )
        assertEquals("Требует внимания", ui.headline)
        assertEquals("Ошибок: 3 · откройте «Откат» или журнал", ui.subtitle)
        assertEquals(PulseTone.WARNING, ui.tone)
        assertEquals("есть ошибки", ui.rollback.hint)
        assertEquals(PulseDot.WARNING, ui.rollback.dot)
    }

    // ---------------------------------------------------------------- row 7: pending restarts

    @Test
    fun pendingRestarts_noErrors() {
        val one = SystemPulseUi.from(
            system = system(),
            counts = counts(enabled = 2, pending = 1, points = 3),
            now = now,
        )
        assertEquals("Всё под контролем", one.headline)
        assertEquals("2 твика включено · 1 ждёт перезапуска", one.subtitle)
        assertEquals(PulseTone.NORMAL, one.tone)

        val two = SystemPulseUi.from(
            system = system(),
            counts = counts(enabled = 5, pending = 2, points = 3),
            now = now,
        )
        assertEquals("Всё под контролем", two.headline)
        assertEquals("5 твиков включено · 2 ждут перезапуска", two.subtitle)
    }

    // ---------------------------------------------------------------- row 8: healthy, nothing on

    @Test
    fun healthy_nothingEnabled_pointsToCatalog() {
        val ui = SystemPulseUi.from(
            system = system(),
            counts = counts(points = 0),
            now = now,
        )
        assertEquals("Всё под контролем", ui.headline)
        assertEquals("Пока ничего не включено — начните с каталога", ui.subtitle)
        assertEquals(PulseTone.NORMAL, ui.tone)

        assertEquals("Активен", ui.root.value)
        assertEquals("до перезагрузки", ui.root.hint)
        assertEquals(PulseDot.PRIMARY, ui.root.dot)

        assertEquals("Подключён", ui.vector.value)
        assertEquals("4 области", ui.vector.hint)

        assertEquals("0 снимков", ui.rollback.value)
        assertNull(ui.rollback.hint)
        assertEquals(PulseDot.NONE, ui.rollback.dot)
    }

    // ---------------------------------------------------------------- row 9: healthy with tweaks

    @Test
    fun healthy_withTweaks_rootIsAlwaysTemporary() {
        val ui = SystemPulseUi.from(
            system = system(),
            counts = counts(enabled = 7, points = 10, lastPointAt = now - 180_000L),
            now = now,
        )
        assertEquals("Всё под контролем", ui.headline)
        assertEquals("7 твиков включено · root временный", ui.subtitle)
        assertEquals("Активен", ui.root.value)
        assertEquals("до перезагрузки", ui.root.hint)
        assertEquals("10 снимков", ui.rollback.value)
        assertEquals("последний в ${formatTime(now - 180_000L)}", ui.rollback.hint)
        assertEquals(PulseDot.NONE, ui.rollback.dot)
    }

    // ---------------------------------------------------------------- live pill + dimming

    @Test
    fun checkedLabel_freshVsTimestamp() {
        val fresh = SystemPulseUi.from(system(checkedAt = now - 30_000L), counts(enabled = 1), now)
        assertEquals("Проверено сейчас", fresh.checkedLabel)
        assertFalse(fresh.checking)
        assertTrue(fresh.live)

        val stampedAt = now - 5 * 60_000L
        val stamped = SystemPulseUi.from(system(checkedAt = stampedAt), counts(enabled = 1), now)
        assertEquals("Проверено ${formatTime(stampedAt)}", stamped.checkedLabel)
        assertFalse(stamped.checking)
        assertTrue(stamped.live)
    }

    @Test
    fun refreshingWithCachedData_dimsRootAndVectorOnly() {
        val ui = SystemPulseUi.from(
            system = system(checking = true, checkedAt = now - 120_000L),
            counts = counts(enabled = 2, points = 4, lastPointAt = now - 120_000L),
            now = now,
        )
        assertEquals("Проверяю…", ui.checkedLabel)
        assertTrue(ui.checking)
        assertFalse(ui.live)
        // Headline still reflects the cached state.
        assertEquals("Всё под контролем", ui.headline)
        assertTrue(ui.root.dimmed)
        assertTrue(ui.vector.dimmed)
        assertFalse(ui.rollback.dimmed)
        assertEquals("Активен", ui.root.value)
        assertEquals("4 снимка", ui.rollback.value)
    }
}
