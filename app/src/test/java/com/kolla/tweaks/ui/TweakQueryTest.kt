package com.kolla.tweaks.ui

import com.kolla.tweaks.core.model.UnavailableAction
import com.kolla.tweaks.feature.Backend
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.Risk
import com.kolla.tweaks.feature.TweakConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search normalization and filter logic of the Tweaks hub (design.md §4.4). */
class TweakQueryTest {

    private fun title(spec: FeatureSpec): String = KollaCatalog.category(spec.categoryId)?.title.orEmpty()

    private fun search(query: String, categoryId: String? = null): List<String> = queryTweaks(
        specs = KollaCatalog.features,
        categoryTitle = ::title,
        categoryId = categoryId,
        query = query,
        filter = TweaksFilter.NONE,
        cardFor = { null },
    ).map { it.id }

    private fun card(spec: FeatureSpec, status: TweakStatus): TweakCardUi = TweakCardUi(
        spec = spec,
        checked = status == TweakStatus.APPLIED,
        applied = status == TweakStatus.APPLIED,
        pendingRestart = if (status == TweakStatus.NEEDS_RESTART) spec.restart else null,
        error = null,
        rollbackFailed = false,
        unavailable = null,
        unavailableAction = UnavailableAction.NONE,
        residual = null,
        savedOptions = TweakConfig.EMPTY,
        draft = TweakConfig.EMPTY,
        draftDirty = status == TweakStatus.DRAFT_DIRTY,
        expanded = false,
        busy = null,
        status = status,
        canRollback = false,
        canInteract = true,
        canRollbackNow = false,
        safeMode = false,
        globalLocked = false,
        ready = true,
        showTechnicalIds = false,
        verifiedAt = null,
        detail = emptyList(),
        lastTxId = null,
    )

    // ---------------------------------------------------------------- normalization

    @Test
    fun normalize_trimsLowercasesAndReplacesYo() {
        assertEquals("aod ежик", normalizeQuery("  AOD Ёжик  "))
        assertEquals("", normalizeQuery("   "))
    }

    @Test
    fun tokens_splitOnWhitespace() {
        assertEquals(listOf("dual", "sim", "5g"), queryTokens("  Dual   SIM\t5G "))
        assertTrue(queryTokens("   ").isEmpty())
    }

    // ---------------------------------------------------------------- search

    @Test
    fun search_findsByTitleCaseInsensitive() {
        assertEquals(listOf(FeatureIds.FULLSCREEN_AOD), search("AOD"))
        assertEquals(listOf(FeatureIds.FULLSCREEN_AOD), search("aod"))
        assertEquals(listOf(FeatureIds.FULLSCREEN_AOD), search("fullscreen"))
    }

    @Test
    fun search_matchesCategoryTitleKeywordsAndGroup() {
        // «остров» only exists in the category title «Остров и статус-бар».
        assertEquals(listOf(FeatureIds.DUAL_SIM_SIGNAL_STACK), search("остров"))
        // Keyword «нагрев» belongs to the GameCube temperatures tweak.
        assertEquals(listOf(FeatureIds.GAMECUBE_PANEL_TEMPS), search("нагрев"))
        // Group «Панель производительности».
        assertEquals(2, search("производительности").size)
        // Technical id is searchable too.
        assertEquals(listOf(FeatureIds.NOTIF_GAP_FIX), search("notif_gap_fix"))
        // Backend label.
        assertEquals(5, search("vector").size)
        assertEquals(1, search("root").size)
    }

    @Test
    fun search_allTokensMustMatch() {
        assertEquals(listOf(FeatureIds.DUAL_SIM_SIGNAL_STACK), search("dual 5g"))
        assertEquals(listOf(FeatureIds.DUAL_SIM_SIGNAL_STACK), search("dual sim статус-бар"))
        assertTrue(search("dual aod").isEmpty())
        assertTrue(search("gamecube aod").isEmpty())
    }

    @Test
    fun search_blankQueryReturnsEverything() {
        assertEquals(KollaCatalog.features.size, search("   ").size)
    }

    @Test
    fun search_respectsSelectedCategory() {
        assertEquals(listOf(FeatureIds.DUAL_SIM_SIGNAL_STACK), search("dual", KollaCatalog.CAT_ISLAND))
        assertTrue(search("dual", KollaCatalog.CAT_GAMES).isEmpty())
        assertEquals(2, search("gamecube", KollaCatalog.CAT_GAMES).size)
    }

    // ---------------------------------------------------------------- filters

    @Test
    fun statusFilter_mapsToVisibleChip() {
        assertTrue(matchesStatus(StatusFilter.ENABLED, TweakStatus.APPLIED))
        assertFalse(matchesStatus(StatusFilter.ENABLED, TweakStatus.NEEDS_RESTART))
        assertTrue(matchesStatus(StatusFilter.PENDING, TweakStatus.NEEDS_RESTART))
        assertTrue(matchesStatus(StatusFilter.DIRTY, TweakStatus.DRAFT_DIRTY))
        assertTrue(matchesStatus(StatusFilter.ERROR, TweakStatus.ERROR))
        assertTrue(matchesStatus(StatusFilter.UNAVAILABLE, TweakStatus.UNAVAILABLE))
        assertFalse(matchesStatus(StatusFilter.DIRTY, TweakStatus.OFF))
    }

    @Test
    fun filter_groupsCombineWithAndInsideGroupWithOr() {
        val specs = KollaCatalog.features
        val aod = KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD)
        val notif = KollaCatalog.featureOrThrow(FeatureIds.NOTIF_GAP_FIX)
        val temps = KollaCatalog.featureOrThrow(FeatureIds.GAMECUBE_PANEL_TEMPS)

        val enabledFilter = TweaksFilter(status = StatusFilter.ENABLED)
        assertTrue(matchesFilter(aod, card(aod, TweakStatus.APPLIED), enabledFilter))
        assertFalse(matchesFilter(notif, card(notif, TweakStatus.NEEDS_RESTART), enabledFilter))

        // sources: OR inside the group (Root or Vector), empty = any
        val rootOrVector = TweaksFilter(sources = setOf(Backend.ROOT, Backend.VECTOR))
        assertTrue(matchesFilter(aod, card(aod, TweakStatus.OFF), rootOrVector))
        assertTrue(matchesFilter(notif, card(notif, TweakStatus.OFF), rootOrVector))
        val vectorOnly = TweaksFilter(sources = setOf(Backend.VECTOR))
        assertFalse(matchesFilter(aod, card(aod, TweakStatus.OFF), vectorOnly))
        assertTrue(matchesFilter(notif, card(notif, TweakStatus.OFF), vectorOnly))

        // risks: multi-select OR
        val lowRisk = TweaksFilter(risks = setOf(Risk.LOW))
        assertTrue(matchesFilter(temps, card(temps, TweakStatus.OFF), lowRisk))
        assertFalse(matchesFilter(notif, card(notif, TweakStatus.OFF), lowRisk))
        val lowOrMedium = TweaksFilter(risks = setOf(Risk.LOW, Risk.MEDIUM))
        assertTrue(matchesFilter(notif, card(notif, TweakStatus.OFF), lowOrMedium))

        // AND across groups
        val vectorLow = TweaksFilter(sources = setOf(Backend.VECTOR), risks = setOf(Risk.LOW))
        assertTrue(matchesFilter(temps, card(temps, TweakStatus.OFF), vectorLow))
        assertFalse(matchesFilter(notif, card(notif, TweakStatus.OFF), vectorLow))

        // AND with status chip
        val vectorLowPending = TweaksFilter(status = StatusFilter.PENDING, sources = setOf(Backend.VECTOR), risks = setOf(Risk.LOW))
        assertFalse(matchesFilter(temps, card(temps, TweakStatus.OFF), vectorLowPending))
        assertTrue(matchesFilter(temps, card(temps, TweakStatus.NEEDS_RESTART), vectorLowPending))

        // Empty filter matches everything
        assertTrue(matchesFilter(aod, card(aod, TweakStatus.OFF), TweaksFilter.NONE))
        assertTrue(matchesFilter(aod, null, TweaksFilter.NONE))
        // Status filter without a card cannot match
        assertFalse(matchesFilter(aod, null, enabledFilter))
        // Sanity: all specs are covered by Vector-only except AOD
        assertEquals(5, specs.count { Backend.VECTOR in it.backends })
    }

    @Test
    fun activeFilterChips_stableOrderAndRemoval() {
        val filter = TweaksFilter(
            status = StatusFilter.PENDING,
            sources = setOf(Backend.VECTOR, Backend.ROOT),
            risks = setOf(Risk.HIGH, Risk.MEDIUM),
        )
        assertEquals(3, filter.activeGroupCount)
        val chips = activeFilterChips(filter)
        assertEquals(listOf("Ждут перезапуск", "Root", "Vector", "Средний риск", "Высокий риск"), chips.map { it.label })

        val afterStatus = chips[0].remove
        assertEquals(null, afterStatus.status)
        assertEquals(setOf(Backend.ROOT, Backend.VECTOR), afterStatus.sources)
        assertEquals(setOf(Risk.MEDIUM, Risk.HIGH), afterStatus.risks)

        val afterRoot = chips[1].remove
        assertEquals(setOf(Backend.VECTOR), afterRoot.sources)
        val afterMedium = chips[3].remove
        assertEquals(setOf(Risk.HIGH), afterMedium.risks)
    }

    @Test
    fun filterDraft_toggleHelpers() {
        var f = TweaksFilter.NONE
        assertEquals(0, f.activeGroupCount)
        assertFalse(f.isActive)

        f = f.toggleStatus(StatusFilter.ERROR)
        assertEquals(StatusFilter.ERROR, f.status)
        f = f.toggleStatus(StatusFilter.ERROR)
        assertEquals(null, f.status)

        f = f.toggleSource(Backend.ROOT).toggleSource(Backend.VECTOR).toggleSource(Backend.ROOT)
        assertEquals(setOf(Backend.VECTOR), f.sources)

        f = f.toggleRisk(Risk.HIGH).toggleRisk(Risk.MEDIUM).toggleRisk(Risk.LOW)
        assertEquals(setOf(Risk.HIGH, Risk.MEDIUM, Risk.LOW), f.risks)
        assertEquals(2, f.activeGroupCount)
    }

    @Test
    fun queryTweaks_withFilterAndQuery() {
        val filter = TweaksFilter(sources = setOf(Backend.VECTOR), risks = setOf(Risk.LOW))
        val result = queryTweaks(
            specs = KollaCatalog.features,
            categoryTitle = ::title,
            categoryId = null,
            query = "gamecube",
            filter = filter,
            cardFor = { null },
        )
        assertEquals(2, result.size)
        assertTrue(result.all { it.group == "Панель производительности" })
    }

    @Test
    fun restartLabels() {
        assertEquals("System UI", restartTargetShort(RestartTarget.SYSTEM_UI))
        assertEquals("GameCube", restartTargetShort(RestartTarget.GAMECUBE))
        assertEquals("мягкая перезагрузка", restartTargetShort(RestartTarget.SOFT_REBOOT))
        assertEquals("", restartTargetShort(RestartTarget.NONE))
        assertEquals("Перезапустить System UI", restartTargetAction(RestartTarget.SYSTEM_UI))
    }
}
