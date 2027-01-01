package com.kolla.tweaks.core

import com.kolla.tweaks.core.model.OperationResult
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig

/** One line of the confirmation diff ("old → new"). */
data class PlanRow(val label: String, val from: String, val to: String)

/** Read-only preview of what an operation will change. Never fabricated: built from live probes. */
data class TweakPlan(
    val title: String,
    val rows: List<PlanRow> = emptyList(),
    val restart: RestartTarget = RestartTarget.NONE,
    val summary: String = "",
    val riskNote: String? = null,
)

/** Result of probing a feature's runtime state. */
data class ProbeResult(
    val applied: Boolean = false,
    val pendingRestart: RestartTarget? = null,
    val residual: String? = null,
    val detail: List<Pair<String, String>> = emptyList(),
    val verifiedAt: Long? = null,
    val error: String? = null,
)

data class VerifyResult(
    val ok: Boolean,
    val pendingRestart: RestartTarget? = null,
    val message: String = "",
    val detail: List<Pair<String, String>> = emptyList(),
)

/**
 * The contract every tweak backend implements (design §TweakHandler):
 * probe → planApply → apply → verifyApplied → planRollback → rollback → verifyRollback.
 * The engine never executes a tweak without a registered handler.
 */
interface TweakHandler {
    val featureId: String

    /** Runtime probe; must not throw (report failures via [ProbeResult.error]). */
    suspend fun probe(spec: FeatureSpec, saved: TweakConfig): ProbeResult

    /** Read-only preview of `current → target` plus the restart the operation needs. */
    suspend fun planApply(
        spec: FeatureSpec,
        current: TweakConfig,
        target: TweakConfig,
        probe: ProbeResult,
    ): TweakPlan

    /** Executes enable / option update. Partial writes must be rolled back inside the handler. */
    suspend fun apply(spec: FeatureSpec, target: TweakConfig, plan: TweakPlan): OperationResult

    suspend fun verifyApplied(spec: FeatureSpec, target: TweakConfig): VerifyResult

    suspend fun planRollback(spec: FeatureSpec, current: TweakConfig, probe: ProbeResult): TweakPlan

    suspend fun rollback(spec: FeatureSpec, target: TweakConfig, plan: TweakPlan): OperationResult

    suspend fun verifyRollback(spec: FeatureSpec): VerifyResult
}
