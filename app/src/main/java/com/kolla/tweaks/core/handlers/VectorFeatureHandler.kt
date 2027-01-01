package com.kolla.tweaks.core.handlers

import android.content.Context
import com.kolla.tweaks.core.PlanRow
import com.kolla.tweaks.core.ProbeResult
import com.kolla.tweaks.core.TweakHandler
import com.kolla.tweaks.core.TweakPlan
import com.kolla.tweaks.core.VerifyResult
import com.kolla.tweaks.core.model.OperationResult
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.core.store.MetaStore
import com.kolla.tweaks.core.store.OptionValues
import com.kolla.tweaks.core.vector.VectorRepository
import com.kolla.tweaks.data.SettingsStore
import com.kolla.tweaks.feature.FeaturePrefs
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import io.github.libxposed.service.XposedService

/**
 * Handler for the five Vector (libxposed remote-preferences) tweaks.
 *
 * Ownership: the engine writes the saved preferences (`feature_<id>_enabled`, option keys) to the
 * local `kolla_settings` file and mirrors them into the Vector remote group; this handler only
 * verifies and confirms the runtime side:
 *  - **probe** reads runtime facts from [VectorRepository.snapshot]: service bound, module enabled,
 *    granted scopes, `isLoadedIn(process)` / `targetNeedsRestart(process)` and the loaded version;
 *  - **apply** confirms the remote mirror contains the new values (`SettingsStore.writeValues`
 *    re-push if missing); when the service is not bound it returns ok — the local prefs are saved
 *    and `KollaContainer` mirrors them on bind; if module/scopes are unavailable it fails with the
 *    exact availability reason;
 *  - **verifyApplied**: enabled && available && (target process loaded when the service is bound,
 *    or a local acknowledgement persisted by `restartTarget()` in CLI-fallback mode); otherwise
 *    `pendingRestart = spec.restart`;
 *  - **planApply** shows «Твик: Выключено → Включено» plus every changed option (catalog title,
 *    `TweakConfig.format`) and speculatively requests the restart when the target is not confirmed
 *    loaded; **planRollback** shows «Твик: Включено → Выключено» with no restart because disabling
 *    uninstalls the suite immediately (`FeatureHost` uninstalls when `feature_<id>_enabled` is not
 *    `true`, and treats everything as off while `safe_mode=true`);
 *  - **rollback / verifyRollback**: confirm `feature_<id>_enabled=false` locally and, when the
 *    service is bound, in the remote group (re-push if missing, fail if the commit does not stick).
 */
class VectorFeatureHandler(
    private val context: Context,
    private val vector: VectorRepository,
    private val meta: MetaStore,
    override val featureId: String,
) : TweakHandler {

    override suspend fun probe(spec: FeatureSpec, saved: TweakConfig): ProbeResult {
        val snap = vector.snapshot.value
        val detail = detailRows(spec, snap)
        if (unavailableReason(spec, snap) != null) {
            return ProbeResult(applied = false, pendingRestart = null, detail = detail)
        }
        if (!snap.bound) {
            // CLI fallback: the running target cannot be observed without the service binder.
            return ProbeResult(applied = false, pendingRestart = null, detail = detail)
        }
        val process = targetProcess(spec)
        if (spec.restart == RestartTarget.NONE) {
            return ProbeResult(applied = true, pendingRestart = null, detail = detail)
        }
        return if (!snap.targetNeedsRestart(process)) {
            ProbeResult(applied = true, pendingRestart = null, detail = detail)
        } else {
            ProbeResult(applied = false, pendingRestart = spec.restart, detail = detail)
        }
    }

    override suspend fun planApply(
        spec: FeatureSpec,
        current: TweakConfig,
        target: TweakConfig,
        probe: ProbeResult,
    ): TweakPlan {
        val snap = vector.snapshot.value
        val process = targetProcess(spec)
        val loaded = snap.bound && snap.isLoadedIn(process)
        val rows = ArrayList<PlanRow>()
        rows += PlanRow("Твик", "Выключено", "Включено")
        rows += OptionValues.diffRows(spec, current, target)
        val restart = if (spec.restart != RestartTarget.NONE && !loaded) spec.restart else RestartTarget.NONE
        val summary = when {
            restart == RestartTarget.NONE && snap.bound ->
                "Изменения применятся сразу: модуль уже загружен в ${process}."
            restart == RestartTarget.NONE ->
                "Настройки сохранятся локально и синхронизируются при подключении Vector."
            else ->
                "После включения перезапустите ${spec.restart.label}: модуль загрузится с новыми настройками."
        }
        return TweakPlan(
            title = "Включить «${spec.title}»",
            rows = rows,
            restart = restart,
            summary = summary,
        )
    }

    override suspend fun apply(spec: FeatureSpec, target: TweakConfig, plan: TweakPlan): OperationResult {
        return try {
            val snap = vector.snapshot.value
            if (unavailableReason(spec, snap) != null) {
                return OperationResult(false, unavailableReason(spec, snap)!!)
            }
            val service = vector.service
                ?: return OperationResult(true, "Настройки сохранены. Они применятся после подключения Vector.")
            val expected = expectedValues(spec, target, enabled = true)
            if (ensureRemoteValues(service, expected)) {
                OperationResult(true, "Настройки переданы в Vector.")
            } else {
                OperationResult(
                    false,
                    "Не удалось записать настройки в Vector. Проверьте, что модуль включён и служба Vector доступна.",
                )
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            OperationResult(false, "Не удалось записать настройки в Vector: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    override suspend fun verifyApplied(spec: FeatureSpec, target: TweakConfig): VerifyResult {
        val snap = vector.snapshot.value
        val detail = detailRows(spec, snap)
        val enabled = runCatching { SettingsStore.isEnabled(context, spec.id) }.getOrDefault(false)
        if (!enabled) return VerifyResult(false, null, "Твик не включён в настройках.", detail)
        val reason = unavailableReason(spec, snap)
        if (reason != null) return VerifyResult(false, null, reason, detail)
        if (spec.restart == RestartTarget.NONE) {
            return VerifyResult(true, null, "Твик активен.", detail)
        }
        val process = targetProcess(spec)
        if (snap.bound) {
            return if (snap.isLoadedIn(process)) {
                VerifyResult(true, null, "Модуль загружен в $process.", detail)
            } else {
                VerifyResult(
                    ok = true,
                    pendingRestart = spec.restart,
                    message = "Изменения записаны. Нужен перезапуск ${spec.restart.label}.",
                    detail = detail,
                )
            }
        }
        // CLI fallback: an enabled feature counts as applied only after restartTarget() persisted
        // a local acknowledgement (verified_at) and cleared the pending marker.
        val acked = meta.verifiedAt(spec.id) != null && meta.pendingRestart(spec.id) == null
        return if (acked) {
            VerifyResult(true, null, "Настройки сохранены и подтверждены локально.", detail)
        } else {
            VerifyResult(
                ok = true,
                pendingRestart = spec.restart,
                message = "Изменения записаны. Нужен перезапуск ${spec.restart.label}.",
                detail = detail,
            )
        }
    }

    override suspend fun planRollback(spec: FeatureSpec, current: TweakConfig, probe: ProbeResult): TweakPlan {
        val snap = vector.snapshot.value
        val process = targetProcess(spec)
        val loaded = snap.bound && snap.isLoadedIn(process)
        val summary = if (loaded) {
            "Модуль снимет хуки сразу после записи настроек — перезапуск не нужен."
        } else {
            "Настройки будут выключены; при загруженном процессе хуки снимаются на лету."
        }
        return TweakPlan(
            title = "Отключить «${spec.title}»",
            rows = listOf(PlanRow("Твик", "Включено", "Выключено")),
            restart = RestartTarget.NONE,
            summary = summary,
        )
    }

    override suspend fun rollback(spec: FeatureSpec, target: TweakConfig, plan: TweakPlan): OperationResult {
        return try {
            val service = vector.service
                ?: return OperationResult(true, "Твик отключён локально; синхронизируется при подключении Vector.")
            val expected = mapOf<String, Any>(FeaturePrefs.key(spec.id) to false)
            if (ensureRemoteValues(service, expected)) {
                OperationResult(true, "Твик отключён.")
            } else {
                OperationResult(false, "Не удалось подтвердить отключение твика в Vector.")
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            OperationResult(false, "Не удалось подтвердить отключение твика в Vector: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    override suspend fun verifyRollback(spec: FeatureSpec): VerifyResult {
        val localEnabled = runCatching { SettingsStore.isEnabled(context, spec.id) }.getOrDefault(false)
        if (localEnabled) return VerifyResult(false, null, "Твик всё ещё включён в локальных настройках.")
        val service = vector.service
        if (service != null) {
            val remote = runCatching { SettingsStore.remote(service) }.getOrNull()
                ?: return VerifyResult(false, null, "Не удалось проверить настройки Vector.")
            val key = FeaturePrefs.key(spec.id)
            val remoteEnabled = runCatching {
                remote.contains(key) && remote.getBoolean(key, false)
            }.getOrElse {
                return VerifyResult(false, null, "Не удалось проверить настройки Vector: ${it.message ?: "ошибка"}")
            }
            if (remoteEnabled) {
                return VerifyResult(false, null, "Твик всё ещё включён в настройках Vector.")
            }
        }
        return VerifyResult(true, null, "Твик отключён.")
    }

    // ------------------------------------------------------------------ internals

    private fun expectedValues(spec: FeatureSpec, target: TweakConfig, enabled: Boolean): Map<String, Any> {
        val values = LinkedHashMap<String, Any>()
        values[FeaturePrefs.key(spec.id)] = enabled
        values.putAll(OptionValues.prefValues(spec, target))
        return values
    }

    /**
     * Confirms the Vector remote prefs mirror holds every entry of [expected], re-pushing missing
     * or different values through [SettingsStore.writeValues] and re-reading afterwards.
     */
    private suspend fun ensureRemoteValues(service: XposedService, expected: Map<String, Any>): Boolean {
        val remote = SettingsStore.remote(service) ?: return false
        fun mismatches(): Map<String, Any> {
            val all = runCatching { remote.all }.getOrNull() ?: return expected
            return expected.filter { (key, value) -> all[key] != value }
        }
        var bad = mismatches()
        if (bad.isEmpty()) return true
        if (!runCatching { SettingsStore.writeValues(context, service, bad) }.getOrDefault(false)) return false
        bad = mismatches()
        if (bad.isEmpty()) return true
        if (!runCatching { SettingsStore.writeValues(context, service, expected) }.getOrDefault(false)) return false
        return mismatches().isEmpty()
    }

    private fun detailRows(spec: FeatureSpec, snap: VectorSnapshot): List<Pair<String, String>> {
        val process = targetProcess(spec)
        val missing = spec.requiredScopes.filter { it !in snap.scopes }
        val scopeValue = when {
            spec.requiredScopes.isEmpty() -> "—"
            else -> spec.requiredScopes.joinToString(", ") { s ->
                if (s in snap.scopes) "$s (выдан)" else "$s (не выдан)"
            }
        }
        val moduleValue = when (snap.effectiveEnabled) {
            true -> "включён"
            false -> "выключен"
            null -> "неизвестно"
        }
        val target = snap.target(process)
        val targetValue = when {
            !snap.bound -> "неизвестно (служба Vector не подключена)"
            snap.isLoadedIn(process) -> "$process · модуль загружен"
            target != null -> "$process · ${target.state} (pid ${target.pid})"
            else -> "$process · процесс не запущен с модулем"
        }
        val version = target?.loadedVersionCode?.toString() ?: "—"
        val transport = when {
            snap.bound -> "подключена"
            snap.cliAvailable -> "CLI (fallback)"
            else -> "недоступна"
        }
        val rows = ArrayList<Pair<String, String>>()
        rows += "Scope" to scopeValue
        rows += "Модуль" to moduleValue
        rows += "Цель" to targetValue
        rows += "Загруженная версия" to version
        rows += "Служба Vector" to transport
        if (missing.isNotEmpty()) rows += "Не выданы scope" to missing.joinToString(", ")
        return rows
    }

    companion object {
        const val TARGET_SYSTEM_UI: String = "com.android.systemui"
        const val TARGET_GAMECUBE: String = "com.vivo.gamecube"

        /** Host process that must load the module for [spec]. */
        fun targetProcess(spec: FeatureSpec): String = when (spec.restart) {
            RestartTarget.SYSTEM_UI -> TARGET_SYSTEM_UI
            RestartTarget.GAMECUBE -> TARGET_GAMECUBE
            else -> spec.requiredScopes.firstOrNull() ?: TARGET_SYSTEM_UI
        }

        /** Availability reason for a Vector feature, or null. Shared with the engine. */
        fun unavailableReason(spec: FeatureSpec, snap: VectorSnapshot): String? {
            if (!spec.requiresVector) return null
            if (!snap.reachable) return "Vector не найден или не запущен. Проверьте Vector (LSPosed)."
            if (snap.effectiveEnabled == false) return "Модуль Kolla Tweaks выключен в Vector."
            // Vector remote preferences can only be written through the IXposedService binder.
            // With CLI-only access (binder not delivered) toggles would stay local and never reach
            // hooked processes, so fail closed instead of pretending the tweak is active.
            if (!snap.bound) {
                return "Служба Vector не подключена (доступен только CLI): настройки нельзя передать модулю. " +
                    "Откройте Kolla Tweaks заново или перезапустите Vector."
            }
            val missing = spec.requiredScopes.filter { it !in snap.scopes }
            if (missing.isNotEmpty()) return "Не выдан scope: ${missing.joinToString(", ")}."
            return null
        }
    }
}
