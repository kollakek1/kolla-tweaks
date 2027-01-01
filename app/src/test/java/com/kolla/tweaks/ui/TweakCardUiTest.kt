package com.kolla.tweaks.ui

import com.kolla.tweaks.core.model.EngineState
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.GlobalOperation
import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.core.model.UnavailableAction
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.OptionKeys
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chip priority, lock rules and draft derivation of [AppUiState.cardUi] (design.md §3.7, §4.2):
 * busy → unavailable → error → needsRestart → draftDirty → applied → off.
 */
class TweakCardUiTest {

    private val banner = KollaCatalog.featureOrThrow(FeatureIds.COMPACT_CALL_BANNER)
    private val aod = KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD)

    private fun state(
        vararg features: FeatureState,
        initialized: Boolean = true,
        safeMode: Boolean = false,
        globalOperation: GlobalOperation? = null,
    ): AppUiState = AppUiState(
        engine = EngineState(
            initialized = initialized,
            system = SystemState(safeMode = safeMode),
            features = features.associateBy { it.id },
            globalOperation = globalOperation,
        ),
    )

    private fun bannerOff() = FeatureState(id = banner.id, options = banner.optionDefaults)

    // ---------------------------------------------------------------- chip priority

    @Test
    fun offState_hasNoChipAndAllowsInteraction() {
        val card = state(bannerOff()).cardUi(banner)
        assertEquals(TweakStatus.OFF, card.status)
        assertFalse(card.checked)
        assertFalse(card.draftDirty)
        assertTrue(card.canInteract)
        assertFalse(card.canRollback)
        assertFalse(card.canRollbackNow)
        assertTrue(card.ready)
    }

    @Test
    fun appliedState_verifiedOnlyWhenCheckedAndApplied() {
        val fs = bannerOff().copy(enabled = true, applied = true, verifiedAt = 1234L)
        val card = state(fs).cardUi(banner)
        assertEquals(TweakStatus.APPLIED, card.status)
        assertTrue(card.checked)
        assertTrue(card.canInteract)
        assertTrue(card.canRollback)
        assertTrue(card.canRollbackNow)
        assertEquals(1234L, card.verifiedAt)
    }

    @Test
    fun checkedWithoutApplied_isOffChipNotApplied() {
        val fs = bannerOff().copy(enabled = true, applied = false)
        val card = state(fs).cardUi(banner)
        assertEquals(TweakStatus.OFF, card.status)
        assertTrue(card.checked)
    }

    @Test
    fun draftDirty_beatsApplied_butNotPending() {
        val applied = bannerOff().copy(enabled = true, applied = true)
        val changed = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false))
        val dirty = state(applied).copy(drafts = mapOf(banner.id to changed)).cardUi(banner)
        assertTrue(dirty.draftDirty)
        assertEquals(TweakStatus.DRAFT_DIRTY, dirty.status)
        assertEquals(changed, dirty.draft)
        assertTrue(dirty.canApplyDraft)

        // Same draft as saved → not dirty
        val sameDraft = state(applied).copy(drafts = mapOf(banner.id to applied.options)).cardUi(banner)
        assertFalse(sameDraft.draftDirty)
        assertEquals(TweakStatus.APPLIED, sameDraft.status)
        assertFalse(sameDraft.canApplyDraft)

        // Pending restart has higher priority than a dirty draft
        val pending = applied.copy(applied = false, pendingRestart = RestartTarget.SYSTEM_UI)
        val pendingDirty = state(pending).copy(drafts = mapOf(banner.id to changed)).cardUi(banner)
        assertTrue(pendingDirty.draftDirty)
        assertEquals(TweakStatus.NEEDS_RESTART, pendingDirty.status)
    }

    @Test
    fun pendingRestart_beatsApplied() {
        val fs = bannerOff().copy(enabled = true, applied = false, pendingRestart = RestartTarget.SYSTEM_UI)
        val card = state(fs).cardUi(banner)
        assertEquals(TweakStatus.NEEDS_RESTART, card.status)
        assertEquals(RestartTarget.SYSTEM_UI, card.pendingRestart)
        assertTrue(card.canRollback)
        assertTrue(card.canInteract)
    }

    @Test
    fun error_beatsPendingAndDraft() {
        val fs = bannerOff().copy(
            enabled = false,
            error = "Не удалось применить изменения",
            pendingRestart = RestartTarget.SYSTEM_UI,
        )
        val changed = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false))
        val card = state(fs).copy(drafts = mapOf(banner.id to changed)).cardUi(banner)
        assertEquals(TweakStatus.ERROR, card.status)
        assertEquals("Не удалось применить изменения", card.error)
        assertTrue(card.canInteract)
    }

    @Test
    fun rollbackFailed_isErrorAndLocksApplyButAllowsRollback() {
        val fs = bannerOff().copy(enabled = false, rollbackFailed = true, error = "Откат не завершён")
        val card = state(fs).cardUi(banner)
        assertEquals(TweakStatus.ERROR, card.status)
        assertTrue(card.rollbackFailed)
        assertFalse(card.canInteract)
        assertTrue(card.canRollback)
        assertTrue(card.canRollbackNow)
    }

    @Test
    fun unavailable_beatsErrorDraftAndPending() {
        val fs = bannerOff().copy(
            enabled = true,
            error = "старая ошибка",
            pendingRestart = RestartTarget.SYSTEM_UI,
            unavailable = "Не выдан scope: com.android.systemui.",
            unavailableAction = UnavailableAction.GRANT_SCOPES,
        )
        val changed = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false))
        val card = state(fs).copy(drafts = mapOf(banner.id to changed)).cardUi(banner)
        assertEquals(TweakStatus.UNAVAILABLE, card.status)
        // Saved config keeps the switch ON while the chip explains «Недоступно».
        assertTrue(card.checked)
        assertEquals(UnavailableAction.GRANT_SCOPES, card.unavailableAction)
        assertFalse(card.canInteract)
        // Rollback stays available for saved config that cannot run right now.
        assertTrue(card.canRollbackNow)
    }

    @Test
    fun busy_beatsEverythingAndShowsTargetSwitchPosition() {
        val fs = bannerOff().copy(
            enabled = false,
            error = "старая ошибка",
            unavailable = "нет условий",
        )
        val applying = state(fs).copy(
            busyKinds = mapOf(banner.id to BusyKind.APPLYING),
            pendingTargets = mapOf(banner.id to true),
        ).cardUi(banner)
        assertEquals(TweakStatus.APPLYING, applying.status)
        assertTrue(applying.checked) // target ON while the engine is applying
        assertEquals(BusyKind.APPLYING, applying.busy)
        assertFalse(applying.canInteract)
        assertFalse(applying.canRollbackNow)

        val rollingBack = state(bannerOff().copy(enabled = true, applied = true)).copy(
            busyKinds = mapOf(banner.id to BusyKind.ROLLING_BACK),
            pendingTargets = mapOf(banner.id to false),
        ).cardUi(banner)
        assertEquals(TweakStatus.ROLLING_BACK, rollingBack.status)
        assertFalse(rollingBack.checked) // target OFF while rolling back
    }

    @Test
    fun engineBusyFlag_isTreatedAsApplying() {
        val fs = bannerOff().copy(busy = true)
        val card = state(fs).cardUi(banner)
        assertEquals(TweakStatus.APPLYING, card.status)
        assertEquals(BusyKind.APPLYING, card.busy)
        assertFalse(card.canInteract)
    }

    // ---------------------------------------------------------------- global locks

    @Test
    fun busyFeature_locksOtherCardsToo() {
        val busyAod = FeatureState(id = aod.id, busy = true)
        val other = state(bannerOff(), busyAod).cardUi(banner)
        assertFalse(other.canInteract)
        assertFalse(other.canRollbackNow)
        assertTrue(other.globalLocked)
        assertEquals(TweakStatus.OFF, other.status)
    }

    @Test
    fun globalOperation_locksEverything() {
        val op = GlobalOperation(title = "Перезапускаю System UI…", kind = GlobalOperation.Kind.RESTART)
        val fs = bannerOff().copy(enabled = true, applied = true)
        val card = state(fs, globalOperation = op).cardUi(banner)
        assertFalse(card.canInteract)
        assertFalse(card.canRollbackNow)
        assertTrue(card.globalLocked)
        assertEquals(TweakStatus.APPLIED, card.status)
    }

    @Test
    fun safeMode_blocksInteractionButKeepsStateAndRollback() {
        val fs = bannerOff().copy(enabled = true, applied = true)
        val card = state(fs, safeMode = true).cardUi(banner)
        assertTrue(card.safeMode)
        assertEquals(TweakStatus.APPLIED, card.status)
        assertFalse(card.canInteract)
        assertFalse(card.canApplyDraft)
        assertTrue(card.canRollbackNow)
    }

    @Test
    fun notInitialized_isNotReadyAndNotInteractive() {
        val card = state(bannerOff(), initialized = false).cardUi(banner)
        assertFalse(card.ready)
        assertFalse(card.canInteract)
        assertFalse(card.canRollbackNow)

        val missing = state().cardUi(aod)
        assertFalse(missing.ready)
        assertFalse(missing.canInteract)
        assertNull(missing.error)
        assertEquals(TweakStatus.OFF, missing.status)
    }

    @Test
    fun showTechnicalIds_isCarriedIntoCard() {
        val plain = state(bannerOff()).cardUi(banner)
        assertFalse(plain.showTechnicalIds)
        val technical = state(bannerOff()).copy(showTechnicalIds = true).cardUi(banner)
        assertTrue(technical.showTechnicalIds)
    }
}
