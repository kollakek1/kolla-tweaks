package com.kolla.tweaks.core

import android.content.Context
import android.os.Build
import com.kolla.tweaks.core.backup.BackupCodec
import com.kolla.tweaks.core.handlers.FullscreenAodHandler
import com.kolla.tweaks.core.handlers.VectorFeatureHandler
import com.kolla.tweaks.core.model.EngineState
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.GlobalOperation
import com.kolla.tweaks.core.model.HealthCheck
import com.kolla.tweaks.core.model.ImportPreview
import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.JournalKind
import com.kolla.tweaks.core.model.OperationResult
import com.kolla.tweaks.core.model.RestorePoint
import com.kolla.tweaks.core.model.SavedFeatureConfig
import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.core.model.UnavailableAction
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.core.store.JournalCodec
import com.kolla.tweaks.core.store.MetaStore
import com.kolla.tweaks.core.store.OptionValues
import com.kolla.tweaks.core.store.RestorePointMerge
import com.kolla.tweaks.core.vector.VectorRepository
import com.kolla.tweaks.data.SettingsStore
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.FeaturePrefs
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Default [KollaEngine]: orchestrates root + Vector tweaks, verification, automatic rollback,
 * restore points, safe mode, journal, backup export/import and system actions.
 *
 * Concurrency model:
 *  - every mutating public operation acquires [mutationMutex] with `tryLock`; if another mutation
 *    is running it returns `OperationResult(false, "Другая операция уже выполняется. Дождитесь
 *    завершения.")` immediately (no queued surprise restarts);
 *  - [refresh] may run concurrently, probes without holding the mutation lock and publishes its
 *    result through [stateMutex] only if no mutation changed the configuration while it probed
 *    (epoch check + wait for the mutation barrier), so a stale refresh never overwrites a fresh
 *    mutation result;
 *  - all long work (root shell, Vector refresh, diagnostics, prefs I/O) runs on
 *    [Dispatchers.IO];
 *  - public methods never throw (cancellation excepted); failures come back as
 *    [OperationResult] and are journaled.
 *
 * Saved config lives in local `kolla_settings` via [SettingsStore] and is mirrored to the Vector
 * remote group. Handlers own runtime state; the engine writes prefs, calls the handler, verifies
 * and reverts + rolls back on failure.
 */
class DefaultKollaEngine(
    private val context: Context,
    private val root: RootShell,
    private val vector: VectorRepository,
    private val diagnostics: DiagnosticsRunner,
) : KollaEngine {

    private val meta = MetaStore(context)

    private val _state = MutableStateFlow(
        runCatching {
            EngineState(
                journal = meta.journal(),
                restorePoints = meta.restorePoints(),
                restorePointLimit = meta.restoreLimit(),
            )
        }.getOrDefault(EngineState()),
    )
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val mutationMutex = Mutex()
    private val stateMutex = Mutex()
    private val configEpoch = AtomicLong(0)

    private val aodHandler = FullscreenAodHandler(root, meta)
    private val handlers: Map<String, TweakHandler> = buildMap {
        put(FeatureIds.FULLSCREEN_AOD, aodHandler)
        for (spec in KollaCatalog.features) {
            if (spec.requiresVector) put(spec.id, VectorFeatureHandler(context, vector, meta, spec.id))
        }
    }

    // ====================================================================== refresh

    override suspend fun refresh() {
        doRefresh(waitForMutations = true)
    }

    /** Refresh invoked from inside a mutation (mutationMutex already held). */
    private suspend fun refreshWhileMutating() {
        doRefresh(waitForMutations = false)
    }

    private suspend fun doRefresh(waitForMutations: Boolean) {
        try {
            if (waitForMutations) {
                _state.update { it.copy(refreshing = true, system = it.system.copy(checking = true)) }
            }
            var attempt = 0
            while (true) {
                val startEpoch = configEpoch.get()
                val data = withContext(Dispatchers.IO) { collectRefreshData() }
                var committed = false
                stateMutex.withLock {
                    if (configEpoch.get() == startEpoch) {
                        publishRefresh(data)
                        committed = true
                    }
                }
                if (committed) return
                attempt++
                if (waitForMutations) {
                    if (attempt <= 4) {
                        // Wait for the in-flight mutation to finish, then probe again.
                        mutationMutex.withLock { /* barrier */ }
                        delay(25)
                    } else {
                        stateMutex.withLock { publishRefresh(data) }
                        return
                    }
                } else {
                    // We are inside the mutation ourselves; only an external refresh can race.
                    if (attempt >= 2) {
                        stateMutex.withLock { publishRefresh(data) }
                        return
                    }
                }
            }
        } catch (e: CancellationException) {
            _state.update {
                it.copy(
                    refreshing = false,
                    system = it.system.copy(checking = false),
                )
            }
            throw e
        } catch (t: Throwable) {
            _state.update {
                it.copy(
                    refreshing = false,
                    initialized = true,
                    system = it.system.copy(
                        checking = false,
                        checkedAt = System.currentTimeMillis(),
                        errors = (it.system.errors + "Ошибка обновления: ${t.message ?: t.javaClass.simpleName}").distinct().takeLast(6),
                    ),
                )
            }
        }
    }

    private data class RefreshData(
        val system: SystemState,
        val features: Map<String, FeatureState>,
        val journal: List<JournalEntry>,
        val restorePoints: List<RestorePoint>,
        val restorePointLimit: Int,
    )

    private suspend fun collectRefreshData(): RefreshData {
        val errors = ArrayList<String>()

        val rootActive = try {
            root.isRootActive()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            errors += "Root: ${t.message ?: t.javaClass.simpleName}"
            false
        }

        val model = Build.MODEL ?: ""
        val buildId = Build.DISPLAY ?: ""
        val osVersion = readOsVersion(errors)

        refreshVectorSafe()
        val service = vector.service
        if (service != null) {
            try {
                SettingsStore.syncLocalToRemote(context, service)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                errors += "Синхронизация настроек с Vector: ${t.message ?: t.javaClass.simpleName}"
            }
        }
        val snap = vector.snapshot.value
        errors += snap.errors

        val safeMode = runCatching { SettingsStore.isSafeMode(context) }.getOrDefault(false)
        val now = System.currentTimeMillis()
        val system = SystemState(
            checking = false,
            rootActive = rootActive,
            deviceModel = model,
            deviceName = model,
            osVersion = osVersion,
            buildId = buildId,
            buildSupported = isBuildSupported(model, buildId),
            vector = snap,
            safeMode = safeMode,
            checkedAt = now,
            errors = emptyList(),
        )

        val features = LinkedHashMap<String, FeatureState>()
        for (spec in KollaCatalog.features) {
            features[spec.id] = buildFeatureState(spec, system, snap, rootActive, now, errors)
        }

        return RefreshData(
            system = system.copy(errors = errors.distinct()),
            features = features,
            journal = meta.journal(),
            restorePoints = meta.restorePoints(),
            restorePointLimit = meta.restoreLimit(),
        )
    }

    private suspend fun readOsVersion(errors: MutableList<String>): String {
        val script = """
            echo "name=${'$'}(getprop ro.vivo.os.name 2>/dev/null)"
            echo "ver=${'$'}(getprop ro.vivo.os.version 2>/dev/null)"
        """.trimIndent()
        return try {
            val r = root.run(script, timeoutSec = 6)
            val lines = r.output.lineSequence().map { it.trim() }.toList()
            val name = lines.firstOrNull { it.startsWith("name=") }?.substringAfter('=')?.trim().orEmpty()
            val ver = lines.firstOrNull { it.startsWith("ver=") }?.substringAfter('=')?.trim().orEmpty()
            when {
                name.isNotEmpty() && ver.isNotEmpty() ->
                    if (name.contains(ver, ignoreCase = true)) name else "$name $ver"
                name.isNotEmpty() -> name
                ver.isNotEmpty() -> ver
                else -> DEFAULT_OS
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            errors += "getprop: ${t.message ?: t.javaClass.simpleName}"
            DEFAULT_OS
        }
    }

    private fun isBuildSupported(model: String, buildId: String): Boolean =
        buildId.startsWith(SUPPORTED_BUILD_PREFIX) ||
            model.contains("PD2425", ignoreCase = true) ||
            model.contains("V2425A", ignoreCase = true)

    private suspend fun buildFeatureState(
        spec: FeatureSpec,
        system: SystemState,
        snap: VectorSnapshot,
        rootActive: Boolean,
        now: Long,
        errors: MutableList<String>,
    ): FeatureState {
        val enabled = SettingsStore.isEnabled(context, spec.id)
        val options = SettingsStore.readConfig(context, spec)
        val (reason, action) = availabilityFor(spec, rootActive, snap)
        val handler = handlers[spec.id]
        if (handler == null) {
            errors += "Нет обработчика для «${spec.title}»"
            return FeatureState(
                id = spec.id,
                enabled = enabled,
                options = options,
                unavailable = NO_HANDLER_MESSAGE,
                unavailableAction = UnavailableAction.NONE,
            )
        }
        val probe = try {
            handler.probe(spec, options)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            errors += "Проверка «${spec.title}»: ${t.message ?: t.javaClass.simpleName}"
            ProbeResult(error = t.message ?: t.javaClass.simpleName)
        }
        val runtime = mergeRuntime(spec, probe, enabled, reason, snap, now)
        var detail = runtime.detail
        if (detail.isEmpty()) detail = probe.detail
        if (detail.isEmpty() && probe.error != null) detail = listOf("Ошибка проверки" to probe.error)
        return FeatureState(
            id = spec.id,
            enabled = enabled,
            applied = enabled && reason == null && runtime.applied,
            options = options,
            pendingRestart = if (enabled) runtime.pending else null,
            busy = false,
            error = null,
            rollbackFailed = false,
            unavailable = reason,
            unavailableAction = action,
            residual = if (!enabled) (runtime.residual ?: probe.residual) else null,
            verifiedAt = runtime.verifiedAt,
            detail = detail,
            lastTxId = null,
        )
    }

    private data class RuntimeState(
        val applied: Boolean,
        val pending: RestartTarget?,
        val residual: String?,
        val verifiedAt: Long?,
        val detail: List<Pair<String, String>>,
    )

    /**
     * Merges handler runtime facts with saved intent and persisted meta markers
     * (`pending_restart_<id>`, `verified_at_<id>`), persisting state transitions.
     */
    private fun mergeRuntime(
        spec: FeatureSpec,
        probe: ProbeResult,
        enabled: Boolean,
        availabilityReason: String?,
        snap: VectorSnapshot,
        now: Long,
    ): RuntimeState {
        val id = spec.id
        return if (spec.requiresVector) {
            when {
                !enabled -> {
                    if (meta.pendingRestart(id) != null) meta.setPendingRestart(id, null)
                    RuntimeState(false, null, null, meta.verifiedAt(id), probe.detail)
                }
                availabilityReason != null -> {
                    // Prerequisites missing: runtime cannot be observed; keep persisted meta as is.
                    RuntimeState(false, null, null, meta.verifiedAt(id), probe.detail)
                }
                spec.restart == RestartTarget.NONE -> {
                    if (probe.applied) {
                        val persisted = meta.verifiedAt(id)
                        val verified = if (persisted == null) {
                            meta.setVerifiedAt(id, now)
                            now
                        } else persisted
                        if (meta.pendingRestart(id) != null) meta.setPendingRestart(id, null)
                        RuntimeState(true, null, null, verified, probe.detail)
                    } else {
                        RuntimeState(false, null, null, meta.verifiedAt(id), probe.detail)
                    }
                }
                snap.bound -> {
                    val process = VectorFeatureHandler.targetProcess(spec)
                    if (snap.isLoadedIn(process)) {
                        val persistedPending = meta.pendingRestart(id)
                        val persistedVerified = meta.verifiedAt(id)
                        val verified = if (persistedVerified == null || persistedPending != null) {
                            meta.setPendingRestart(id, null)
                            meta.setVerifiedAt(id, now)
                            now
                        } else persistedVerified
                        RuntimeState(true, null, null, verified, probe.detail)
                    } else {
                        if (meta.pendingRestart(id) != spec.restart) meta.setPendingRestart(id, spec.restart)
                        RuntimeState(false, spec.restart, null, meta.verifiedAt(id), probe.detail)
                    }
                }
                else -> {
                    // CLI fallback: the target cannot be observed; use persisted pending/ack markers.
                    val persistedPending = meta.pendingRestart(id)
                    val persistedVerified = meta.verifiedAt(id)
                    when {
                        persistedPending != null ->
                            RuntimeState(false, persistedPending, null, persistedVerified, probe.detail)
                        persistedVerified != null ->
                            RuntimeState(true, null, null, persistedVerified, probe.detail)
                        else -> {
                            meta.setPendingRestart(id, spec.restart)
                            RuntimeState(false, spec.restart, null, null, probe.detail)
                        }
                    }
                }
            }
        } else {
            // Root Fullscreen AOD
            val persistedPending = meta.pendingRestart(id)
            val persistedVerified = meta.verifiedAt(id)
            when {
                !enabled -> {
                    if (persistedPending != null || meta.pendingSsPid(id) != null) {
                        meta.setPendingRestart(id, null)
                        meta.setPendingSsPid(id, null)
                    }
                    RuntimeState(false, null, probe.residual, persistedVerified, probe.detail)
                }
                probe.applied -> {
                    val verified = if (persistedVerified == null || persistedPending != null) {
                        meta.setPendingRestart(id, null)
                        meta.setPendingSsPid(id, null)
                        meta.setVerifiedAt(id, now)
                        now
                    } else persistedVerified
                    RuntimeState(true, null, null, verified, probe.detail)
                }
                probe.pendingRestart != null -> {
                    if (persistedPending != probe.pendingRestart) meta.setPendingRestart(id, probe.pendingRestart)
                    RuntimeState(false, probe.pendingRestart, null, persistedVerified, probe.detail)
                }
                else -> {
                    if (persistedPending != null) {
                        meta.setPendingRestart(id, null)
                        meta.setPendingSsPid(id, null)
                    }
                    RuntimeState(false, null, null, persistedVerified, probe.detail)
                }
            }
        }
    }

    private fun publishRefresh(data: RefreshData) {
        _state.update { cur ->
            val merged = LinkedHashMap<String, FeatureState>()
            for ((id, fresh) in data.features) {
                val prev = cur.features[id]
                merged[id] = if (prev == null) fresh else fresh.copy(
                    busy = prev.busy,
                    error = prev.error,
                    rollbackFailed = prev.rollbackFailed,
                    lastTxId = prev.lastTxId ?: fresh.lastTxId,
                )
            }
            cur.copy(
                initialized = true,
                refreshing = false,
                system = data.system,
                features = merged,
                journal = data.journal,
                restorePoints = data.restorePoints,
                restorePointLimit = data.restorePointLimit,
                refreshCount = cur.refreshCount + 1,
            )
        }
    }

    private fun availabilityFor(
        spec: FeatureSpec,
        rootActive: Boolean,
        snap: VectorSnapshot,
    ): Pair<String?, UnavailableAction> {
        if (spec.requiresRoot && !rootActive) {
            return ROOT_REASON to UnavailableAction.GRANT_ROOT
        }
        if (spec.requiresVector) {
            val reason = VectorFeatureHandler.unavailableReason(spec, snap)
            if (reason != null) {
                val action = if (!snap.reachable || !snap.bound || snap.effectiveEnabled == false) {
                    UnavailableAction.OPEN_VECTOR
                } else {
                    UnavailableAction.GRANT_SCOPES
                }
                return reason to action
            }
        }
        return null to UnavailableAction.NONE
    }

    private suspend fun freshAvailability(spec: FeatureSpec): Pair<String?, UnavailableAction> {
        val snap = vector.snapshot.value
        val rootActive = if (spec.requiresRoot) {
            try {
                root.isRootActive()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.value.system.rootActive
            }
        } else {
            _state.value.system.rootActive
        }
        return availabilityFor(spec, rootActive, snap)
    }

    // ====================================================================== setEnabled / applyOptions

    override suspend fun setEnabled(featureId: String, enabled: Boolean, options: TweakConfig?): OperationResult {
        if (!enabled) return rollback(featureId)
        val spec = KollaCatalog.feature(featureId) ?: return unknownFeature(featureId)
        return withOperation {
            if (isSafeModeNow()) return@withOperation OperationResult(false, SAFE_MODE_BLOCK)
            val handler = handlers[featureId] ?: return@withOperation OperationResult(false, NO_HANDLER_MESSAGE)
            val (reason, _) = freshAvailability(spec)
            if (reason != null) return@withOperation OperationResult(false, reason)

            val prevFeature = _state.value.features[featureId]
            if (prevFeature?.rollbackFailed == true) {
                return@withOperation OperationResult(false, ROLLBACK_FAILED_BLOCK)
            }
            val prevEnabled = SettingsStore.isEnabled(context, featureId)
            val prevOptions = SettingsStore.readConfig(context, spec)
            val targetOptions = if (options != null) OptionValues.resolve(spec, options) else prevOptions

            val alreadyActive = prevEnabled && prevFeature?.error == null &&
                (prevFeature?.applied == true || prevFeature?.pendingRestart != null) &&
                prevOptions == targetOptions
            if (alreadyActive) {
                val pending = prevFeature?.pendingRestart
                return@withOperation OperationResult(
                    true,
                    if (pending != null) "Изменения уже записаны. Требуется: ${pending.label}." else "Твик уже включён.",
                )
            }

            createRestorePointInternal("Перед применением «${spec.title}»", auto = true)
                ?: return@withOperation OperationResult(false, RESTORE_POINT_FAILED_MESSAGE)

            val txId = newTxId()
            val probe = probeSafe(handler, spec, prevOptions)
            val plan = planApplySafe(handler, spec, prevOptions, targetOptions, probe)
            setBusy(featureId, true)

            try {
                SettingsStore.writeValues(context, vector.service, featureValues(spec, true, targetOptions))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }

            val applyResult = applySafe(handler, spec, targetOptions, plan)
            if (!applyResult.ok) {
                return@withOperation failApplyLocked(
                    spec = spec,
                    handler = handler,
                    prevEnabled = prevEnabled,
                    prevOptions = prevOptions,
                    txId = txId,
                    failureDetail = applyResult.message,
                    output = applyResult.log,
                )
            }
            val verify = verifyAppliedSafe(handler, spec, targetOptions)
            if (!verify.ok) {
                return@withOperation failApplyLocked(
                    spec = spec,
                    handler = handler,
                    prevEnabled = prevEnabled,
                    prevOptions = prevOptions,
                    txId = txId,
                    failureDetail = verify.message.ifBlank { "Проверка не пройдена." },
                    output = applyResult.log + "\n" + verify.detail.joinToString { "${it.first}=${it.second}" },
                )
            }

            val pending = verify.pendingRestart
            val now = System.currentTimeMillis()
            if (pending != null) {
                meta.setPendingRestart(featureId, pending)
            } else {
                meta.setPendingRestart(featureId, null)
                meta.setPendingSsPid(featureId, null)
                meta.setVerifiedAt(featureId, now)
            }
            patchFeature(featureId) { f ->
                f.copy(
                    enabled = true,
                    applied = pending == null,
                    options = targetOptions,
                    pendingRestart = pending,
                    busy = false,
                    error = null,
                    rollbackFailed = false,
                    residual = null,
                    verifiedAt = if (pending == null) now else meta.verifiedAt(featureId),
                    detail = verify.detail.ifEmpty { probe.detail },
                    lastTxId = txId,
                    unavailable = null,
                    unavailableAction = UnavailableAction.NONE,
                )
            }

            val journalDetail = buildString {
                if (pending != null) {
                    append("Изменения записаны. Требуется: ${pending.label}.")
                    if (plan.restart == RestartTarget.SOFT_REBOOT || pending == RestartTarget.SOFT_REBOOT) {
                        append(" Запущена мягкая перезагрузка (~20–40 с); Root и Vector сохраняются.")
                    }
                } else {
                    append("Проверено: твик активен.")
                }
                if (verify.message.isNotBlank()) append(" ").append(verify.message)
            }
            journal(JournalKind.APPLY, featureId, spec.title, journalDetail, success = true)

            if (pending != null) {
                val message = when {
                    plan.restart == RestartTarget.SOFT_REBOOT || pending == RestartTarget.SOFT_REBOOT ->
                        applyResult.message.ifBlank {
                            "Изменения записаны. Android мягко перезагрузится (~20–40 секунд). Root и Vector сохранятся."
                        }
                    else -> "Изменения записаны. Нужен перезапуск: ${pending.label}."
                }
                // No extra live probe for pending features (AOD would block while rebooting).
                return@withOperation OperationResult(
                    true,
                    message,
                    listOf(applyResult.log, verify.message).filter { it.isNotBlank() }.joinToString("\n"),
                )
            }

            patchFeature(featureId) { it.copy(busy = false) }
            refreshFeatureLocked(spec)
            patchFeature(featureId) { f ->
                f.copy(busy = false, error = null, rollbackFailed = false, lastTxId = txId)
            }
            OperationResult(true, "Включено: «${spec.title}»", applyResult.log)
        }
    }

    /**
     * Failure path of an apply: reverts saved prefs to the previous config, asks the handler to
     * roll back, verifies the rollback and records error state + journal.
     */
    private suspend fun failApplyLocked(
        spec: FeatureSpec,
        handler: TweakHandler,
        prevEnabled: Boolean,
        prevOptions: TweakConfig,
        txId: String,
        failureDetail: String,
        output: String,
    ): OperationResult {
        try {
            SettingsStore.writeValues(context, vector.service, featureValues(spec, prevEnabled, prevOptions))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        val probe = probeSafe(handler, spec, prevOptions)
        val rbPlan = planRollbackSafe(handler, spec, prevOptions, probe)
        val rbRes = rollbackSafe(handler, spec, prevOptions, rbPlan)
        val rbVerify = if (rbRes.ok) verifyRollbackSafe(handler, spec) else VerifyResult(false, message = rbRes.message)
        val detailText = failureDetail.trim()

        if (rbRes.ok && rbVerify.ok) {
            meta.setPendingRestart(spec.id, null)
            meta.setPendingSsPid(spec.id, null)
            if (!prevEnabled) meta.setVerifiedAt(spec.id, null)
            val errorText = listOf(ERR_APPLY_PREFIX, detailText).filter { it.isNotBlank() }.joinToString(" ")
            patchFeature(spec.id) { f ->
                f.copy(
                    enabled = prevEnabled,
                    applied = false,
                    options = prevOptions,
                    pendingRestart = null,
                    busy = false,
                    error = errorText,
                    rollbackFailed = false,
                    lastTxId = txId,
                )
            }
            refreshFeatureLocked(spec)
            patchFeature(spec.id) { f ->
                f.copy(
                    enabled = prevEnabled,
                    applied = false,
                    options = prevOptions,
                    pendingRestart = null,
                    busy = false,
                    error = errorText,
                    rollbackFailed = false,
                    lastTxId = txId,
                )
            }
            journal(JournalKind.APPLY, spec.id, spec.title, "Ошибка применения: $detailText".trim(), success = false)
            journal(
                JournalKind.ROLLBACK,
                spec.id,
                spec.title,
                "Автоматический откат после ошибки применения выполнен и проверен. ${rbVerify.message}".trim(),
                success = true,
            )
            return OperationResult(false, errorText, output)
        }

        val rbDetail = listOf(rbRes.message, rbVerify.message).filter { it.isNotBlank() }.joinToString("; ")
        patchFeature(spec.id) { f ->
            f.copy(
                enabled = prevEnabled,
                applied = false,
                options = prevOptions,
                pendingRestart = null,
                busy = false,
                error = ERR_ROLLBACK,
                rollbackFailed = true,
                lastTxId = txId,
            )
        }
        refreshFeatureLocked(spec)
        patchFeature(spec.id) { f ->
            f.copy(
                enabled = prevEnabled,
                options = prevOptions,
                busy = false,
                error = ERR_ROLLBACK,
                rollbackFailed = true,
                lastTxId = txId,
            )
        }
        journal(JournalKind.APPLY, spec.id, spec.title, "Ошибка применения: $detailText".trim(), success = false)
        journal(
            JournalKind.ROLLBACK,
            spec.id,
            spec.title,
            "Автоматический откат не выполнен: $rbDetail".trim(),
            success = false,
        )
        return OperationResult(false, ERR_ROLLBACK, listOf(output, rbDetail).filter { it.isNotBlank() }.joinToString("\n"))
    }

    override suspend fun applyOptions(featureId: String, options: TweakConfig): OperationResult {
        val spec = KollaCatalog.feature(featureId) ?: return unknownFeature(featureId)
        return withOperation {
            if (isSafeModeNow()) return@withOperation OperationResult(false, SAFE_MODE_BLOCK)
            val handler = handlers[featureId] ?: return@withOperation OperationResult(false, NO_HANDLER_MESSAGE)
            val prevEnabled = SettingsStore.isEnabled(context, featureId)
            val prevOptions = SettingsStore.readConfig(context, spec)
            val targetOptions = OptionValues.resolve(spec, options)
            val prevFeature = _state.value.features[featureId]
            if (prevEnabled && prevFeature?.rollbackFailed == true) {
                return@withOperation OperationResult(false, ROLLBACK_FAILED_BLOCK)
            }
            if (targetOptions == prevOptions) return@withOperation OperationResult(true, "Изменений нет.")
            if (prevEnabled) {
                val (reason, _) = freshAvailability(spec)
                if (reason != null) return@withOperation OperationResult(false, reason)
            }

            val diffText = describeOptionDiff(spec, prevOptions, targetOptions)

            if (!prevEnabled) {
                // Disabled feature: just save the options (local + remote mirror).
                try {
                    SettingsStore.writeValues(context, vector.service, OptionValues.prefValues(spec, targetOptions))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
                patchFeature(featureId) { it.copy(enabled = false, options = targetOptions) }
                journal(JournalKind.OPTIONS, featureId, spec.title, "Настройки сохранены: $diffText", success = true)
                return@withOperation OperationResult(true, "Настройки сохранены.")
            }

            createRestorePointInternal("Перед изменением настроек «${spec.title}»", auto = true)
                ?: return@withOperation OperationResult(false, RESTORE_POINT_FAILED_MESSAGE)

            val txId = newTxId()
            val probe = probeSafe(handler, spec, prevOptions)
            val plan = planApplySafe(handler, spec, prevOptions, targetOptions, probe)
            setBusy(featureId, true)
            try {
                SettingsStore.writeValues(context, vector.service, featureValues(spec, true, targetOptions))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }

            val applyResult = applySafe(handler, spec, targetOptions, plan)
            var failure: String? = null
            var verify = VerifyResult(ok = false)
            if (!applyResult.ok) {
                failure = applyResult.message.ifBlank { "Не удалось применить настройки." }
            } else {
                verify = verifyAppliedSafe(handler, spec, targetOptions)
                if (!verify.ok) failure = verify.message.ifBlank { "Проверка не пройдена." }
            }

            if (failure != null) {
                // Revert the options only; never toggle the enabled flag here.
                val reverted = try {
                    SettingsStore.writeValues(context, vector.service, featureValues(spec, prevEnabled, prevOptions))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    false
                }
                val revertFailed = vector.service != null && !reverted
                val errorText = listOf(ERR_APPLY_PREFIX, failure).filter { it.isNotBlank() }.joinToString(" ")
                patchFeature(featureId) { f ->
                    f.copy(
                        options = prevOptions,
                        busy = false,
                        error = if (revertFailed) ERR_ROLLBACK else errorText,
                        rollbackFailed = revertFailed,
                        lastTxId = txId,
                    )
                }
                journal(
                    JournalKind.OPTIONS,
                    featureId,
                    spec.title,
                    "Ошибка изменения настроек: $failure" + if (revertFailed) ". Откат настроек не подтверждён." else "",
                    success = false,
                )
                return@withOperation OperationResult(false, if (revertFailed) ERR_ROLLBACK else errorText, applyResult.log)
            }

            val pending = verify.pendingRestart
            val now = System.currentTimeMillis()
            if (pending != null) {
                meta.setPendingRestart(featureId, pending)
            } else {
                meta.setPendingRestart(featureId, null)
                meta.setPendingSsPid(featureId, null)
                meta.setVerifiedAt(featureId, now)
            }
            patchFeature(featureId) { f ->
                f.copy(
                    enabled = true,
                    options = targetOptions,
                    applied = pending == null,
                    pendingRestart = pending,
                    busy = false,
                    error = null,
                    rollbackFailed = false,
                    verifiedAt = if (pending == null) now else meta.verifiedAt(featureId),
                    detail = verify.detail.ifEmpty { probe.detail },
                    lastTxId = txId,
                )
            }
            journal(
                JournalKind.OPTIONS,
                featureId,
                spec.title,
                "Настройки обновлены и проверены: $diffText" + if (pending != null) ". Требуется: ${pending.label}." else "",
                success = true,
            )
            if (pending == null) {
                refreshFeatureLocked(spec)
            }
            patchFeature(featureId) { f ->
                f.copy(
                    busy = false,
                    error = null,
                    rollbackFailed = false,
                    lastTxId = txId,
                    applied = if (pending == null) true else false,
                    pendingRestart = pending,
                    options = targetOptions,
                )
            }
            OperationResult(
                true,
                if (pending != null) "Настройки сохранены. Требуется перезапуск: ${pending.label}." else "Настройки применены.",
                applyResult.log,
            )
        }
    }

    // ====================================================================== rollback

    override suspend fun rollback(featureId: String): OperationResult {
        if (KollaCatalog.feature(featureId) == null) return unknownFeature(featureId)
        return withOperation { rollbackInternal(featureId, createPoint = true) }
    }

    /**
     * Shared rollback logic (public rollback, disableAll, safe mode). Safe mode never blocks it.
     * Keeps saved options; clears saved enabled flag on success; on failure restores the previous
     * enabled flag so the switch stays on and sets `rollbackFailed = true`.
     */
    private suspend fun rollbackInternal(featureId: String, createPoint: Boolean): OperationResult {
        val spec = KollaCatalog.feature(featureId) ?: return unknownFeature(featureId)
        val handler = handlers[featureId] ?: return OperationResult(false, NO_HANDLER_MESSAGE)
        val prevEnabled = SettingsStore.isEnabled(context, featureId)
        val prevOptions = SettingsStore.readConfig(context, spec)
        val prevMetaPending = meta.pendingRestart(featureId)
        val prevMetaVerified = meta.verifiedAt(featureId)
        val prevFeature = _state.value.features[featureId]

        if (createPoint) {
            createRestorePointInternal("Перед откатом «${spec.title}»", auto = true)
                ?: return OperationResult(false, RESTORE_POINT_FAILED_MESSAGE)
        }

        val txId = newTxId()
        val probe = probeSafe(handler, spec, prevOptions)
        val needWork = prevEnabled ||
            probe.applied ||
            probe.pendingRestart != null ||
            prevMetaPending != null ||
            prevFeature?.applied == true ||
            prevFeature?.pendingRestart != null ||
            prevFeature?.rollbackFailed == true ||
            prevFeature?.error != null
        if (!needWork) {
            patchFeature(featureId) {
                it.copy(busy = false, error = null, rollbackFailed = false, applied = false, pendingRestart = null)
            }
            return OperationResult(true, "Твик уже выключен.")
        }

        setBusy(featureId, true)
        val plan = planRollbackSafe(handler, spec, prevOptions, probe)
        try {
            SettingsStore.writeValues(context, vector.service, mapOf(FeaturePrefs.key(featureId) to false))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        val rbRes = rollbackSafe(handler, spec, prevOptions, plan)
        val verify = if (rbRes.ok) verifyRollbackSafe(handler, spec) else VerifyResult(false, message = rbRes.message)
        val now = System.currentTimeMillis()

        if (rbRes.ok && verify.ok) {
            meta.setPendingRestart(featureId, null)
            meta.setPendingSsPid(featureId, null)
            meta.setVerifiedAt(featureId, null)
            patchFeature(featureId) { f ->
                f.copy(
                    enabled = false,
                    applied = false,
                    options = prevOptions,
                    pendingRestart = null,
                    busy = false,
                    error = null,
                    rollbackFailed = false,
                    verifiedAt = now,
                    lastTxId = txId,
                )
            }
            refreshFeatureLocked(spec)
            patchFeature(featureId) { f ->
                f.copy(
                    enabled = false,
                    applied = false,
                    options = prevOptions,
                    pendingRestart = null,
                    busy = false,
                    error = null,
                    rollbackFailed = false,
                    verifiedAt = now,
                    lastTxId = txId,
                )
            }
            val residual = _state.value.features[featureId]?.residual
            val detail = listOf(
                "Откат выполнен и проверен.",
                verify.message,
                residual?.let { "Остаточный эффект: $it" } ?: "",
            ).filter { it.isNotBlank() }.joinToString(" ")
            journal(JournalKind.ROLLBACK, featureId, spec.title, detail, success = true)
            val message = if (featureId == FeatureIds.FULLSCREEN_AOD) {
                "Fullscreen AOD выключен."
            } else {
                "Отключено: «${spec.title}»."
            }
            return OperationResult(true, message)
        }

        // Rollback failed: restore the previous enabled flag so the switch stays on.
        if (prevEnabled) {
            try {
                SettingsStore.writeValues(context, vector.service, mapOf(FeaturePrefs.key(featureId) to true))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
        if (prevMetaPending != null) meta.setPendingRestart(featureId, prevMetaPending)
        if (prevMetaVerified != null) meta.setVerifiedAt(featureId, prevMetaVerified)
        val rbDetail = listOf(rbRes.message, verify.message).filter { it.isNotBlank() }.joinToString("; ")
        patchFeature(featureId) { f ->
            f.copy(
                enabled = prevEnabled,
                options = prevOptions,
                pendingRestart = prevMetaPending,
                busy = false,
                error = ERR_ROLLBACK,
                rollbackFailed = true,
                lastTxId = txId,
            )
        }
        refreshFeatureLocked(spec)
        patchFeature(featureId) { f ->
            f.copy(
                enabled = prevEnabled,
                options = prevOptions,
                busy = false,
                error = ERR_ROLLBACK,
                rollbackFailed = true,
                lastTxId = txId,
            )
        }
        journal(JournalKind.ROLLBACK, featureId, spec.title, "Откат не завершён: $rbDetail".trim(), success = false)
        return OperationResult(
            false,
            listOf(ERR_ROLLBACK, rbDetail).filter { it.isNotBlank() }.joinToString(" "),
            rbRes.log,
        )
    }

    private fun rollbackCandidates(): List<String> {
        val features = _state.value.features
        return KollaCatalog.features
            .map { it.id }
            .filter { id ->
                val f = features[id]
                SettingsStore.isEnabled(context, id) ||
                    f?.enabled == true ||
                    f?.applied == true ||
                    f?.pendingRestart != null ||
                    f?.rollbackFailed == true ||
                    meta.pendingRestart(id) != null
            }
            .sortedByDescending { id -> features[id]?.verifiedAt ?: 0L }
    }

    // ====================================================================== disableAll / safe mode

    override suspend fun disableAll(): OperationResult = withOperation {
        setGlobalOperation(GlobalOperation(title = "Отключаем все твики", kind = GlobalOperation.Kind.GENERIC))
        try {
            createRestorePointInternal("Перед отключением всех твиков", auto = true)
                ?: return@withOperation OperationResult(false, RESTORE_POINT_FAILED_MESSAGE)
            val candidates = rollbackCandidates()
            var okCount = 0
            val failures = ArrayList<String>()
            for (id in candidates) {
                setGlobalOperation(
                    GlobalOperation(
                        title = "Отключаем все твики",
                        detail = "Откат ${okCount + failures.size + 1} из ${candidates.size} · ${KollaCatalog.feature(id)?.title ?: id}",
                        kind = GlobalOperation.Kind.GENERIC,
                    ),
                )
                val res = try {
                    rollbackInternal(id, createPoint = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    OperationResult(false, t.message ?: t.javaClass.simpleName)
                }
                if (res.ok) okCount++ else failures += id
            }
            val allOk = failures.isEmpty()
            journal(
                JournalKind.ROLLBACK,
                null,
                "Отключение всех твиков",
                "Отключено: $okCount" + if (!allOk) ", с ошибками: ${failures.size}" else "",
                success = allOk,
            )
            refreshWhileMutating()
            OperationResult(
                ok = allOk,
                message = if (allOk) "Все твики отключены" else "Отключено $okCount, с ошибками ${failures.size}",
                log = failures.joinToString(", "),
            )
        } finally {
            setGlobalOperation(null)
        }
    }

    override suspend fun setSafeMode(enabled: Boolean): OperationResult = withOperation {
        val currently = _state.value.system.safeMode || isSafeModeNow()
        if (enabled) {
            if (currently && _state.value.system.safeMode) {
                return@withOperation OperationResult(true, "Безопасный режим уже включён.")
            }
            createRestorePointInternal("Перед включением безопасного режима", auto = true)
                ?: return@withOperation OperationResult(false, RESTORE_POINT_FAILED_MESSAGE)
            val written = writePrefs(mapOf(FeaturePrefs.SAFE_MODE to true))
            updateStateInternal { it.copy(system = it.system.copy(safeMode = true)) }
            val candidates = rollbackCandidates()
            var okCount = 0
            val failures = ArrayList<String>()
            for (id in candidates) {
                val res = try {
                    rollbackInternal(id, createPoint = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    OperationResult(false, t.message ?: t.javaClass.simpleName)
                }
                if (res.ok) okCount++ else failures += id
            }
            val allOk = failures.isEmpty()
            journal(
                JournalKind.SAFE_MODE,
                null,
                "Безопасный режим включён",
                "Отключено твиков: $okCount" +
                    (if (!allOk) ", с ошибками: ${failures.size}" else "") +
                    (if (!written && vector.service != null) ". Не удалось подтвердить запись safe_mode в Vector." else ""),
                success = true,
            )
            refreshWhileMutating()
            OperationResult(
                true,
                if (allOk) "Безопасный режим включён" else "Безопасный режим включён. Не удалось откатить: ${failures.size}.",
            )
        } else {
            writePrefs(mapOf(FeaturePrefs.SAFE_MODE to false))
            updateStateInternal { it.copy(system = it.system.copy(safeMode = false)) }
            journal(
                JournalKind.SAFE_MODE,
                null,
                "Безопасный режим выключен",
                "Твики остались выключенными.",
                success = true,
            )
            refreshWhileMutating()
            OperationResult(true, "Безопасный режим выключен")
        }
    }

    // ====================================================================== Vector / system actions

    override suspend fun grantScopes(scopes: List<String>): OperationResult = withOperation {
        if (scopes.isEmpty()) return@withOperation OperationResult(false, "Не выбраны scope для выдачи.")
        val res = try {
            vector.grantScopes(scopes)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            OperationResult(false, t.message ?: t.javaClass.simpleName)
        }
        journal(
            JournalKind.SYSTEM,
            null,
            "Выдача scope",
            scopes.joinToString(", ") + if (res.message.isNotBlank()) " · ${res.message}" else "",
            success = res.ok,
        )
        if (res.ok) {
            refreshVectorSafe()
            val snap = vector.snapshot.value
            for (spec in KollaCatalog.features) {
                if (!spec.requiresVector) continue
                if (!SettingsStore.isEnabled(context, spec.id)) continue
                if (spec.requiredScopes.none { it in scopes }) continue
                val process = VectorFeatureHandler.targetProcess(spec)
                val loaded = snap.bound && snap.isLoadedIn(process)
                if (!loaded && spec.restart != RestartTarget.NONE) {
                    meta.setPendingRestart(spec.id, spec.restart)
                }
            }
            refreshWhileMutating()
        }
        res
    }

    override suspend fun restartTarget(target: RestartTarget): OperationResult = withOperation {
        when (target) {
            RestartTarget.NONE -> OperationResult(false, "Не выбран процесс для перезапуска.")
            RestartTarget.SOFT_REBOOT -> softRebootInternal()
            RestartTarget.SYSTEM_UI, RestartTarget.GAMECUBE -> restartProcessLocked(target)
        }
    }

    private suspend fun restartProcessLocked(target: RestartTarget): OperationResult {
        val rootActive = try {
            root.isRootActive()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            false
        }
        if (!rootActive) {
            journal(JournalKind.RESTART, null, restartTitle(target), "Root не активен.", success = false)
            return OperationResult(false, ROOT_REASON)
        }
        val process = if (target == RestartTarget.SYSTEM_UI) {
            VectorFeatureHandler.TARGET_SYSTEM_UI
        } else {
            VectorFeatureHandler.TARGET_GAMECUBE
        }
        val title = if (target == RestartTarget.SYSTEM_UI) "Перезапускаю System UI…" else "Перезапускаю GameCube…"
        setGlobalOperation(
            GlobalOperation(
                title = title,
                detail = "Обычно занимает несколько секунд.",
                kind = GlobalOperation.Kind.RESTART,
            ),
        )
        try {
            var commandOk = true
            var commandOutput = ""
            if (target == RestartTarget.SYSTEM_UI) {
                val pidRes = runRootSafe("pidof $process", 5)
                val hasPid = pidRes.output.trim().split(Regex("\\s+")).any { it.isNotEmpty() && it.all(Char::isDigit) }
                if (hasPid) {
                    // Exit code is ignored when the process is already gone (handled above).
                    val res = runRootSafe("kill \$(pidof $process)", 10)
                    commandOk = res.ok
                    commandOutput = res.output
                }
            } else {
                val res = runRootSafe("am force-stop $process", 10)
                commandOk = res.ok
                commandOutput = res.output
            }
            delay(1000)

            // Clear persisted pending markers for this target before verifying.
            for (spec in KollaCatalog.features) {
                if (spec.requiresVector && spec.restart == target && meta.pendingRestart(spec.id) != null) {
                    meta.setPendingRestart(spec.id, null)
                }
            }
            refreshVectorSafe()
            val affected = KollaCatalog.features.filter { it.requiresVector && it.restart == target }
            val now = System.currentTimeMillis()
            var targetLoaded: Boolean? = null
            var snapshot = vector.snapshot.value
            if (snapshot.bound) {
                var loaded = snapshot.isLoadedIn(process)
                var waited = 0L
                while (!loaded && waited < 8000L) {
                    delay(500)
                    waited += 500
                    refreshVectorSafe()
                    snapshot = vector.snapshot.value
                    if (snapshot.bound && snapshot.isLoadedIn(process)) loaded = true
                }
                targetLoaded = loaded
                for (spec in affected) {
                    if (!SettingsStore.isEnabled(context, spec.id)) continue
                    if (loaded) {
                        meta.setPendingRestart(spec.id, null)
                        meta.setVerifiedAt(spec.id, now)
                    } else {
                        meta.setPendingRestart(spec.id, spec.restart)
                    }
                }
            } else {
                // CLI fallback: no service to observe the process; acknowledge locally.
                for (spec in affected) {
                    if (!SettingsStore.isEnabled(context, spec.id)) continue
                    meta.setPendingRestart(spec.id, null)
                    meta.setVerifiedAt(spec.id, now)
                }
            }

            val detail = buildString {
                if (commandOutput.isNotBlank()) append(commandOutput.trim().take(500)).append(' ')
                when (targetLoaded) {
                    true -> append("Модуль подтверждён в $process.")
                    false -> append("Модуль пока не подтверждён в $process; твики ожидают перезапуска.")
                    null -> append("Служба Vector не подключена; результат отмечен локально.")
                }
            }.trim()
            journal(JournalKind.RESTART, null, restartTitle(target), detail, success = commandOk)
            refreshWhileMutating()
            return if (commandOk) {
                val label = if (target == RestartTarget.SYSTEM_UI) "System UI" else "GameCube"
                val message = when {
                    // force-stop leaves GameCube stopped: it loads the module on the next launch.
                    target == RestartTarget.GAMECUBE && targetLoaded != true ->
                        "GameCube остановлен. Откройте GameCube, чтобы модуль загрузился."
                    targetLoaded == false ->
                        "$label перезапущен, но модуль ещё не подтверждён. Твики ожидают перезапуска."
                    target == RestartTarget.GAMECUBE -> "GameCube перезапущен."
                    else -> "$label перезапущен."
                }
                OperationResult(true, message, detail)
            } else {
                OperationResult(
                    false,
                    "Не удалось перезапустить ${target.label}. ${commandOutput.trim().take(300)}".trim(),
                    commandOutput,
                )
            }
        } finally {
            setGlobalOperation(null)
        }
    }

    override suspend fun softReboot(): OperationResult = withOperation { softRebootInternal() }

    private suspend fun softRebootInternal(): OperationResult {
        val rootActive = try {
            root.isRootActive()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            false
        }
        if (!rootActive) {
            journal(JournalKind.RESTART, null, "Мягкая перезагрузка", "Root не активен.", success = false)
            return OperationResult(false, ROOT_REASON)
        }
        setGlobalOperation(
            GlobalOperation(
                title = "Перезагрузка Android…",
                detail = "Обычно занимает 20–40 секунд. Root и Vector сохранятся.",
                kind = GlobalOperation.Kind.SOFT_REBOOT,
            ),
        )
        try {
            val res = runRootSafe("/data/adb/ksud soft-reboot || /data/adb/ksu/bin/ksud soft-reboot", 20)
            val triggered = res.ok || res.timedOut
            journal(
                JournalKind.RESTART,
                null,
                "Мягкая перезагрузка",
                if (triggered) "Команда soft-reboot отправлена." else "Ошибка: ${res.output.trim().take(300)}",
                success = triggered,
            )
            return if (triggered) {
                OperationResult(true, "Мягкая перезагрузка запущена (~20–40 секунд).", res.output)
            } else {
                OperationResult(
                    false,
                    "Не удалось запустить мягкую перезагрузку. ${res.output.trim().take(300)}".trim(),
                    res.output,
                )
            }
        } finally {
            setGlobalOperation(null)
        }
    }

    override suspend fun coldReboot(): OperationResult = withOperation {
        setGlobalOperation(
            GlobalOperation(
                title = "Перезагрузка устройства…",
                detail = "Root будет потерян до следующего запуска.",
                kind = GlobalOperation.Kind.RESTART,
            ),
        )
        try {
            val res = runRootSafe("svc power reboot", 10)
            val ok = res.ok || res.timedOut || res.output.isBlank()
            journal(
                JournalKind.RESTART,
                null,
                "Перезагрузка устройства",
                if (ok) "Команда перезагрузки отправлена." else "Ошибка: ${res.output.trim().take(300)}",
                success = ok,
            )
            if (ok) {
                OperationResult(true, "Перезагрузка устройства запущена. Root будет потерян до следующего запуска.", res.output)
            } else {
                OperationResult(
                    false,
                    "Не удалось перезагрузить устройство. ${res.output.trim().take(300)}".trim(),
                    res.output,
                )
            }
        } finally {
            setGlobalOperation(null)
        }
    }

    override suspend fun hotReload(): OperationResult = withOperation {
        val res = try {
            vector.hotReload()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            OperationResult(false, t.message ?: t.javaClass.simpleName)
        }
        journal(JournalKind.SYSTEM, null, "Горячая перезагрузка модуля", res.message, success = res.ok)
        refreshWhileMutating()
        res
    }

    // ====================================================================== checks / module log

    override suspend fun runChecks(): List<HealthCheck> {
        return try {
            _state.update { it.copy(checksRunning = true) }
            val snapshot = _state.value
            val checks = withContext(Dispatchers.IO) {
                diagnostics.run(snapshot.features, snapshot.system)
            }
            _state.update { it.copy(checks = checks, checksRunning = false) }
            checks
        } catch (e: CancellationException) {
            _state.update { it.copy(checksRunning = false) }
            throw e
        } catch (t: Throwable) {
            _state.update { it.copy(checksRunning = false) }
            emptyList()
        }
    }

    override suspend fun fetchModuleLog() {
        try {
            val log = withContext(Dispatchers.IO) { vector.fetchModuleLog() }
            _state.update { it.copy(moduleLog = log, moduleLogFetchedAt = System.currentTimeMillis()) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            _state.update {
                it.copy(
                    moduleLog = "Не удалось получить лог модуля: ${t.message ?: t.javaClass.simpleName}",
                    moduleLogFetchedAt = System.currentTimeMillis(),
                )
            }
        }
    }

    // ====================================================================== restore points

    override suspend fun createRestorePoint(label: String?): RestorePoint? {
        if (!mutationMutex.tryLock()) return null
        configEpoch.incrementAndGet()
        return try {
            withContext(Dispatchers.IO) {
                val reason = label?.trim()?.takeIf { it.isNotEmpty() } ?: "Ручная точка восстановления"
                createRestorePointInternal(reason, auto = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        } finally {
            configEpoch.incrementAndGet()
            mutationMutex.unlock()
        }
    }

    private fun createRestorePointInternal(reason: String, auto: Boolean): RestorePoint? {
        return try {
            val point = RestorePoint(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                reason = reason,
                auto = auto,
                safeMode = SettingsStore.isSafeMode(context),
                features = savedConfigMap(),
            )
            val limit = meta.restoreLimit()
            val updated = (listOf(point) + meta.restorePoints())
                .sortedByDescending { it.timestamp }
                .take(limit)
            if (!meta.saveRestorePoints(updated)) return null
            _state.update { it.copy(restorePoints = updated, restorePointLimit = limit) }
            point
        } catch (t: Throwable) {
            null
        }
    }

    override suspend fun restorePoint(id: String): OperationResult {
        return withOperation {
            val point = meta.restorePoints().firstOrNull { it.id == id }
                ?: return@withOperation OperationResult(false, "Точка восстановления не найдена.")
            val pre = createRestorePointInternal("Перед восстановлением точки «${point.reason}»", auto = true)
                ?: return@withOperation OperationResult(false, RESTORE_POINT_FAILED_MESSAGE)
            setGlobalOperation(
                GlobalOperation(
                    title = "Восстанавливаем точку…",
                    detail = point.reason,
                    kind = GlobalOperation.Kind.GENERIC,
                ),
            )
            try {
                applyTransactionLocked(
                    prePoint = pre,
                    target = point.features,
                    targetSafeMode = point.safeMode,
                    journalTitle = "Восстановление точки «${point.reason}»",
                    failureMessage = "Не удалось восстановить точку восстановления. Изменения возвращены.",
                )
            } finally {
                setGlobalOperation(null)
            }
        }
    }

    /** Short meta-only mutation; waits for a running operation and invalidates stale refreshes. */
    private suspend fun withMetaMutation(block: suspend () -> Unit) {
        try {
            mutationMutex.withLock {
                configEpoch.incrementAndGet()
                try {
                    block()
                } finally {
                    configEpoch.incrementAndGet()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    override suspend fun deleteRestorePoint(id: String) {
        withMetaMutation {
            val updated = meta.restorePoints().filterNot { it.id == id }
            meta.saveRestorePoints(updated)
            updateStateInternal { it.copy(restorePoints = updated) }
        }
    }

    override suspend fun clearRestorePoints() {
        withMetaMutation {
            meta.saveRestorePoints(emptyList())
            updateStateInternal { it.copy(restorePoints = emptyList()) }
        }
    }

    override suspend fun setRestorePointLimit(limit: Int) {
        withMetaMutation {
            val clamped = limit.coerceIn(MIN_RESTORE_LIMIT, MAX_RESTORE_LIMIT)
            meta.setRestoreLimit(clamped)
            val trimmed = meta.restorePoints().take(clamped)
            meta.saveRestorePoints(trimmed)
            updateStateInternal { it.copy(restorePointLimit = clamped, restorePoints = trimmed) }
        }
    }

    override suspend fun clearJournal() {
        withMetaMutation {
            meta.saveJournal(emptyList())
            updateStateInternal { it.copy(journal = emptyList()) }
        }
    }

    // ====================================================================== backup / import

    override fun exportBackup(includeJournal: Boolean): String = try {
        BackupCodec.encode(
            saved = savedConfigMap(),
            safeMode = SettingsStore.isSafeMode(context),
            journal = if (includeJournal) meta.journal() else null,
            specs = KollaCatalog.features,
            versionName = appVersionName(),
        )
    } catch (t: Throwable) {
        "{}"
    }

    override fun previewImport(json: String): ImportPreview = try {
        BackupCodec.decode(
            raw = json,
            current = savedConfigMap(),
            specs = KollaCatalog.features,
        )
    } catch (t: Throwable) {
        ImportPreview(
            valid = false,
            error = "Не удалось прочитать резервную копию: ${t.message ?: t.javaClass.simpleName}",
            raw = json,
        )
    }

    override suspend fun applyImport(preview: ImportPreview): OperationResult {
        return withOperation {
            if (!preview.valid) {
                return@withOperation OperationResult(false, preview.error ?: "Файл резервной копии недействителен.")
            }
            if (preview.imported.isEmpty() && preview.safeMode == null) {
                journal(
                    JournalKind.IMPORT,
                    null,
                    "Импорт резервной копии",
                    "В копии нет известных твиков; изменения не требуются.",
                    success = true,
                )
                return@withOperation OperationResult(true, "Изменений нет.")
            }
            val pre = createRestorePointInternal("Перед импортом резервной копии", auto = true)
                ?: return@withOperation OperationResult(false, RESTORE_POINT_FAILED_MESSAGE)
            setGlobalOperation(
                GlobalOperation(
                    title = "Восстанавливаем из копии…",
                    detail = "Применяем настройки и проверяем результат.",
                    kind = GlobalOperation.Kind.GENERIC,
                ),
            )
            try {
                applyTransactionLocked(
                    prePoint = pre,
                    target = preview.imported,
                    targetSafeMode = preview.safeMode,
                    journalTitle = "Импорт резервной копии",
                    failureMessage = "Не удалось применить резервную копию. Изменения возвращены.",
                )
            } finally {
                setGlobalOperation(null)
            }
        }
    }

    private data class ApplyDesiredResult(
        val ok: Boolean,
        val message: String = "",
        val detail: String = "",
        val aodVerify: VerifyResult? = null,
        val softRebootTriggered: Boolean = false,
    )

    /**
     * Transactional apply of a snapshot (restore point or imported config) without creating a
     * restore point itself:
     *  - safe_mode is written first when present in the snapshot;
     *  - all changed Vector features are written as one local + remote prefs bundle and verified
     *    by reading both back (remote only when the service is bound);
     *  - Fullscreen AOD runtime is driven per target: enabled + not active → handler apply (soft
     *    reboot, documented); disabled + active → handler rollback;
     *  - the caller restores the pre-transaction snapshot when this returns `ok = false`.
     */
    private suspend fun applyDesiredConfigLocked(
        target: Map<String, SavedFeatureConfig>,
        targetSafeMode: Boolean?,
    ): ApplyDesiredResult {
        val before = RestorePointMerge.normalizeAll(savedConfigMap())
        val deltas = RestorePointMerge.changed(before, target)
        val details = ArrayList<String>()

        // 1. Safe mode flag.
        if (targetSafeMode != null && targetSafeMode != SettingsStore.isSafeMode(context)) {
            val written = writePrefs(mapOf(FeaturePrefs.SAFE_MODE to targetSafeMode))
            if (vector.service != null && !written) {
                return ApplyDesiredResult(false, "Не удалось записать safe_mode в Vector.")
            }
            details += "safe_mode=$targetSafeMode"
        }

        // 2. Vector features: single prefs bundle + read-back verification.
        val vectorDeltas = deltas.filter { KollaCatalog.feature(it.featureId)?.requiresVector == true }
        if (vectorDeltas.isNotEmpty()) {
            val values = LinkedHashMap<String, Any?>()
            for (delta in vectorDeltas) {
                val spec = KollaCatalog.featureOrThrow(delta.featureId)
                values[FeaturePrefs.key(spec.id)] = delta.to.enabled
                values.putAll(OptionValues.prefValues(spec, delta.to.options))
            }
            val service = vector.service
            val written = try {
                SettingsStore.writeValues(context, service, values)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (service != null) {
                if (!written) return ApplyDesiredResult(false, "Не удалось записать настройки Vector.")
                val remoteAll = try {
                    SettingsStore.remote(service)?.all
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                } ?: return ApplyDesiredResult(false, "Не удалось проверить настройки Vector.")
                for ((key, value) in values) {
                    if (remoteAll[key] != value) {
                        return ApplyDesiredResult(false, "Настройки Vector не подтвердились (ключ $key).")
                    }
                }
            }
            for (delta in vectorDeltas) {
                val spec = KollaCatalog.featureOrThrow(delta.featureId)
                if (SettingsStore.isEnabled(context, spec.id) != delta.to.enabled ||
                    SettingsStore.readConfig(context, spec) != delta.to.options
                ) {
                    return ApplyDesiredResult(false, "Локальные настройки не подтвердились для «${spec.title}».")
                }
            }
            refreshVectorSafe()
            val snap = vector.snapshot.value
            val now = System.currentTimeMillis()
            for (delta in vectorDeltas) {
                val spec = KollaCatalog.featureOrThrow(delta.featureId)
                val process = VectorFeatureHandler.targetProcess(spec)
                val pendingNote = when {
                    !delta.to.enabled -> {
                        meta.setPendingRestart(spec.id, null)
                        meta.setVerifiedAt(spec.id, null)
                        "выключен"
                    }
                    spec.restart == RestartTarget.NONE -> {
                        meta.setPendingRestart(spec.id, null)
                        meta.setVerifiedAt(spec.id, now)
                        "применён"
                    }
                    snap.bound && snap.isLoadedIn(process) -> {
                        meta.setPendingRestart(spec.id, null)
                        meta.setVerifiedAt(spec.id, now)
                        "применён"
                    }
                    else -> {
                        meta.setPendingRestart(spec.id, spec.restart)
                        if (!snap.bound) meta.setVerifiedAt(spec.id, null)
                        "ожидает перезапуск ${spec.restart.label}"
                    }
                }
                details += "${spec.title}: $pendingNote"
            }
            // Publish fresh Vector feature states immediately (cheap: snapshot only) so state is
            // consistent even when the AOD soft reboot makes us skip the full refresh below.
            for (delta in vectorDeltas) {
                val spec = KollaCatalog.featureOrThrow(delta.featureId)
                refreshFeatureLocked(spec)
                patchFeature(spec.id) { f -> f.copy(busy = false, error = null, rollbackFailed = false) }
            }
        }

        // 3. Fullscreen AOD runtime (apply triggers the documented soft reboot).
        val aodSpec = KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD)
        val aodTargetRaw = target[aodSpec.id]
        var aodVerify: VerifyResult? = null
        var softReboot = false
        if (aodTargetRaw != null) {
            val handler = handlers.getValue(aodSpec.id)
            val aodDesired = RestorePointMerge.normalize(aodSpec, aodTargetRaw)
            val aodBefore = before[aodSpec.id] ?: SavedFeatureConfig()
            val probe = probeSafe(handler, aodSpec, aodDesired.options)
            if (aodDesired.enabled) {
                if (probe.applied) {
                    writePrefs(mapOf(FeaturePrefs.key(aodSpec.id) to true))
                    val persistedPending = meta.pendingRestart(aodSpec.id)
                    val persistedVerified = meta.verifiedAt(aodSpec.id)
                    if (persistedPending != null) meta.setPendingRestart(aodSpec.id, null)
                    if (persistedPending != null || persistedVerified == null) {
                        meta.setPendingSsPid(aodSpec.id, null)
                        meta.setVerifiedAt(aodSpec.id, System.currentTimeMillis())
                    }
                    details += "Fullscreen AOD: уже активен"
                } else if (aodBefore.enabled &&
                    meta.pendingRestart(aodSpec.id) == RestartTarget.SOFT_REBOOT &&
                    probe.pendingRestart == RestartTarget.SOFT_REBOOT
                ) {
                    // Already waiting for its soft reboot — do not trigger another one.
                    writePrefs(mapOf(FeaturePrefs.key(aodSpec.id) to true))
                    aodVerify = VerifyResult(
                        ok = true,
                        pendingRestart = RestartTarget.SOFT_REBOOT,
                        message = "Fullscreen AOD ожидает мягкой перезагрузки.",
                        detail = probe.detail,
                    )
                    details += "Fullscreen AOD: ожидает мягкую перезагрузку"
                } else {
                    // Saved intent is persisted before the reboot is triggered.
                    writePrefs(mapOf(FeaturePrefs.key(aodSpec.id) to true))
                    val plan = planApplySafe(handler, aodSpec, aodBefore.options, aodDesired.options, probe)
                    val applyRes = applySafe(handler, aodSpec, aodDesired.options, plan)
                    if (!applyRes.ok) {
                        return ApplyDesiredResult(
                            false,
                            applyRes.message.ifBlank { "Не удалось включить Fullscreen AOD." },
                            applyRes.log,
                        )
                    }
                    softReboot = true
                    val verify = verifyAppliedSafe(handler, aodSpec, aodDesired.options)
                    if (!verify.ok) {
                        return ApplyDesiredResult(
                            false,
                            verify.message.ifBlank { "Fullscreen AOD не подтверждён." },
                            verify.detail.joinToString { "${it.first}=${it.second}" },
                            verify,
                            true,
                        )
                    }
                    aodVerify = verify
                    if (verify.pendingRestart != null) {
                        meta.setPendingRestart(aodSpec.id, verify.pendingRestart)
                    } else {
                        meta.setPendingRestart(aodSpec.id, null)
                        meta.setPendingSsPid(aodSpec.id, null)
                        meta.setVerifiedAt(aodSpec.id, System.currentTimeMillis())
                    }
                    details += "Fullscreen AOD: включён, запущена мягкая перезагрузка"
                }
            } else {
                val runtimeActive = probe.applied || probe.pendingRestart != null
                if (runtimeActive || aodBefore.enabled) {
                    val plan = planRollbackSafe(handler, aodSpec, aodDesired.options, probe)
                    val rbRes = rollbackSafe(handler, aodSpec, aodDesired.options, plan)
                    if (!rbRes.ok) {
                        return ApplyDesiredResult(
                            false,
                            rbRes.message.ifBlank { "Не удалось выключить Fullscreen AOD." },
                            rbRes.log,
                        )
                    }
                    val verify = verifyRollbackSafe(handler, aodSpec)
                    if (!verify.ok) {
                        return ApplyDesiredResult(
                            false,
                            verify.message.ifBlank { "Откат Fullscreen AOD не подтверждён." },
                            verify.detail.joinToString { "${it.first}=${it.second}" },
                            verify,
                        )
                    }
                    aodVerify = verify
                }
                writePrefs(mapOf(FeaturePrefs.key(aodSpec.id) to false))
                meta.setPendingRestart(aodSpec.id, null)
                meta.setPendingSsPid(aodSpec.id, null)
                meta.setVerifiedAt(aodSpec.id, null)
                details += "Fullscreen AOD: выключен"
            }
        }

        return ApplyDesiredResult(
            ok = true,
            message = "Изменения применены.",
            detail = details.joinToString("; "),
            aodVerify = aodVerify,
            softRebootTriggered = softReboot,
        )
    }

    /**
     * Applies [target] transactionally: on failure the pre-transaction snapshot [prePoint] is
     * restored (best effort) and the failure is journaled. When the apply triggered the AOD soft
     * reboot (documented) the result is reported as pending and no extra root probes are run while
     * the framework is restarting.
     */
    private suspend fun applyTransactionLocked(
        prePoint: RestorePoint,
        target: Map<String, SavedFeatureConfig>,
        targetSafeMode: Boolean?,
        journalTitle: String,
        failureMessage: String,
    ): OperationResult {
        val res = applyDesiredConfigLocked(target, targetSafeMode)
        if (res.ok) {
            val now = System.currentTimeMillis()
            if (res.softRebootTriggered) {
                val aodSpec = KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD)
                val verify = res.aodVerify
                val pending = verify?.pendingRestart
                patchFeature(aodSpec.id) { f ->
                    f.copy(
                        enabled = true,
                        applied = pending == null,
                        options = SettingsStore.readConfig(context, aodSpec),
                        pendingRestart = pending,
                        busy = false,
                        error = null,
                        rollbackFailed = false,
                        residual = null,
                        verifiedAt = if (pending == null) now else meta.verifiedAt(aodSpec.id),
                        detail = verify?.detail ?: f.detail,
                        lastTxId = newTxId(),
                    )
                }
            }
            journal(
                JournalKind.IMPORT,
                null,
                journalTitle,
                res.detail.ifBlank { "Изменения применены и проверены." },
                success = true,
            )
            if (res.softRebootTriggered) {
                return OperationResult(
                    true,
                    "Изменения применены. Android мягко перезагрузится (~20–40 секунд). Root и Vector сохранятся.",
                    res.detail,
                )
            }
            refreshWhileMutating()
            return OperationResult(true, "Изменения применены.", res.detail)
        }

        // Failure: restore the pre-transaction snapshot.
        val restore = try {
            applyDesiredConfigLocked(prePoint.features, prePoint.safeMode)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            ApplyDesiredResult(false, t.message ?: t.javaClass.simpleName)
        }
        val restoreNote = if (restore.ok) {
            "Изменения возвращены к предыдущему состоянию."
        } else {
            "Восстановление предыдущего состояния не подтверждено."
        }
        journal(
            JournalKind.IMPORT,
            null,
            journalTitle,
            "Ошибка: ${res.message.ifBlank { "не удалось применить изменения" }}. $restoreNote",
            success = false,
        )
        if (restore.softRebootTriggered) {
            val aodSpec = KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD)
            val pending = restore.aodVerify?.pendingRestart
            patchFeature(aodSpec.id) { f ->
                f.copy(
                    enabled = true,
                    applied = pending == null,
                    pendingRestart = pending,
                    busy = false,
                )
            }
            val message = listOf(failureMessage, res.message, restoreNote).filter { it.isNotBlank() }.joinToString(" ")
            return OperationResult(false, message, res.detail)
        }
        if (!restore.ok) {
            val stillDifferent = RestorePointMerge.changed(savedConfigMap(), prePoint.features)
            for (delta in stillDifferent) {
                patchFeature(delta.featureId) { f -> f.copy(rollbackFailed = true, error = ERR_ROLLBACK) }
            }
        }
        refreshWhileMutating()
        val message = listOf(
            failureMessage,
            res.message,
            if (!restore.ok) restore.message else "",
        ).filter { it.isNotBlank() }.joinToString(" ")
        return OperationResult(false, message, listOf(res.detail, restore.detail).filter { it.isNotBlank() }.joinToString("\n"))
    }

    // ====================================================================== helpers

    private suspend fun withOperation(block: suspend () -> OperationResult): OperationResult {
        if (!mutationMutex.tryLock()) return OperationResult(false, BUSY_MESSAGE)
        configEpoch.incrementAndGet()
        try {
            return withContext(Dispatchers.IO) {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    _state.update { s ->
                        s.copy(
                            globalOperation = null,
                            features = s.features.mapValues { (_, f) -> if (f.busy) f.copy(busy = false) else f },
                        )
                    }
                    OperationResult(false, "Внутренняя ошибка: ${t.message ?: t.javaClass.simpleName}")
                }
            }
        } finally {
            configEpoch.incrementAndGet()
            mutationMutex.unlock()
        }
    }

    private suspend fun publishMutationState(transform: (EngineState) -> EngineState) {
        stateMutex.withLock { _state.update(transform) }
    }

    private suspend fun updateStateInternal(transform: (EngineState) -> EngineState) = publishMutationState(transform)

    private suspend fun setGlobalOperation(op: GlobalOperation?) {
        _state.update { it.copy(globalOperation = op) }
    }

    private suspend fun patchFeature(id: String, transform: (FeatureState) -> FeatureState) {
        stateMutex.withLock {
            _state.update { cur ->
                val prev = cur.features[id] ?: baseFeatureState(id)
                cur.copy(features = cur.features + (id to transform(prev)))
            }
        }
    }

    private fun baseFeatureState(id: String): FeatureState {
        val spec = KollaCatalog.feature(id)
        return FeatureState(
            id = id,
            enabled = runCatching { SettingsStore.isEnabled(context, id) }.getOrDefault(false),
            options = if (spec != null) runCatching { SettingsStore.readConfig(context, spec) }.getOrDefault(TweakConfig.EMPTY) else TweakConfig.EMPTY,
        )
    }

    private suspend fun setBusy(id: String, busy: Boolean) {
        patchFeature(id) { it.copy(busy = busy) }
    }

    /** Re-probes one feature and merges the result, preserving mutation-owned fields. */
    private suspend fun refreshFeatureLocked(spec: FeatureSpec) {
        val cur = _state.value
        val snap = vector.snapshot.value
        val now = System.currentTimeMillis()
        val rootActive = if (spec.requiresRoot) {
            try {
                root.isRootActive()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                cur.system.rootActive
            }
        } else {
            cur.system.rootActive
        }
        val scratch = ArrayList<String>()
        val fresh = buildFeatureState(spec, cur.system, snap, rootActive, now, scratch)
        stateMutex.withLock {
            _state.update { s ->
                val prev = s.features[spec.id]
                val merged = if (prev == null) fresh else fresh.copy(
                    busy = prev.busy,
                    error = prev.error,
                    rollbackFailed = prev.rollbackFailed,
                    lastTxId = prev.lastTxId ?: fresh.lastTxId,
                )
                s.copy(features = s.features + (spec.id to merged))
            }
        }
    }

    private suspend fun refreshVectorSafe() {
        try {
            vector.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    private suspend fun runRootSafe(script: String, timeoutSec: Long): ShellResult = try {
        root.run(script, timeoutSec = timeoutSec)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        ShellResult(false, t.message ?: t.javaClass.simpleName)
    }

    private suspend fun writePrefs(values: Map<String, Any?>): Boolean = try {
        SettingsStore.writeValues(context, vector.service, values)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        false
    }

    private suspend fun probeSafe(handler: TweakHandler, spec: FeatureSpec, options: TweakConfig): ProbeResult = try {
        handler.probe(spec, options)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        ProbeResult(error = t.message ?: t.javaClass.simpleName)
    }

    private suspend fun planApplySafe(
        handler: TweakHandler,
        spec: FeatureSpec,
        current: TweakConfig,
        target: TweakConfig,
        probe: ProbeResult,
    ): TweakPlan = try {
        handler.planApply(spec, current, target, probe)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        TweakPlan(title = "Включить «${spec.title}»", restart = spec.restart)
    }

    private suspend fun planRollbackSafe(
        handler: TweakHandler,
        spec: FeatureSpec,
        current: TweakConfig,
        probe: ProbeResult,
    ): TweakPlan = try {
        handler.planRollback(spec, current, probe)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        TweakPlan(title = "Откатить «${spec.title}»", restart = RestartTarget.NONE)
    }

    private suspend fun applySafe(
        handler: TweakHandler,
        spec: FeatureSpec,
        target: TweakConfig,
        plan: TweakPlan,
    ): OperationResult = try {
        handler.apply(spec, target, plan)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        OperationResult(false, t.message ?: t.javaClass.simpleName)
    }

    private suspend fun verifyAppliedSafe(handler: TweakHandler, spec: FeatureSpec, target: TweakConfig): VerifyResult = try {
        handler.verifyApplied(spec, target)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        VerifyResult(false, null, t.message ?: t.javaClass.simpleName)
    }

    private suspend fun rollbackSafe(
        handler: TweakHandler,
        spec: FeatureSpec,
        target: TweakConfig,
        plan: TweakPlan,
    ): OperationResult = try {
        handler.rollback(spec, target, plan)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        OperationResult(false, t.message ?: t.javaClass.simpleName)
    }

    private suspend fun verifyRollbackSafe(handler: TweakHandler, spec: FeatureSpec): VerifyResult = try {
        handler.verifyRollback(spec)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        VerifyResult(false, null, t.message ?: t.javaClass.simpleName)
    }

    private fun isSafeModeNow(): Boolean =
        _state.value.system.safeMode || runCatching { SettingsStore.isSafeMode(context) }.getOrDefault(false)

    private fun savedConfigMap(): Map<String, SavedFeatureConfig> =
        SettingsStore.readAllSaved(context).mapValues { (_, s) -> SavedFeatureConfig(s.enabled, s.options) }

    private fun featureValues(spec: FeatureSpec, enabled: Boolean, options: TweakConfig): Map<String, Any?> {
        val values = LinkedHashMap<String, Any?>()
        values[FeaturePrefs.key(spec.id)] = enabled
        values.putAll(OptionValues.prefValues(spec, options))
        return values
    }

    private fun describeOptionDiff(spec: FeatureSpec, from: TweakConfig, to: TweakConfig): String {
        val rows = OptionValues.diffRows(spec, from, to)
        if (rows.isEmpty()) return "без изменений"
        return rows.joinToString("; ") { "${it.label}: ${it.from} → ${it.to}" }
    }

    private fun journal(
        kind: JournalKind,
        featureId: String?,
        title: String,
        detail: String = "",
        success: Boolean = true,
    ): JournalEntry {
        val entry = JournalEntry(
            id = UUID.randomUUID().toString(),
            timestamp = System.currentTimeMillis(),
            kind = kind,
            featureId = featureId,
            title = title,
            detail = detail.take(MAX_JOURNAL_DETAIL),
            success = success,
        )
        val list = meta.appendJournal(entry, JournalCodec.MAX_ENTRIES)
        _state.update { it.copy(journal = list) }
        return entry
    }

    private fun unknownFeature(id: String): OperationResult = OperationResult(false, "Неизвестный твик: $id")

    private fun restartTitle(target: RestartTarget): String = when (target) {
        RestartTarget.SYSTEM_UI -> "Перезапуск System UI"
        RestartTarget.GAMECUBE -> "Перезапуск GameCube"
        RestartTarget.SOFT_REBOOT -> "Мягкая перезагрузка"
        RestartTarget.NONE -> "Перезапуск"
    }

    private fun newTxId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    private fun appVersionName(): String = try {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        (pm.getPackageInfo(context.packageName, 0).versionName ?: "").takeIf { it.isNotBlank() }
            ?: BackupCodec.VERSION_NAME
    } catch (t: Throwable) {
        BackupCodec.VERSION_NAME
    }

    companion object {
        const val BUSY_MESSAGE = "Другая операция уже выполняется. Дождитесь завершения."
        const val SAFE_MODE_BLOCK = "Безопасный режим включён. Выйдите из него, чтобы менять твики."
        const val ERR_APPLY_PREFIX = "Не удалось применить изменения. Значения возвращены."
        const val ERR_ROLLBACK = "Откат не завершён. Значения могут остаться изменёнными."
        const val ROOT_REASON = "Нужен Root. Запустите временный Root и выдайте доступ com.kolla.tweaks в KernelSU Manager."
        const val RESTORE_POINT_FAILED_MESSAGE = "Не удалось сохранить точку восстановления. Изменения не применены."
        const val NO_HANDLER_MESSAGE = "Обработчик твика не зарегистрирован."
        const val ROLLBACK_FAILED_BLOCK = "Откат не завершён. Сначала повторите откат твика."
        const val DEFAULT_OS = "OriginOS"
        const val SUPPORTED_BUILD_PREFIX = "PD2425_A_17."
        const val MIN_RESTORE_LIMIT = MetaStore.MIN_LIMIT
        const val MAX_RESTORE_LIMIT = MetaStore.MAX_LIMIT
        private const val MAX_JOURNAL_DETAIL = 4000
    }
}
