package com.kolla.tweaks

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class AodStatus(
    val rootActive: Boolean = false,
    val fullAodProp: Boolean = false,
    val fullScreenAodEnabled: Boolean = false,
    val dozeAlwaysOn: Boolean = false,
    val panelFullScreenEnable: Boolean? = null,
    val error: String? = null,
) {
    val fullAodActive: Boolean get() = fullScreenAodEnabled && fullAodProp
}

sealed interface ActionOutcome {
    data class Success(val message: String, val output: String = "") : ActionOutcome
    data class Failure(val message: String, val output: String = "") : ActionOutcome
}

private data class ShellOut(val ok: Boolean, val output: String, val exitCode: Int)

/** Executes the personal tweaks through a root shell (`su -c`). */
class TweaksController {

    suspend fun readStatus(): AodStatus = withContext(Dispatchers.IO) {
        val script = """
            echo "uid=$(id -u 2>/dev/null)"
            echo "prop=$(getprop ro.vivo.keyguard_full_aod.enable 2>/dev/null)"
            echo "full=$(settings get secure full_screen_aod_enabled 2>/dev/null)"
            echo "doze=$(settings get secure doze_always_on 2>/dev/null)"
            echo "panel=$(cat /sys/lcm/aod_disp_info 2>/dev/null | tr '\n' ' ')"
        """.trimIndent()
        val result = runSu(script, timeoutSec = 12)
        val lines = result.output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val uid = valueOf(lines, "uid")
        if (uid != "0") {
            return@withContext AodStatus(
                rootActive = false,
                error = "Нет root. Выдайте root приложению com.kolla.tweaks в KernelSU Manager → Суперпользователь или в OneTap Root → Модули → Root-доступ приложений.",
            )
        }
        val panel = valueOf(lines, "panel").orEmpty()
        val panelFull = Regex("full_screen_enable=(\\d)").find(panel)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { it == 1 }
        AodStatus(
            rootActive = true,
            fullAodProp = valueOf(lines, "prop") == "1",
            fullScreenAodEnabled = valueOf(lines, "full") == "1",
            dozeAlwaysOn = valueOf(lines, "doze") == "1",
            panelFullScreenEnable = panelFull,
        )
    }

    /**
     * Enables native full-screen AOD: sets `full_screen_aod_enabled=1`, sets the read-only
     * `ro.vivo.keyguard_full_aod.enable=1` before system_server starts (soft reboot), marks the
     * current boot, kills stale Vector/Zygisk daemons and performs `ksud soft-reboot`.
     */
    suspend fun enableFullAod(): ActionOutcome = withContext(Dispatchers.IO) {
        val script = """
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
        val result = runSu(script, timeoutSec = 25)
        when {
            result.output.contains("AOD_PROP_FAILED") ->
                ActionOutcome.Failure("Не удалось выставить ro.vivo.keyguard_full_aod.enable", result.output)
            result.output.contains("AOD_SOFT_REBOOT") || result.ok ->
                ActionOutcome.Success("Fullscreen AOD включён. Мягкая перезагрузка запущена (~20–40 с).", result.output)
            else ->
                ActionOutcome.Failure(
                    if (result.output.isBlank()) "Команда не выполнена (exit ${result.exitCode})" else "Ошибка выполнения",
                    result.output,
                )
        }
    }

    /** Disables the full-screen AOD setting immediately (the ro prop stays until cold reboot). */
    suspend fun disableFullAod(): ActionOutcome = withContext(Dispatchers.IO) {
        val script = """
            settings put secure full_screen_aod_enabled 0
            settings put secure doze_always_on 0
            echo "AOD_DISABLED full=${'$'}(settings get secure full_screen_aod_enabled) doze=${'$'}(settings get secure doze_always_on)"
        """.trimIndent()
        val result = runSu(script, timeoutSec = 12)
        if (result.ok && result.output.contains("AOD_DISABLED")) {
            ActionOutcome.Success("Fullscreen AOD выключен (prop сбросится после холодной перезагрузки).", result.output)
        } else {
            ActionOutcome.Failure("Не удалось выключить Fullscreen AOD", result.output)
        }
    }

    private fun runSu(script: String, timeoutSec: Long): ShellOut {
        return try {
            val process = ProcessBuilder("su", "-c", script)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            val pump = Thread {
                runCatching {
                    process.inputStream.bufferedReader().use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            synchronized(output) { output.append(line).append('\n') }
                            line = reader.readLine()
                        }
                    }
                }
            }
            pump.isDaemon = true
            pump.start()
            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                ShellOut(false, output.toString() + "\n[timeout ${timeoutSec}s]", -1)
            } else {
                pump.join(800)
                ShellOut(process.exitValue() == 0, output.toString(), process.exitValue())
            }
        } catch (t: Throwable) {
            ShellOut(false, t.message ?: t.javaClass.simpleName, -1)
        }
    }

    private fun valueOf(lines: List<String>, key: String): String? =
        lines.firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
}
