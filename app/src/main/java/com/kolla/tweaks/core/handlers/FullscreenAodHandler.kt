package com.kolla.tweaks.core.handlers

import com.kolla.tweaks.core.PlanRow
import com.kolla.tweaks.core.ProbeResult
import com.kolla.tweaks.core.RootShell
import com.kolla.tweaks.core.ShellResult
import com.kolla.tweaks.core.TweakHandler
import com.kolla.tweaks.core.TweakPlan
import com.kolla.tweaks.core.VerifyResult
import com.kolla.tweaks.core.model.OperationResult
import com.kolla.tweaks.core.store.MetaStore
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import kotlinx.coroutines.CancellationException

/**
 * Root handler for Fullscreen AOD (iQOO Neo10 / OriginOS 7).
 *
 * The enable script is a verbatim port of the verified Kolla v1 `TweaksController.enableFullAod`
 * script:
 *  1. `settings put secure full_screen_aod_enabled 1`;
 *  2. ensures `ro.vivo.keyguard_full_aod.enable=1` via `setprop`, falling back to KernelSU's
 *     `resetprop` (`/data/adb/ksu/bin/resetprop` or `resetprop` from PATH);
 *  3. if the property still is not `1` prints `AOD_PROP_FAILED=<value>` and exits 3 (the handler
 *     self-restores `full_screen_aod_enabled` to 0);
 *  4. records the current boot id in `/data/local/tmp/.aod_ss_ready` (chmod 666), kills stale
 *     Vector/Zygisk daemons, waits 1 s, prints `AOD_READY …` and `AOD_SOFT_REBOOT`, then executes
 *     `ksud soft-reboot` (fallbacks `/data/adb/ksu/bin/ksud soft-reboot`, `kill -9 system_server`).
 *
 * Runtime state matrix (probe):
 *  - `full_screen_aod_enabled == 1 && prop == 1` → active (applied), unless the soft reboot that
 *    was just triggered has not replaced `system_server` yet → pending `SOFT_REBOOT`;
 *  - `full_screen_aod_enabled == 1 && prop != 1` → pending `SOFT_REBOOT`;
 *  - `full_screen_aod_enabled != 1` → inactive; when `prop == 1` the read-only property survives
 *    until a cold reboot and the residual note is reported:
 *    «Fullscreen AOD выключен. Свойство ro.vivo.keyguard_full_aod.enable=1 сбросится после полной
 *    перезагрузки устройства.»
 *
 * Rollback writes `full_screen_aod_enabled=0` and `doze_always_on=0` and verifies both read back 0
 * (the read-only property cannot be unset at runtime — residual note only).
 */
class FullscreenAodHandler(
    private val root: RootShell,
    private val meta: MetaStore,
) : TweakHandler {
    override val featureId: String = FeatureIds.FULLSCREEN_AOD

    /** Fallback used only when the old system_server pid could not be read before the reboot. */
    @Volatile
    private var justTriggeredSoftReboot: Boolean = false

    data class AodSnapshot(
        val rootActive: Boolean = false,
        val fullScreenAodEnabled: Boolean = false,
        val dozeAlwaysOn: Boolean = false,
        val fullAodProp: Boolean = false,
        val rawUid: String = "",
        val rawFull: String = "",
        val rawDoze: String = "",
        val rawProp: String = "",
        val panel: String = "",
        val systemServerPid: Long? = null,
        val output: String = "",
    ) {
        val fullAodActive: Boolean get() = fullScreenAodEnabled && fullAodProp
    }

    /** Reads the raw runtime facts through one root shell call (timeout 12 s). */
    suspend fun readSnapshot(): AodSnapshot = parseProbeOutput(safeRun(PROBE_SCRIPT, 12).output)

    override suspend fun probe(spec: FeatureSpec, saved: TweakConfig): ProbeResult {
        val snap = try {
            readSnapshot()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return ProbeResult(error = t.message ?: "Ошибка проверки Fullscreen AOD")
        }
        val detail = detailRows(snap)
        if (!snap.rootActive) {
            // Root shell unavailable (no root yet or the device is mid-reboot): keep a persisted
            // pending marker visible, never claim the tweak is active.
            return ProbeResult(
                applied = false,
                pendingRestart = meta.pendingRestart(featureId),
                residual = null,
                detail = detail,
            )
        }
        val persistedPending = meta.pendingRestart(featureId)
        val pendingPid = meta.pendingSsPid(featureId)
        val awaitingReboot = persistedPending == RestartTarget.SOFT_REBOOT &&
            snap.fullAodActive &&
            pendingPid != null &&
            snap.systemServerPid == pendingPid
        if (!awaitingReboot) justTriggeredSoftReboot = false
        return when {
            snap.fullAodActive && awaitingReboot -> ProbeResult(
                applied = false,
                pendingRestart = RestartTarget.SOFT_REBOOT,
                residual = RESIDUAL_NOTE,
                detail = detail,
            )
            snap.fullAodActive -> ProbeResult(
                applied = true,
                pendingRestart = null,
                residual = RESIDUAL_NOTE,
                detail = detail,
            )
            snap.fullScreenAodEnabled && !snap.fullAodProp -> ProbeResult(
                applied = false,
                pendingRestart = RestartTarget.SOFT_REBOOT,
                residual = null,
                detail = detail,
            )
            else -> ProbeResult(
                applied = false,
                pendingRestart = null,
                residual = if (snap.fullAodProp) RESIDUAL_NOTE else null,
                detail = detail,
            )
        }
    }

    override suspend fun planApply(
        spec: FeatureSpec,
        current: TweakConfig,
        target: TweakConfig,
        probe: ProbeResult,
    ): TweakPlan {
        val snap = safeSnapshot()
        val active = snap.rootActive
        val rows = listOf(
            PlanRow("full_screen_aod_enabled", if (active) rawOrUnset(snap.rawFull) else "—", "1"),
            PlanRow(PROP_KEY, if (active) rawOrUnset(snap.rawProp) else "—", "1"),
            PlanRow("Перезапуск", "—", "мягкая перезагрузка (~20–40 с)"),
        )
        return TweakPlan(
            title = "Включить «${spec.title}»",
            rows = rows,
            restart = RestartTarget.SOFT_REBOOT,
            summary = "Android мягко перезагрузится (~20–40 секунд). Root и Vector сохранятся.",
            riskNote = "Свойство $PROP_KEY сбросится только после полной перезагрузки устройства.",
        )
    }

    override suspend fun apply(spec: FeatureSpec, target: TweakConfig, plan: TweakPlan): OperationResult {
        justTriggeredSoftReboot = false
        val oldPid = readSystemServerPid()
        val result = safeRun(ENABLE_SCRIPT, TIMEOUT_ENABLE_SEC)
        return when {
            result.output.contains("AOD_PROP_FAILED") -> {
                // Self-restore the setting that was already written.
                safeRun("settings put secure full_screen_aod_enabled 0", 8)
                val value = result.output.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("AOD_PROP_FAILED=") }
                    ?.substringAfter('=')
                    .orEmpty()
                OperationResult(
                    ok = false,
                    message = "Не удалось выставить $PROP_KEY=1 (значение: ${value.ifBlank { "—" }}). Значения возвращены.",
                    log = result.output,
                )
            }
            result.output.contains("AOD_SOFT_REBOOT") || result.output.contains("AOD_READY") || result.ok -> {
                meta.setPendingRestart(featureId, RestartTarget.SOFT_REBOOT)
                meta.setPendingSsPid(featureId, oldPid)
                justTriggeredSoftReboot = true
                OperationResult(
                    ok = true,
                    message = "Fullscreen AOD включён. Мягкая перезагрузка запущена (~20–40 с).",
                    log = result.output,
                )
            }
            else -> OperationResult(
                ok = false,
                message = if (result.output.isBlank()) {
                    "Команда не выполнена (exit ${result.exitCode})"
                } else {
                    "Ошибка выполнения: ${result.output.trim().take(300)}"
                },
                log = result.output,
            )
        }
    }

    override suspend fun verifyApplied(spec: FeatureSpec, target: TweakConfig): VerifyResult {
        val snap = safeSnapshot()
        val detail = detailRows(snap)
        if (!snap.rootActive) {
            // While the soft reboot is in progress root may be briefly unavailable.
            return if (meta.pendingRestart(featureId) == RestartTarget.SOFT_REBOOT) {
                VerifyResult(true, RestartTarget.SOFT_REBOOT, "Мягкая перезагрузка выполняется…", detail)
            } else {
                VerifyResult(false, null, "Нет Root для проверки состояния Fullscreen AOD.", detail)
            }
        }
        val persistedPending = meta.pendingRestart(featureId)
        val pendingPid = meta.pendingSsPid(featureId)
        val samePid = pendingPid != null && snap.systemServerPid != null && pendingPid == snap.systemServerPid
        val awaitingReboot = persistedPending == RestartTarget.SOFT_REBOOT &&
            snap.fullAodActive &&
            (samePid || (pendingPid == null && justTriggeredSoftReboot))
        if (!awaitingReboot) justTriggeredSoftReboot = false
        return when {
            snap.fullAodActive && awaitingReboot -> VerifyResult(
                ok = true,
                pendingRestart = RestartTarget.SOFT_REBOOT,
                message = "Изменения записаны. Ожидается мягкая перезагрузка Android (~20–40 с).",
                detail = detail,
            )
            snap.fullAodActive -> VerifyResult(
                ok = true,
                pendingRestart = null,
                message = "Fullscreen AOD активен.",
                detail = detail,
            )
            snap.fullScreenAodEnabled && !snap.fullAodProp -> VerifyResult(
                ok = true,
                pendingRestart = RestartTarget.SOFT_REBOOT,
                message = "Настройка записана. Свойство применится после мягкой перезагрузки.",
                detail = detail,
            )
            else -> VerifyResult(
                ok = false,
                pendingRestart = null,
                message = "Fullscreen AOD не активен (full_screen_aod_enabled=${rawOrUnset(snap.rawFull)}, prop=${rawOrUnset(snap.rawProp)}).",
                detail = detail,
            )
        }
    }

    override suspend fun planRollback(
        spec: FeatureSpec,
        current: TweakConfig,
        probe: ProbeResult,
    ): TweakPlan {
        val snap = safeSnapshot()
        val active = snap.rootActive
        val rows = buildList {
            add(PlanRow("full_screen_aod_enabled", if (active) rawOrUnset(snap.rawFull) else "—", "0"))
            add(PlanRow("doze_always_on", if (active) rawOrUnset(snap.rawDoze) else "—", "0"))
            if (snap.fullAodProp) {
                add(PlanRow(PROP_KEY, "1", "останется 1 до полной перезагрузки"))
            }
        }
        return TweakPlan(
            title = "Откатить «${spec.title}»",
            rows = rows,
            restart = RestartTarget.NONE,
            summary = "Настройки full_screen_aod_enabled и doze_always_on вернутся к 0. Перезагрузка не требуется.",
            riskNote = if (snap.fullAodProp) RESIDUAL_NOTE else null,
        )
    }

    override suspend fun rollback(spec: FeatureSpec, target: TweakConfig, plan: TweakPlan): OperationResult {
        val result = safeRun(ROLLBACK_SCRIPT, TIMEOUT_ROLLBACK_SEC)
        return if (result.ok && result.output.contains("AOD_DISABLED")) {
            meta.setPendingRestart(featureId, null)
            meta.setPendingSsPid(featureId, null)
            justTriggeredSoftReboot = false
            OperationResult(true, "Fullscreen AOD выключен.", result.output)
        } else {
            OperationResult(
                ok = false,
                message = "Не удалось выключить Fullscreen AOD. ${result.output.trim().take(300)}".trim(),
                log = result.output,
            )
        }
    }

    override suspend fun verifyRollback(spec: FeatureSpec): VerifyResult {
        val snap = safeSnapshot()
        val detail = detailRows(snap)
        if (!snap.rootActive) {
            return VerifyResult(false, null, "Нет Root для проверки отката Fullscreen AOD.", detail)
        }
        return if (!snap.fullScreenAodEnabled && !snap.dozeAlwaysOn) {
            VerifyResult(true, null, "Fullscreen AOD выключен, настройки сброшены.", detail)
        } else {
            VerifyResult(
                ok = false,
                pendingRestart = null,
                message = "Настройки Fullscreen AOD не сброшены (full=${rawOrUnset(snap.rawFull)}, doze=${rawOrUnset(snap.rawDoze)}).",
                detail = detail,
            )
        }
    }

    // ------------------------------------------------------------------ internals

    private suspend fun safeSnapshot(): AodSnapshot = try {
        readSnapshot()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AodSnapshot(output = t.message.orEmpty())
    }

    private suspend fun readSystemServerPid(): Long? {
        val res = safeRun("pidof system_server", 5)
        return res.output.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull()
    }

    private suspend fun safeRun(script: String, timeoutSec: Long): ShellResult = try {
        root.run(script, timeoutSec)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        ShellResult(false, t.message ?: t.javaClass.simpleName)
    }

    private fun detailRows(snap: AodSnapshot): List<Pair<String, String>> {
        if (!snap.rootActive) {
            return listOf(
                "Root" to "недоступен",
                "full_screen_aod_enabled" to "—",
                "doze_always_on" to "—",
                PROP_KEY to "—",
            )
        }
        val rows = ArrayList<Pair<String, String>>()
        rows += "Root" to "uid=0"
        rows += "full_screen_aod_enabled" to rawOrUnset(snap.rawFull)
        rows += "doze_always_on" to rawOrUnset(snap.rawDoze)
        rows += PROP_KEY to rawOrUnset(snap.rawProp)
        val panelFull = Regex("full_screen_enable=(\\d)").find(snap.panel)?.groupValues?.getOrNull(1)
        rows += "AOD panel" to (if (panelFull != null) "full_screen_enable=$panelFull" else "—")
        snap.systemServerPid?.let { rows += "system_server pid" to it.toString() }
        return rows
    }

    companion object {
        const val RESIDUAL_NOTE: String =
            "Fullscreen AOD выключен. Свойство ro.vivo.keyguard_full_aod.enable=1 сбросится после полной перезагрузки устройства."
        const val PROP_KEY: String = "ro.vivo.keyguard_full_aod.enable"
        const val TIMEOUT_ENABLE_SEC: Long = 25
        const val TIMEOUT_ROLLBACK_SEC: Long = 12

        fun rawOrUnset(raw: String): String =
            if (raw.isBlank() || raw == "null") "не задано" else raw

        /** Parses `key=value` lines printed by [PROBE_SCRIPT]. Pure, unit-testable. */
        fun parseProbeOutput(output: String): AodSnapshot {
            val lines = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            fun valueOf(key: String): String? =
                lines.firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
            val uid = valueOf("uid").orEmpty()
            val prop = valueOf("prop").orEmpty()
            val full = valueOf("full").orEmpty()
            val doze = valueOf("doze").orEmpty()
            val panel = valueOf("panel").orEmpty()
            val sspid = valueOf("sspid")?.trim()?.split(Regex("\\s+"))
                ?.firstOrNull { it.isNotEmpty() }
                ?.toLongOrNull()
            return AodSnapshot(
                rootActive = uid == "0",
                fullScreenAodEnabled = full == "1",
                dozeAlwaysOn = doze == "1",
                fullAodProp = prop == "1",
                rawUid = uid,
                rawFull = full,
                rawDoze = doze,
                rawProp = prop,
                panel = panel,
                systemServerPid = sspid,
                output = output,
            )
        }

        /** Runtime probe script (extends the v1 readStatus script with the system_server pid). */
        val PROBE_SCRIPT: String = """
            echo "uid=${'$'}(id -u 2>/dev/null)"
            echo "prop=${'$'}(getprop ro.vivo.keyguard_full_aod.enable 2>/dev/null)"
            echo "full=${'$'}(settings get secure full_screen_aod_enabled 2>/dev/null)"
            echo "doze=${'$'}(settings get secure doze_always_on 2>/dev/null)"
            echo "panel=${'$'}(cat /sys/lcm/aod_disp_info 2>/dev/null | tr '\n' ' ')"
            echo "sspid=${'$'}(pidof system_server 2>/dev/null)"
        """.trimIndent()

        /**
         * Verbatim enable script from the verified Kolla v1 TweaksController.enableFullAod().
         * Must not be altered: the sequence (settings → setprop/resetprop → AOD_PROP_FAILED guard →
         * boot marker → kill stale daemons → sleep 1 → AOD_READY/AOD_SOFT_REBOOT → ksud soft-reboot)
         * is what was verified on the iQOO Neo10.
         */
        val ENABLE_SCRIPT: String = """
            settings put secure full_screen_aod_enabled 1
            old=${'$'}(getprop ro.vivo.keyguard_full_aod.enable)
            if [ "${'$'}old" != "1" ]; then
              setprop ro.vivo.keyguard_full_aod.enable 1 2>/dev/null
            fi
            if [ "${'$'}(getprop ro.vivo.keyguard_full_aod.enable)" != "1" ]; then
              if [ -x /data/adb/ksu/bin/resetprop ]; then
                /data/adb/ksu/bin/resetprop ro.vivo.keyguard_full_aod.enable 1 2>/dev/null
              elif command -v resetprop >/dev/null 2>&1; then
                resetprop ro.vivo.keyguard_full_aod.enable 1 2>/dev/null
              fi
            fi
            new=${'$'}(getprop ro.vivo.keyguard_full_aod.enable)
            if [ "${'$'}new" != "1" ]; then
              echo "AOD_PROP_FAILED=${'$'}new"
              exit 3
            fi
            boot_id=${'$'}(cat /proc/sys/kernel/random/boot_id 2>/dev/null)
            echo "${'$'}boot_id" > /data/local/tmp/.aod_ss_ready 2>/dev/null
            chmod 666 /data/local/tmp/.aod_ss_ready 2>/dev/null
            for n in vectord zygisk-ptrace64 zygiskd64; do
              p=${'$'}(pidof ${'$'}n)
              [ -n "${'$'}p" ] && kill -9 ${'$'}p 2>/dev/null
            done
            sleep 1
            echo "AOD_READY prop=${'$'}(getprop ro.vivo.keyguard_full_aod.enable) full=${'$'}(settings get secure full_screen_aod_enabled)"
            echo AOD_SOFT_REBOOT
            if [ -x /data/adb/ksud ]; then
              /data/adb/ksud soft-reboot
            elif [ -x /data/adb/ksu/bin/ksud ]; then
              /data/adb/ksu/bin/ksud soft-reboot
            else
              kill -9 ${'$'}(pidof system_server)
            fi
        """.trimIndent()

        /** Rollback script: disables full-screen AOD and always-on doze, prints the read-back. */
        val ROLLBACK_SCRIPT: String = """
            settings put secure full_screen_aod_enabled 0
            settings put secure doze_always_on 0
            echo "AOD_DISABLED full=${'$'}(settings get secure full_screen_aod_enabled) doze=${'$'}(settings get secure doze_always_on)"
        """.trimIndent()
    }
}
