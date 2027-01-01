package com.kolla.tweaks.core

import com.kolla.tweaks.core.model.EngineState
import com.kolla.tweaks.core.model.HealthCheck
import com.kolla.tweaks.core.model.ImportPreview
import com.kolla.tweaks.core.model.OperationResult
import com.kolla.tweaks.core.model.RestorePoint
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import kotlinx.coroutines.flow.StateFlow

/**
 * The single entry point the UI uses for every tweak, rollback, backup and system action.
 * Implemented by `core/DefaultKollaEngine.kt`. All methods are safe to call from coroutines on
 * any dispatcher; long work runs on IO. Methods never throw: failures come back as
 * `OperationResult(ok = false, …)` and are recorded in the journal.
 */
interface KollaEngine {
    val state: StateFlow<EngineState>

    /** Re-probes root, device, Vector and every feature; also mirrors local prefs to Vector. */
    suspend fun refresh()

    /**
     * Turns a feature on (enabled = true) or off (enabled = false).
     * - on: create restore point if needed → plan → apply → verify; on failure roll back and
     *   report an error state with `rollbackFailed` when rollback did not succeed.
     * - off: same as [rollback] with the saved options.
     * [options] overrides the saved options when the user applied a draft together with the switch.
     */
    suspend fun setEnabled(featureId: String, enabled: Boolean, options: TweakConfig? = null): OperationResult

    /** Applies a new option draft to an enabled (or disabled) feature, keeping the switch state. */
    suspend fun applyOptions(featureId: String, options: TweakConfig): OperationResult

    /** Disables the feature and restores runtime state. Keeps saved options for re-enabling. */
    suspend fun rollback(featureId: String): OperationResult

    /** Global "Отключить все твики": rolls back every enabled/applied feature, records a point. */
    suspend fun disableAll(): OperationResult

    /** Toggles global safe mode (sets `safe_mode` for the module and disables local features). */
    suspend fun setSafeMode(enabled: Boolean): OperationResult

    /** Grants scopes through Vector CLI (union-safe) and enables the module. */
    suspend fun grantScopes(scopes: List<String>): OperationResult

    /** Restarts the host process needed by pending tweaks: System UI or GameCube (via root). */
    suspend fun restartTarget(target: RestartTarget): OperationResult

    /** Soft reboot via `ksud soft-reboot` (keeps temporary root and ro.* properties). */
    suspend fun softReboot(): OperationResult

    /** Full reboot via `svc power reboot` (asks for confirmation in the UI). */
    suspend fun coldReboot(): OperationResult

    /** Hot-reloads the module in running targets through Vector's service. */
    suspend fun hotReload(): OperationResult

    /** Runs DiagnosticsRunner and publishes the result into state.checks. */
    suspend fun runChecks(): List<HealthCheck>

    /** Fetches the module log into state.moduleLog. */
    suspend fun fetchModuleLog()

    /** Manual restore point from the current saved config. */
    suspend fun createRestorePoint(label: String? = null): RestorePoint?

    /** Applies a saved restore point (transactional; rolls back on failure). */
    suspend fun restorePoint(id: String): OperationResult

    suspend fun deleteRestorePoint(id: String)
    suspend fun clearRestorePoints()
    suspend fun setRestorePointLimit(limit: Int)
    suspend fun clearJournal()

    /** Serializes config (+ journal optionally) to JSON. Schema documented in `core/backup/BackupCodec.kt`. */
    fun exportBackup(includeJournal: Boolean): String

    /** Parses + validates a backup and returns a preview; never throws. */
    fun previewImport(json: String): ImportPreview

    /** Transactionally applies a validated preview (creates a pre-restore point first). */
    suspend fun applyImport(preview: ImportPreview): OperationResult
}
