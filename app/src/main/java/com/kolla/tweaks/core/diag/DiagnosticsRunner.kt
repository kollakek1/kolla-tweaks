package com.kolla.tweaks.core

import android.content.Context
import com.kolla.tweaks.core.model.CheckStatus
import com.kolla.tweaks.core.model.FeatureState
import com.kolla.tweaks.core.model.HealthCheck
import com.kolla.tweaks.core.model.SystemState
import com.kolla.tweaks.core.model.UnavailableAction
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.core.vector.VectorRepository
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.RestartTarget

/**
 * Health checks shown in System → «Проверки». Lives in `core/diag/DiagnosticsRunner.kt` but keeps
 * package `com.kolla.tweaks.core` because `KollaContainer` imports
 * `com.kolla.tweaks.core.DiagnosticsRunner`.
 *
 * Checks run in a fixed order: root, device build, Vector daemon, Vector service binder, module
 * enabled, module scope, System UI / GameCube targets, every tweak, safe mode. All checks are
 * derived from the live [SystemState] + [FeatureState] snapshots and one cheap root probe
 * (`id -u`); nothing here throws.
 */
class DiagnosticsRunner(
    @Suppress("UNUSED_PARAMETER") context: Context,
    private val root: RootShell,
    private val vector: VectorRepository,
) {
    suspend fun run(features: Map<String, FeatureState>, system: SystemState): List<HealthCheck> {
        val checks = ArrayList<HealthCheck>()
        val vec = liveVector(system)

        checks += rootCheck(system)
        checks += buildCheck(system)
        checks += daemonCheck(vec)
        checks += serviceCheck(vec)
        checks += moduleEnabledCheck(vec)
        checks += moduleScopeCheck(vec)
        checks += targetCheck(
            id = "systemui_target",
            title = "System UI",
            label = LABEL_SYSTEM_UI,
            pkg = SCOPE_SYSTEM_UI,
            vec = vec,
        )
        checks += targetCheck(
            id = "gamecube_target",
            title = "GameCube",
            label = LABEL_GAMECUBE,
            pkg = SCOPE_GAMECUBE,
            vec = vec,
        )
        for (state in orderedFeatures(features)) {
            checks += featureCheck(state)
        }
        if (system.safeMode) {
            checks += HealthCheck(
                id = "safe_mode",
                title = "Безопасный режим",
                status = CheckStatus.WARN,
                summary = "Безопасный режим включён",
                guidance = "Выйдите из безопасного режима в разделе «Откат».",
            )
        }
        return checks
    }

    // ------------------------------------------------------------------ system checks

    /**
     * Prefer the repository's live snapshot when the one handed over by the engine is not
     * reachable yet (e.g. the binder bound after the engine refreshed); never downgrade.
     */
    private fun liveVector(system: SystemState): VectorSnapshot {
        val recorded = system.vector
        if (recorded.reachable) return recorded
        val live = runCatching { vector.snapshot.value }.getOrNull() ?: return recorded
        return if (live.reachable) live else recorded
    }

    private suspend fun rootCheck(system: SystemState): HealthCheck {
        // Cheap live probe (`su -c id -u`, 8 s timeout) so a revoked grant is noticed even if the
        // engine snapshot is a moment old; an already positive snapshot wins either way.
        val probed = runCatching { root.isRootActive() }.getOrDefault(false)
        val active = probed || system.rootActive
        return if (active) {
            HealthCheck(
                id = "root_access",
                title = "Root-доступ",
                status = CheckStatus.PASS,
                summary = "Root активен (временно)",
            )
        } else {
            HealthCheck(
                id = "root_access",
                title = "Root-доступ",
                status = CheckStatus.FAIL,
                summary = "Root не активен",
                guidance = ROOT_GUIDANCE,
            )
        }
    }

    private fun buildCheck(system: SystemState): HealthCheck {
        val buildId = system.buildId.ifBlank { "—" }
        val detail = buildString {
            append("Модель: ${system.deviceModel.ifBlank { "—" }}")
            append(" · ОС: ${system.osVersion.ifBlank { "—" }}")
            append(" · Сборка: $buildId")
        }
        return if (system.buildSupported) {
            HealthCheck(
                id = "device_build",
                title = "Сборка устройства",
                status = CheckStatus.PASS,
                summary = "Сборка поддерживается: $buildId",
                detail = detail,
            )
        } else {
            HealthCheck(
                id = "device_build",
                title = "Сборка устройства",
                status = CheckStatus.WARN,
                summary = "Другая сборка OriginOS",
                guidance = "Твики собраны для ${KollaCatalog.TARGET_BUILD}; проверяйте каждый твик после включения.",
                detail = detail,
            )
        }
    }

    private fun daemonCheck(vec: VectorSnapshot): HealthCheck {
        val reachable = vec.reachable
        val detail = vec.errors.takeIf { it.isNotEmpty() }?.joinToString("; ")
        return if (reachable) {
            HealthCheck(
                id = "vector_daemon",
                title = "Vector (LSPosed)",
                status = CheckStatus.PASS,
                summary = frameworkSummary(vec),
                detail = detail,
            )
        } else {
            HealthCheck(
                id = "vector_daemon",
                title = "Vector (LSPosed)",
                status = CheckStatus.FAIL,
                summary = "Vector не найден",
                guidance = VECTOR_GUIDANCE,
                detail = detail,
            )
        }
    }

    private fun frameworkSummary(v: VectorSnapshot): String {
        val parts = ArrayList<String>()
        parts += v.frameworkName?.takeIf { it.isNotBlank() } ?: "Vector"
        v.frameworkVersion?.takeIf { it.isNotBlank() }?.let { parts += it }
        v.apiVersion?.let { parts += "API $it" }
        return parts.joinToString(" · ")
    }

    private fun serviceCheck(vec: VectorSnapshot): HealthCheck = when {
        vec.bound -> HealthCheck(
            id = "vector_service",
            title = "Служба Vector (binder)",
            status = CheckStatus.PASS,
            summary = buildString {
                append("Служба Vector подключена")
                vec.apiVersion?.let { append(" · API $it") }
                if (vec.serviceScopes.isNotEmpty()) {
                    append(" · scope: ${vec.serviceScopes.joinToString(", ")}")
                }
            },
        )
        vec.cliAvailable -> HealthCheck(
            id = "vector_service",
            title = "Служба Vector (binder)",
            status = CheckStatus.WARN,
            summary = "CLI доступен, binder не подключён",
            guidance = CLI_ONLY_GUIDANCE,
        )
        else -> HealthCheck(
            id = "vector_service",
            title = "Служба Vector (binder)",
            status = CheckStatus.FAIL,
            summary = "Служба Vector недоступна",
            guidance = VECTOR_GUIDANCE,
        )
    }

    private fun moduleEnabledCheck(vec: VectorSnapshot): HealthCheck {
        val enabled = vec.effectiveEnabled
        return when {
            enabled == true -> HealthCheck(
                id = "module_enabled",
                title = "Модуль в Vector",
                status = CheckStatus.PASS,
                summary = "Модуль Kolla Tweaks включён в Vector",
            )
            enabled == false -> HealthCheck(
                id = "module_enabled",
                title = "Модуль в Vector",
                status = if (vec.reachable) CheckStatus.FAIL else CheckStatus.WARN,
                summary = "Модуль выключен",
                guidance = MODULE_GUIDANCE,
            )
            else -> HealthCheck(
                id = "module_enabled",
                title = "Модуль в Vector",
                status = CheckStatus.WARN,
                summary = "Состояние модуля неизвестно",
                guidance = MODULE_GUIDANCE,
            )
        }
    }

    private fun moduleScopeCheck(vec: VectorSnapshot): HealthCheck {
        val required = KollaCatalog.RECOMMENDED_SCOPES
        val granted = vec.scopes
        val missing = required.filterNot { it in granted }
        return if (missing.isEmpty()) {
            HealthCheck(
                id = "module_scope",
                title = "Scope модуля",
                status = CheckStatus.PASS,
                summary = "Выданы все scope: ${required.joinToString(", ")}",
                detail = "Источник: ${if (vec.serviceScopes.isNotEmpty()) "служба Vector" else "vector-cli"}",
            )
        } else {
            HealthCheck(
                id = "module_scope",
                title = "Scope модуля",
                status = CheckStatus.FAIL,
                summary = "Не выданы scope: ${missing.joinToString(", ")}",
                guidance = "Выдайте scope: ${missing.joinToString(", ")} (кнопка в Kolla Tweaks или vector-cli scope add).",
                detail = when {
                    !vec.reachable -> "Vector недоступен: список scope не прочитан"
                    granted.isEmpty() -> "Список scope пуст"
                    else -> "Выданы: ${granted.joinToString(", ")}"
                },
            )
        }
    }

    private fun targetCheck(
        id: String,
        title: String,
        label: String,
        pkg: String,
        vec: VectorSnapshot,
    ): HealthCheck {
        if (pkg !in vec.scopes) {
            return HealthCheck(
                id = id,
                title = title,
                status = CheckStatus.WARN,
                summary = "Scope не выдан: $pkg",
                guidance = "Выдайте scope $pkg в Kolla Tweaks (кнопка «Выдать scope»).",
            )
        }
        val target = vec.target(pkg)
        if (vec.bound && vec.isLoadedIn(pkg)) {
            return HealthCheck(
                id = id,
                title = title,
                status = CheckStatus.PASS,
                summary = "Модуль загружен в $label (versionCode ${target?.loadedVersionCode ?: 0L})",
            )
        }
        if (!vec.bound) {
            return HealthCheck(
                id = id,
                title = title,
                status = CheckStatus.WARN,
                summary = "Scope выдан; перезапустите $label после включения модуля",
                guidance = "Перезапустите $label в Root-инструментах.",
            )
        }
        val detail = if (target == null) {
            "Процесс $pkg не найден среди запущенных целей Vector"
        } else {
            "state=${target.state}, loadedVersionCode=${target.loadedVersionCode}, pid=${target.pid}"
        }
        return HealthCheck(
            id = id,
            title = title,
            status = CheckStatus.WARN,
            summary = "$label перезапустится, чтобы загрузить модуль",
            guidance = "Перезапустите $label в Root-инструментах.",
            detail = detail,
        )
    }

    // ------------------------------------------------------------------ per-feature checks

    private fun orderedFeatures(features: Map<String, FeatureState>): List<FeatureState> {
        val order = KollaCatalog.features.withIndex().associate { (idx, spec) -> spec.id to idx }
        return features.values.sortedBy { order[it.id] ?: Int.MAX_VALUE }
    }

    private fun featureCheck(st: FeatureState): HealthCheck {
        val title = KollaCatalog.feature(st.id)?.title ?: st.id
        val checkTitle = "Твик «$title»"
        val id = "feature_${st.id}"
        val detail = featureDetail(st)
        val errorText = st.error?.takeIf { it.isNotBlank() }

        if (errorText != null || st.rollbackFailed) {
            val summary = when {
                errorText != null && st.rollbackFailed -> "$errorText Откат не удался."
                errorText != null -> errorText
                else -> "Не удалось выполнить откат: изменения могли остаться в системе."
            }
            return HealthCheck(
                id = id,
                title = "$checkTitle: ошибка",
                status = CheckStatus.FAIL,
                summary = summary,
                guidance = "Откройте твик и выполните откат; подробности — в журнале.",
                detail = detail,
            )
        }

        val pending = st.pendingRestart
        if (st.enabled && pending != null) {
            return HealthCheck(
                id = id,
                title = checkTitle,
                status = CheckStatus.WARN,
                summary = "Ждёт перезапуска: ${pending.label.ifBlank { "перезапуск" }}",
                guidance = restartGuidance(pending),
                detail = detail,
            )
        }
        if (st.enabled && st.applied) {
            return HealthCheck(
                id = id,
                title = checkTitle,
                status = CheckStatus.PASS,
                summary = "Включён и проверен",
                detail = detail,
            )
        }
        if (st.enabled && st.unavailable != null) {
            return HealthCheck(
                id = id,
                title = "$checkTitle: не активен",
                status = CheckStatus.WARN,
                summary = "Конфигурация сохранена, но не активна: ${st.unavailable}",
                guidance = unavailableGuidance(st.unavailableAction),
                detail = detail,
            )
        }
        if (st.enabled) {
            return HealthCheck(
                id = id,
                title = checkTitle,
                status = CheckStatus.WARN,
                summary = "Включён, но не подтверждён",
                guidance = "Проверьте твик после перезапуска цели или выполните откат.",
                detail = detail,
            )
        }
        if (st.applied) {
            return HealthCheck(
                id = id,
                title = checkTitle,
                status = CheckStatus.WARN,
                summary = "Выключен, но изменения ещё активны",
                guidance = "Выполните откат твика, чтобы вернуть исходное состояние.",
                detail = detail,
            )
        }
        return HealthCheck(
            id = id,
            title = checkTitle,
            status = CheckStatus.PASS,
            summary = "Выключен",
            detail = detail,
        )
    }

    private fun featureDetail(st: FeatureState): String? {
        val parts = ArrayList<String>()
        if (st.detail.isNotEmpty()) {
            parts += st.detail.joinToString("; ") { "${it.first}: ${it.second}" }
        }
        st.lastTxId?.takeIf { it.isNotBlank() }?.let { parts += "Транзакция: $it" }
        st.residual?.takeIf { it.isNotBlank() }?.let { parts += it }
        return parts.joinToString("\n").takeIf { it.isNotBlank() }
    }

    private fun restartGuidance(target: RestartTarget): String = when (target) {
        RestartTarget.SYSTEM_UI -> "Перезапустите System UI в Root-инструментах."
        RestartTarget.GAMECUBE -> "Перезапустите GameCube в Root-инструментах."
        RestartTarget.SOFT_REBOOT -> "Выполните мягкую перезагрузку в Root-инструментах."
        RestartTarget.NONE -> "Перезапустите устройство, чтобы применить изменения."
    }

    private fun unavailableGuidance(action: UnavailableAction): String? = when (action) {
        UnavailableAction.GRANT_ROOT -> ROOT_GUIDANCE
        UnavailableAction.OPEN_VECTOR -> VECTOR_GUIDANCE
        UnavailableAction.GRANT_SCOPES -> "Выдайте недостающие scope в Kolla Tweaks (кнопка «Выдать scope»)."
        UnavailableAction.NONE -> "Проверьте условия доступности твика и журнал."
    }

    private companion object {
        const val SCOPE_SYSTEM_UI = "com.android.systemui"
        const val SCOPE_GAMECUBE = "com.vivo.gamecube"
        const val LABEL_SYSTEM_UI = "System UI"
        const val LABEL_GAMECUBE = "GameCube"
        const val ROOT_GUIDANCE =
            "Запустите временный Root и выдайте доступ com.kolla.tweaks в KernelSU Manager → Суперпользователь."
        const val VECTOR_GUIDANCE =
            "Установите и запустите Vector (LSPosed); после временного Root запустите vectord (OneTap Root / service.sh)."
        const val CLI_ONLY_GUIDANCE =
            "Scope и включение работают через CLI; горячая перезагрузка и список целей недоступны, перезапускайте System UI вручную."
        const val MODULE_GUIDANCE =
            "Нажмите «Выдать scope» в Kolla Tweaks или включите модуль в Vector Manager."
    }
}
