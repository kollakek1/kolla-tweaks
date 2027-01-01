package com.kolla.tweaks.core.model

import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig

/** Result of a user-visible operation; [message] is ready to show in a snackbar/banner. */
data class OperationResult(
    val ok: Boolean,
    val message: String,
    val log: String = "",
)

/** A target process known to Vector (from IXposedService.getRunningTargets, API 102). */
data class VectorTargetInfo(
    val processName: String,
    val pid: Int,
    val uid: Int,
    /** "UP_TO_DATE", "STALE", "RELOADING", "FAILED" (raw HookedTarget state name). */
    val state: String,
    val loadedVersionCode: Long,
) {
    val isUpToDate: Boolean get() = state.equals("UP_TO_DATE", ignoreCase = true)
}

/** Snapshot of the Vector (LSPosed) framework as seen by the manager app. */
data class VectorSnapshot(
    val bound: Boolean = false,
    val frameworkName: String? = null,
    val frameworkVersion: String? = null,
    val apiVersion: Int? = null,
    /** Scope rows reported by IXposedService for com.kolla.tweaks. */
    val serviceScopes: List<String> = emptyList(),
    /** `vector-cli status` succeeded (root CLI is reachable). */
    val cliAvailable: Boolean = false,
    /** Scope rows reported by `vector-cli scope ls com.kolla.tweaks`. */
    val cliScopes: List<String> = emptyList(),
    /** Enabled flag reported by `vector-cli modules ls -e` (null = unknown). */
    val moduleEnabled: Boolean? = null,
    /** Running targets with the module loaded; only available while the service is bound. */
    val targets: List<VectorTargetInfo> = emptyList(),
    val errors: List<String> = emptyList(),
) {
    /** Prefer the live service scope; fall back to CLI reads. */
    val scopes: List<String>
        get() = when {
            serviceScopes.isNotEmpty() -> serviceScopes
            cliScopes.isNotEmpty() -> cliScopes
            else -> emptyList()
        }

    /** True when Vector is installed and reachable (service binder, or root CLI sees the daemon). */
    val reachable: Boolean get() = bound || cliAvailable

    /**
     * Module enabled in Vector. The CLI `modules ls -e` flag is authoritative when known;
     * otherwise a bound service / non-empty scope implies the module is enabled.
     */
    val effectiveEnabled: Boolean?
        get() = when {
            moduleEnabled != null -> moduleEnabled
            bound || serviceScopes.isNotEmpty() -> true
            else -> null
        }

    fun target(processName: String): VectorTargetInfo? =
        targets.firstOrNull { it.processName == processName }

    /** True when a live service confirms the module is loaded in [processName]. */
    fun isLoadedIn(processName: String): Boolean = target(processName)?.isUpToDate == true

    /** True when the service is bound and reports a stale/reloading/failed target. */
    fun targetNeedsRestart(processName: String): Boolean {
        if (!bound) return false
        val t = target(processName) ?: return true
        return !t.isUpToDate
    }
}

/** Device + prerequisites snapshot shown in System Pulse, System screen and Root tools. */
data class SystemState(
    val checking: Boolean = true,
    val rootActive: Boolean = false,
    val deviceModel: String = "",
    val deviceName: String = "",
    val osVersion: String = "",
    val buildId: String = "",
    val buildSupported: Boolean = true,
    val vector: VectorSnapshot = VectorSnapshot(),
    val safeMode: Boolean = false,
    val checkedAt: Long? = null,
    val errors: List<String> = emptyList(),
) {
    /** Root on this device is always temporary (temporary KernelSU LKM until reboot). */
    val rootTemporary: Boolean get() = rootActive

    val vectorMissing: Boolean get() = !vector.reachable
    val moduleDisabled: Boolean get() = vector.effectiveEnabled == false

    fun scopesMissing(required: List<String>): List<String> =
        required.filter { it !in vector.scopes }
}

/** What the user can do about an unavailable feature. */
enum class UnavailableAction { GRANT_ROOT, OPEN_VECTOR, GRANT_SCOPES, NONE }

/** Per-feature UI/runtime state maintained by the engine. */
data class FeatureState(
    val id: String,
    /** Saved intent (switch position): local preference `feature_<id>_enabled`. */
    val enabled: Boolean = false,
    /** Runtime state verified by probe: actually active on the device right now. */
    val applied: Boolean = false,
    /** Saved option values (resolved against the catalog defaults). */
    val options: TweakConfig = TweakConfig.EMPTY,
    /** Non-null when the saved change is written but the target process must restart. */
    val pendingRestart: RestartTarget? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val rollbackFailed: Boolean = false,
    /** Non-null when the feature cannot be enabled right now (reason is user-facing). */
    val unavailable: String? = null,
    val unavailableAction: UnavailableAction = UnavailableAction.NONE,
    /** Notice about state that outlives a rollback (e.g. the AOD read-only prop until cold boot). */
    val residual: String? = null,
    val verifiedAt: Long? = null,
    /** Technical baseline/applied values for the "Технические детали" block: label to value. */
    val detail: List<Pair<String, String>> = emptyList(),
    /** Short hash/id of the last apply transaction (shown in technical details). */
    val lastTxId: String? = null,
) {
    val isAvailable: Boolean get() = unavailable == null
}

enum class JournalKind { APPLY, OPTIONS, ROLLBACK, RESTART, SAFE_MODE, IMPORT, SYSTEM }

data class JournalEntry(
    val id: String,
    val timestamp: Long,
    val kind: JournalKind,
    val featureId: String? = null,
    val title: String,
    val detail: String = "",
    val success: Boolean = true,
)

/** Saved enable flag + options of one feature. */
data class SavedFeatureConfig(
    val enabled: Boolean = false,
    val options: TweakConfig = TweakConfig.EMPTY,
)

/** Auto/manual point created before applying changes; restoring it rolls features back/forward. */
data class RestorePoint(
    val id: String,
    val timestamp: Long,
    val reason: String,
    val auto: Boolean,
    val safeMode: Boolean,
    val features: Map<String, SavedFeatureConfig>,
)

data class ImportChange(
    val featureId: String,
    val title: String,
    val from: String,
    val to: String,
)

data class ImportPreview(
    val valid: Boolean,
    val error: String? = null,
    val createdAt: Long? = null,
    val schema: Int? = null,
    val savedAtVersion: String? = null,
    val safeMode: Boolean? = null,
    val current: Map<String, SavedFeatureConfig> = emptyMap(),
    val imported: Map<String, SavedFeatureConfig> = emptyMap(),
    val changes: List<ImportChange> = emptyList(),
    val warnings: List<String> = emptyList(),
    val journalIncluded: Boolean = false,
    /** Raw JSON that produced this preview; passed back to applyImport. */
    val raw: String = "",
)

enum class CheckStatus { PASS, WARN, FAIL, RUNNING }

data class HealthCheck(
    val id: String,
    val title: String,
    val status: CheckStatus,
    val summary: String,
    val guidance: String? = null,
    val detail: String? = null,
)

/** A blocking long-running operation shown in the global overlay. */
data class GlobalOperation(
    val title: String,
    val detail: String = "",
    val kind: Kind = Kind.GENERIC,
) {
    enum class Kind { GENERIC, RESTART, SOFT_REBOOT }
}

/** Complete immutable state observed by the UI. */
data class EngineState(
    val initialized: Boolean = false,
    val refreshing: Boolean = false,
    val system: SystemState = SystemState(),
    val features: Map<String, FeatureState> = emptyMap(),
    val journal: List<JournalEntry> = emptyList(),
    val restorePoints: List<RestorePoint> = emptyList(),
    val restorePointLimit: Int = 10,
    val checks: List<HealthCheck> = emptyList(),
    val checksRunning: Boolean = false,
    val globalOperation: GlobalOperation? = null,
    val moduleLog: String = "",
    val moduleLogFetchedAt: Long? = null,
    /** Incremented after every successful refresh so the UI can show "Проверено сейчас". */
    val refreshCount: Long = 0,
) {
    val safeMode: Boolean get() = system.safeMode
    val pendingRestarts: List<FeatureState> get() = features.values.filter { it.pendingRestart != null }
    val errors: List<FeatureState> get() = features.values.filter { it.error != null || it.rollbackFailed }
    val activeCount: Int get() = features.values.count { it.enabled }
}
