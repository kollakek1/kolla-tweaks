package com.kolla.tweaks.core.vector

import android.content.Context
import android.os.Bundle
import com.kolla.tweaks.core.RootShell
import com.kolla.tweaks.core.ShellResult
import com.kolla.tweaks.core.model.OperationResult
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.core.model.VectorTargetInfo
import com.kolla.tweaks.feature.KollaCatalog
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Default [VectorRepository]: libxposed service binder (`XposedServiceHelper`) plus the root
 * `vector-cli` fallback, plus `logcat` as a fallback for the module log.
 *
 * - Binding: one listener is registered in [init]; [snapshot] mirrors the bound service (framework
 *   identity, scope, running targets) and the CLI state (status / `modules ls -e` / `scope ls`).
 * - CLI: `/data/adb/lspd/cli` or `/data/adb/modules/zygisk_vector/cli` is a shell script that must
 *   run as root. Vector v2.2 answers `--json` on every subcommand (see `Cli.kt`); plain-text output
 *   of older builds is parsed too. Output parsing lives in [VectorCliParser].
 * - Never throws: failures end up in [VectorSnapshot.errors] (deduped, at most 5) or in a short
 *   Russian [OperationResult] / log note.
 *
 * The implementation is safe to call from any coroutine dispatcher and from KollaContainer.
 */
class DefaultVectorRepository(
    context: Context,
    private val root: RootShell = RootShell(),
) : VectorRepository {

    private val appContext: Context = context.applicationContext ?: context
    private val ourPackage: String = runCatching { appContext.packageName }.getOrNull()
        ?.takeIf { PACKAGE_RE.matches(it) } ?: PACKAGE_NAME

    private val allowedScopes: List<String> =
        (KollaCatalog.RECOMMENDED_SCOPES + listOf(HOST_SYSTEM_UI, HOST_GAMECUBE)).distinct()

    private val _snapshot = MutableStateFlow(VectorSnapshot())
    override val snapshot: StateFlow<VectorSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var boundService: XposedService? = null
    override val service: XposedService? get() = boundService

    /** Serializes [refresh] / [grantScopes] so root shells never pile up. */
    private val opsMutex = Mutex()

    /** Guards read-modify-write of [_snapshot] between binder callbacks and suspend operations. */
    private val stateLock = Any()

    /** Own scope for reacting to binder callbacks (`onServiceBind` runs on a Binder thread). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                boundService = service
                // Publish `bound` right away: KollaContainer mirrors prefs and triggers a refresh
                // as soon as the snapshot flips to bound.
                updateSnapshot { it.copy(bound = true) }
                scope.launch {
                    applyServiceInfo(service)
                    refresh()
                }
            }

            override fun onServiceDied(service: XposedService) {
                if (boundService !== service) return
                boundService = null
                updateSnapshot {
                    it.copy(
                        bound = false,
                        frameworkName = null,
                        frameworkVersion = null,
                        apiVersion = null,
                        serviceScopes = emptyList(),
                        targets = emptyList(),
                    )
                }
            }
        })
    }

    // ------------------------------------------------------------------ VectorRepository

    override suspend fun refresh() {
        opsMutex.withLock { refreshLocked() }
    }

    override suspend fun grantScopes(scopes: List<String>): OperationResult {
        val requested = scopes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (requested.isEmpty()) {
            return OperationResult(false, "Не указаны scope для выдачи.")
        }
        val rejected = requested.filterNot { it in allowedScopes }
        if (rejected.isNotEmpty()) {
            val hint = if (rejected.any { !PACKAGE_RE.matches(it) }) {
                "Недопустимое имя пакета в scope."
            } else {
                "Этот scope не входит в список разрешённых."
            }
            return OperationResult(
                false,
                "Scope не разрешён: ${rejected.joinToString(", ")}. $hint Доступны: ${allowedScopes.joinToString(", ")}.",
            )
        }
        return opsMutex.withLock {
            try {
                // `scope add` appends rows (union-safe) and enables the module as a side effect
                // (ModuleDatabase.setModuleScope -> enableModule).
                val command = "scope add $ourPackage ${requested.joinToString(" ")}"
                val exec = runCli(command, timeoutSec = 15)
                val outcome = VectorCliParser.parseScopeAdd(exec.output)
                val ok = !exec.cliMissing && exec.ok && outcome.ok
                if (ok) {
                    refreshLocked()
                    OperationResult(
                        ok = true,
                        message = "Scope выдан: ${requested.joinToString(", ")}",
                        log = exec.output.trim(),
                    )
                } else {
                    val reason = when {
                        exec.cliMissing ->
                            "Vector CLI не найден. Установите и запустите Vector (LSPosed)."
                        looksLikeNoRoot(exec.output, exec.exitCode) ->
                            "нет доступа Root. Запустите временный Root и выдайте доступ $PACKAGE_NAME в KernelSU Manager."
                        exec.timedOut -> "vector-cli не ответил вовремя."
                        outcome.message != null -> "Vector CLI: ${outcome.message}"
                        !exec.ok -> "vector-cli завершился с кодом ${exec.exitCode}."
                        else -> "Vector CLI не подтвердил выдачу scope."
                    }
                    OperationResult(
                        ok = false,
                        message = "Не удалось выдать scope: $reason",
                        log = exec.output.trim(),
                    )
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                OperationResult(
                    ok = false,
                    message = "Не удалось выдать scope: ${t.message ?: "неизвестная ошибка"}.",
                    log = "",
                )
            }
        }
    }

    override suspend fun hotReload(): OperationResult {
        val svc = boundService
            ?: return OperationResult(
                false,
                "Vector не подключён: горячая перезагрузка недоступна. Перезапустите System UI вручную.",
            )
        return try {
            val api = snapshot.value.apiVersion ?: runCatching { svc.apiVersion }.getOrNull()
            if (api != null && api < XposedService.API_102) {
                return OperationResult(
                    false,
                    "Горячая перезагрузка требует Vector API 102 (подключён API $api). Перезапустите System UI вручную.",
                )
            }
            val targets: List<HookedTarget> = try {
                svc.runningTargets
            } catch (e: UnsupportedOperationException) {
                return OperationResult(
                    false,
                    "Vector не поддерживает горячую перезагрузку (нужен API 102). Перезапустите System UI вручную.",
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                return OperationResult(
                    false,
                    "Не удалось получить список целей Vector: ${friendlyError(t)}. Перезапустите System UI вручную.",
                )
            }
            if (targets.isEmpty()) {
                refresh()
                return OperationResult(true, "Нет запущенных целей с модулем")
            }

            // Submit every request first (the daemon runs them on its own executor) and then wait
            // for all callbacks under one shared 35 s deadline.
            val pending = targets.map { target ->
                val deferred = CompletableDeferred<HotReloadResult>()
                val callback = XposedService.HotReloadCallback { _, result ->
                    if (result != null) deferred.complete(result)
                }
                val submitError = try {
                    svc.hotReloadModule(target, Bundle(), callback)
                    null
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    t
                }
                PendingReload(target, deferred, submitError)
            }
            val deadlineNanos = System.nanoTime() + HOT_RELOAD_TIMEOUT_MS * 1_000_000L
            val outcomes = pending.map { p ->
                val error = p.submitError
                if (error != null) {
                    TargetOutcome(p.target, null, submitErrorText(error))
                } else {
                    val remainingMs = ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)
                    val result = withTimeoutOrNull(remainingMs) { p.deferred.await() }
                    TargetOutcome(
                        target = p.target,
                        result = result,
                        error = if (result == null) "нет ответа за ${HOT_RELOAD_TIMEOUT_MS / 1000} с" else null,
                    )
                }
            }
            val succeeded = outcomes.count { it.result?.status() == HotReloadResult.Status.SUCCEEDED }
            val total = targets.size
            val problems = outcomes.mapNotNull { it.problem() }
            val message = buildString {
                append("Перезагружено целей: $succeeded из $total")
                if (problems.isNotEmpty()) append(". ").append(problems.joinToString("; "))
            }
            refresh()
            OperationResult(
                ok = succeeded > 0,
                message = message,
                log = outcomes.joinToString("\n") { o ->
                    val status = o.result?.status()?.name ?: o.error ?: "NO_RESULT"
                    val detail = o.result?.message()?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                    "${o.target.processName} (pid ${o.target.pid}): $status$detail"
                },
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            OperationResult(false, "Ошибка горячей перезагрузки: ${friendlyError(t)}")
        }
    }

    override suspend fun fetchModuleLog(maxLines: Int): String {
        val limit = maxLines.coerceIn(1, MAX_LOG_LINES)
        return try {
            // 1) Vector module log through the root CLI ("log cat" dumps and exits).
            val cli = runCli("log cat", timeoutSec = 12)
            if (!cli.cliMissing && cli.ok && VectorCliParser.errorMessage(cli.output) == null) {
                val lines = VectorCliParser.lastNonEmptyLines(cli.output, limit)
                if (lines.isNotEmpty()) return lines.joinToString("\n")
            }
            // 2) logcat fallback: the module logs under "VectorContext" and "KollaTweaks".
            val logcat = try {
                root.run(LOGCAT_COMMAND, timeoutSec = 12)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                ShellResult(false, t.message ?: t.javaClass.simpleName, -1)
            }
            val lines = logcat.output.lineSequence()
                .map { it.trimEnd() }
                .filter { it.isNotBlank() && !it.startsWith("--------- ") }
                .toList()
                .takeLast(limit)
            if (lines.isNotEmpty()) return lines.joinToString("\n")
            when {
                logcat.timedOut -> "Лог модуля недоступен: logcat не ответил вовремя."
                !logcat.ok && logcat.output.isBlank() ->
                    "Лог модуля недоступен: нет доступа Root (нужен для vector-cli и logcat)."
                !logcat.ok -> "Лог модуля недоступен: logcat завершился с ошибкой."
                else -> "Лог модуля пуст: записей VectorContext и KollaTweaks пока нет."
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            "Лог модуля недоступен: ${t.message ?: "неизвестная ошибка"}."
        }
    }

    // ------------------------------------------------------------------ state refresh

    /** Re-reads the CLI first (slow, root) and the bound service last so `bound` stays truthful. */
    private suspend fun refreshLocked() {
        try {
            val errors = ArrayList<String>()
            val cli = readCliState(errors)
            val svc = boundService
            val info = withContext(Dispatchers.IO) { readService(svc, errors) }
            val built = VectorSnapshot(
                bound = svc != null,
                frameworkName = info.frameworkName,
                frameworkVersion = info.frameworkVersion ?: cli.frameworkVersion,
                apiVersion = info.apiVersion ?: cli.apiVersion,
                serviceScopes = info.scopes,
                cliAvailable = cli.available,
                cliScopes = cli.scopes,
                moduleEnabled = cli.moduleEnabled,
                targets = info.targets,
                errors = errors.distinct().take(MAX_ERRORS),
            )
            synchronized(stateLock) {
                val cur = _snapshot.value
                if (boundService === svc) {
                    _snapshot.value = built
                } else {
                    // The binder bound or died while the CLI was running: keep the live service
                    // fields from the callback and apply only CLI-derived data.
                    _snapshot.value = built.copy(
                        bound = cur.bound,
                        frameworkName = cur.frameworkName,
                        frameworkVersion = cur.frameworkVersion ?: built.frameworkVersion,
                        apiVersion = cur.apiVersion ?: built.apiVersion,
                        serviceScopes = cur.serviceScopes,
                        targets = cur.targets,
                    )
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val message = "Не удалось обновить состояние Vector: ${friendlyError(t)}"
            updateSnapshot { it.copy(errors = (it.errors + message).distinct().take(MAX_ERRORS)) }
        }
    }

    /** Reads service fields for a just-bound binder and publishes them before the CLI refresh. */
    private fun applyServiceInfo(target: XposedService) {
        val errors = ArrayList<String>()
        val info = readService(target, errors)
        synchronized(stateLock) {
            if (boundService !== target) return
            val cur = _snapshot.value
            _snapshot.value = cur.copy(
                bound = true,
                frameworkName = info.frameworkName,
                frameworkVersion = info.frameworkVersion,
                apiVersion = info.apiVersion,
                serviceScopes = info.scopes,
                targets = info.targets,
                errors = (errors + cur.errors).distinct().take(MAX_ERRORS),
            )
        }
    }

    private fun updateSnapshot(transform: (VectorSnapshot) -> VectorSnapshot) {
        synchronized(stateLock) { _snapshot.value = transform(_snapshot.value) }
    }

    private data class ServiceInfo(
        val frameworkName: String? = null,
        val frameworkVersion: String? = null,
        val apiVersion: Int? = null,
        val scopes: List<String> = emptyList(),
        val targets: List<VectorTargetInfo> = emptyList(),
    )

    private fun readService(svc: XposedService?, errors: MutableList<String>): ServiceInfo {
        if (svc == null) return ServiceInfo()
        val name: String
        val version: String
        val api: Int
        try {
            name = svc.frameworkName
            version = svc.frameworkVersion
            api = svc.apiVersion
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            errors.add("Служба Vector: ${friendlyError(t)}")
            return ServiceInfo()
        }
        var scopes: List<String> = emptyList()
        try {
            scopes = svc.scope.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            errors.add("Scope службы Vector: ${friendlyError(t)}")
        }
        var targets: List<VectorTargetInfo> = emptyList()
        if (api >= XposedService.API_102) {
            try {
                targets = svc.runningTargets.map { it.toInfo() }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                errors.add("Список целей Vector: ${friendlyError(t)}")
            }
        }
        return ServiceInfo(
            frameworkName = name,
            frameworkVersion = version,
            apiVersion = api,
            scopes = scopes,
            targets = targets,
        )
    }

    private fun HookedTarget.toInfo(): VectorTargetInfo = VectorTargetInfo(
        processName = this.processName,
        pid = this.pid,
        uid = this.uid,
        state = this.state?.name ?: "FAILED",
        loadedVersionCode = this.loadedVersionCode,
    )

    // ------------------------------------------------------------------ CLI

    private data class CliState(
        val available: Boolean = false,
        val frameworkVersion: String? = null,
        val apiVersion: Int? = null,
        val scopes: List<String> = emptyList(),
        val moduleEnabled: Boolean? = null,
    )

    private data class CliExecution(
        val ok: Boolean,
        val output: String,
        val exitCode: Int,
        val timedOut: Boolean,
        val cliMissing: Boolean,
        val jsonMode: Boolean = false,
    )

    private suspend fun readCliState(errors: MutableList<String>): CliState {
        val statusExec = runCli("status", timeoutSec = 10)
        if (statusExec.cliMissing) {
            errors.add("Vector CLI не найден: установите и запустите Vector (LSPosed)")
            return CliState()
        }
        val status = if (statusExec.ok) VectorCliParser.parseStatus(statusExec.output) else null
        if (status == null) {
            errors.add(describeCliFailure("status", statusExec))
            return CliState()
        }
        // `status` answered: the CLI is usable. Only then ask it about the module and scope.
        var moduleListed: Boolean? = null
        val modulesExec = runCli("modules ls -e", timeoutSec = 10)
        if (modulesExec.ok) {
            val rows = VectorCliParser.parseModules(modulesExec.output)
            if (rows != null) {
                moduleListed = rows.any { it.packageName == ourPackage && it.enabled != false }
            } else {
                errors.add("vector-cli modules ls: не удалось разобрать ответ")
            }
        } else {
            errors.add(describeCliFailure("modules ls", modulesExec))
        }

        var scopes: List<String> = emptyList()
        val scopeExec = runCli("scope ls $ourPackage", timeoutSec = 10)
        if (scopeExec.ok) {
            val rows = VectorCliParser.parseScope(scopeExec.output)
            if (rows != null) {
                scopes = rows.map { it.packageName }.filter { it.isNotBlank() }.distinct()
            } else {
                errors.add("vector-cli scope ls: не удалось разобрать ответ")
            }
        } else {
            errors.add(describeCliFailure("scope ls", scopeExec))
        }

        // `modules ls -e` is authoritative when it answered: disabling a module keeps its
        // scope rows, so a non-empty scope must not mask a disabled module.
        val enabled: Boolean? = when {
            moduleListed != null -> moduleListed
            scopes.isNotEmpty() -> true
            else -> null
        }
        return CliState(
            available = true,
            frameworkVersion = status.frameworkVersion,
            apiVersion = status.apiVersion,
            scopes = scopes,
            moduleEnabled = enabled,
        )
    }

    /**
     * Runs one CLI subcommand with `--json` first. If the installed CLI does not know `--json`
     * (older Vector builds), the same command is retried without it and parsed from plain text.
     */
    private suspend fun runCli(args: String, timeoutSec: Long = 12): CliExecution {
        val json = runCliRaw("--json $args", timeoutSec)
        if (json.cliMissing) return json
        if (VectorCliParser.isJsonOutput(json.output)) return json.copy(jsonMode = true)
        if (looksLikeUnknownJsonOption(json.output)) {
            return runCliRaw(args, timeoutSec)
        }
        return json
    }

    private suspend fun runCliRaw(commandLine: String, timeoutSec: Long): CliExecution {
        val paths = CLI_PATHS.joinToString(" ") { "'$it'" }
        val script = "for p in $paths; do " +
            "if [ -f \"\$p\" ]; then exec sh \"\$p\" $commandLine; fi; " +
            "done; echo '$NO_CLI_MARKER'; exit 127"
        val res = try {
            root.run(script, timeoutSec)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            ShellResult(false, t.message ?: t.javaClass.simpleName, -1)
        }
        val raw = res.output.trim()
        val missing = raw.contains(NO_CLI_MARKER)
        val cleaned = if (missing) raw.replace(NO_CLI_MARKER, "").trim() else raw
        return CliExecution(
            ok = res.ok && !missing,
            output = cleaned,
            exitCode = res.exitCode,
            timedOut = res.timedOut,
            cliMissing = missing,
        )
    }

    private fun describeCliFailure(command: String, exec: CliExecution): String {
        if (exec.cliMissing) return "Vector CLI не найден: установите и запустите Vector (LSPosed)"
        if (exec.timedOut) return "vector-cli $command: превышено время ожидания"
        if (looksLikeNoRoot(exec.output, exec.exitCode)) {
            return "vector-cli $command: нет доступа Root (выдайте Root приложению $PACKAGE_NAME)"
        }
        val parsed = VectorCliParser.errorMessage(exec.output)
        if (parsed != null) return "vector-cli $command: ${parsed.take(200)}"
        if (!exec.ok) return "vector-cli $command: код выхода ${exec.exitCode}"
        return "vector-cli $command: неожиданный формат ответа"
    }

    private fun looksLikeUnknownJsonOption(output: String): Boolean {
        val lower = output.lowercase()
        return (lower.contains("unknown option") || lower.contains("unmatched argument")) &&
            lower.contains("json")
    }

    private fun looksLikeNoRoot(output: String, exitCode: Int): Boolean {
        val lower = output.lowercase()
        if (lower.contains("must run as root") || lower.contains("permission denied") ||
            lower.contains("su: ") || lower.contains("cannot run program") ||
            lower.contains("not allowed")
        ) {
            return true
        }
        return output.isBlank() && exitCode != 0
    }

    // ------------------------------------------------------------------ hot reload helpers

    private data class PendingReload(
        val target: HookedTarget,
        val deferred: CompletableDeferred<HotReloadResult>,
        val submitError: Throwable?,
    )

    private data class TargetOutcome(
        val target: HookedTarget,
        val result: HotReloadResult?,
        val error: String?,
    ) {
        fun problem(): String? {
            val err = error
            if (err != null) return "${target.processName}: $err"
            val r = result ?: return "${target.processName}: нет ответа"
            val message = r.message()?.takeIf { it.isNotBlank() }
            return when (r.status()) {
                HotReloadResult.Status.SUCCEEDED -> null
                HotReloadResult.Status.FAILED ->
                    "${target.processName}: ${message ?: "модуль отклонил перезагрузку"}"
                HotReloadResult.Status.UNSUPPORTED ->
                    "${target.processName}: не поддерживается" + (message?.let { " ($it)" } ?: "")
                HotReloadResult.Status.IN_PROGRESS ->
                    "${target.processName}: уже перезагружается"
                HotReloadResult.Status.PROCESS_DIED ->
                    "${target.processName}: процесс завершился"
                else -> "${target.processName}: ${r.status()}" + (message?.let { " ($it)" } ?: "")
            }
        }
    }

    private fun submitErrorText(t: Throwable): String = when (t) {
        is UnsupportedOperationException -> "не поддерживается (нужен API 102)"
        is SecurityException -> "цель недоступна${t.message?.let { ": $it" } ?: ""}"
        is XposedService.ServiceException -> "служба Vector не отвечает"
        else -> t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
    }

    private fun friendlyError(t: Throwable): String = when (t) {
        is XposedService.ServiceException -> "служба не отвечает (binder недоступен)"
        else -> t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
    }

    companion object {
        const val PACKAGE_NAME = "com.kolla.tweaks"
        const val HOST_SYSTEM_UI = "com.android.systemui"
        const val HOST_GAMECUBE = "com.vivo.gamecube"

        /** Where Vector installs its CLI script (in copy order). */
        val CLI_PATHS: List<String> = listOf(
            "/data/adb/lspd/cli",
            "/data/adb/modules/zygisk_vector/cli",
        )

        private const val MAX_ERRORS = 5
        private const val MAX_LOG_LINES = 5000
        private const val HOT_RELOAD_TIMEOUT_MS = 35_000L
        private const val NO_CLI_MARKER = "__KOLLA_VECTOR_CLI_NOT_FOUND__"
        private const val LOGCAT_COMMAND = "logcat -d -t 600 -s VectorContext:V KollaTweaks:V"
        private val PACKAGE_RE = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*")
    }
}

// ============================================================================================
// CLI output parsing (pure JVM, unit-tested in VectorCliParserTest)
// ============================================================================================

/** One `vector-cli status` answer (`CliHandler.handleStatus`). */
internal data class CliStatusInfo(
    val frameworkVersion: String? = null,
    val versionCode: Long? = null,
    val apiVersion: Int? = null,
    val enabledModules: Int? = null,
    val statusNotification: Boolean? = null,
)

/** One row of `vector-cli modules ls [-e]`. */
internal data class CliModuleRow(
    val packageName: String,
    val uid: Int? = null,
    val enabled: Boolean? = null,
)

/** One row of `vector-cli scope ls <pkg>`. */
internal data class CliScopeRow(
    val packageName: String,
    val userId: Int? = null,
)

/** Outcome of `vector-cli scope add <pkg> <apps...>`. */
internal data class CliActionOutcome(
    val ok: Boolean,
    val message: String? = null,
    /** True when the output was understood as a CLI answer (success or refusal). */
    val parsed: Boolean = false,
)

/**
 * Parser for Vector v2.2 CLI output. Handles both the `--json` envelope
 * (`CliResponse(success, data, error, isFdAttached)` printed by Gson) and the plain-text format of
 * `OutputFormatter` (ASCII tables for lists, `key: value` for maps, `Error: ...` on failure).
 */
internal object VectorCliParser {

    private val COLUMN_GAP = Regex("\\s{2,}")
    private val SINGLE_GAP = Regex("\\s+")

    // ------------------------------------------------------------------ envelope / errors

    fun isJsonOutput(output: String): Boolean = envelope(output) != null

    /** Human-readable failure text from a CLI answer, or null when the answer is a success. */
    fun errorMessage(output: String): String? {
        val env = envelope(output)
        if (env != null) {
            if (env.optBoolean("success", false)) return null
            return env.stringOrNull("error")?.takeIf { it.isNotBlank() } ?: "Vector CLI вернул ошибку"
        }
        val lines = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        for (line in lines) {
            if (line.startsWith("Error:", ignoreCase = true)) {
                return line.substring(6).trim().ifEmpty { line }
            }
        }
        for (line in lines) {
            val lower = line.lowercase()
            if (lower.contains("socket file not found") || lower.contains("socket failure") ||
                lower.contains("permission denied") || lower.contains("must run as root") ||
                lower.contains("no vector module path found") || lower.startsWith("su:") ||
                lower.contains("unknown option") || lower.contains("unmatched argument")
            ) {
                return line
            }
        }
        return null
    }

    // ------------------------------------------------------------------ status

    fun parseStatus(output: String): CliStatusInfo? {
        val env = envelope(output)
        if (env != null) {
            if (!env.optBoolean("success", false)) return null
            val data = env.optJSONObject("data") ?: return null
            return CliStatusInfo(
                frameworkVersion = data.stringOrNull("Framework Version"),
                versionCode = data.longOrNull("Version Code"),
                apiVersion = data.intOrNull("API Version"),
                enabledModules = data.intOrNull("Enabled Modules"),
                statusNotification = data.booleanOrNull("Status Notification"),
            )
        }
        val values = LinkedHashMap<String, String>()
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("Error:", ignoreCase = true)) return null
            val sep = line.indexOf(':')
            if (sep <= 0) continue
            val key = line.substring(0, sep).trim().lowercase()
            val value = line.substring(sep + 1).trim()
            if (key.isNotEmpty() && key !in values) values[key] = value
        }
        val version = values["framework version"]
        val api = values["api version"]
        if (version == null && api == null) return null
        return CliStatusInfo(
            frameworkVersion = version?.takeIf { it.isNotEmpty() },
            versionCode = values["version code"]?.toLongOrNull(),
            apiVersion = api?.toIntOrNull(),
            enabledModules = values["enabled modules"]?.toIntOrNull(),
            statusNotification = values["status notification"]?.lowercase()?.toBooleanStrictOrNull(),
        )
    }

    // ------------------------------------------------------------------ modules

    fun parseModules(output: String): List<CliModuleRow>? {
        val env = envelope(output)
        if (env != null) {
            if (!env.optBoolean("success", false)) return null
            if (env.isNull("data")) return emptyList()
            val data = env.optJSONArray("data") ?: return null
            val rows = ArrayList<CliModuleRow>(data.length())
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val pkg = obj.stringOrNull("PACKAGE") ?: obj.stringOrNull("package") ?: continue
                val status = (obj.stringOrNull("STATUS") ?: obj.stringOrNull("status"))?.lowercase()
                rows.add(
                    CliModuleRow(
                        packageName = pkg,
                        uid = obj.intOrNull("UID") ?: obj.intOrNull("uid"),
                        enabled = status?.let { it == "enabled" || it == "true" },
                    )
                )
            }
            return rows
        }
        val table = parseTable(output)
        if (table != null) {
            return table.mapNotNull { row ->
                val pkg = (row["PACKAGE"] ?: row["APP_PACKAGE"])?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val status = row["STATUS"]?.lowercase()
                CliModuleRow(
                    packageName = pkg,
                    uid = row["UID"]?.toIntOrNull(),
                    enabled = status?.let { it == "enabled" || it == "true" },
                )
            }
        }
        if (isNoRecords(output)) return emptyList()
        return null
    }

    /**
     * True when [packageName] is reported enabled. Call with `modules ls -e`: a missing row means
     * "not enabled" because the command answered. Null when the output cannot be parsed.
     */
    fun isModuleEnabled(output: String, packageName: String): Boolean? {
        val rows = parseModules(output) ?: return null
        val row = rows.firstOrNull { it.packageName == packageName } ?: return false
        return row.enabled ?: true
    }

    // ------------------------------------------------------------------ scope

    fun parseScope(output: String): List<CliScopeRow>? {
        val env = envelope(output)
        if (env != null) {
            if (!env.optBoolean("success", false)) return null
            if (env.isNull("data")) return emptyList()
            val data = env.optJSONArray("data") ?: return null
            val rows = ArrayList<CliScopeRow>(data.length())
            for (i in 0 until data.length()) {
                when (val item = data.opt(i)) {
                    is JSONObject -> {
                        val pkg = item.stringOrNull("APP_PACKAGE")
                            ?: item.stringOrNull("PACKAGE")
                            ?: item.stringOrNull("package")
                        if (pkg != null) {
                            val userId = item.intOrNull("USER_ID")
                                ?: item.intOrNull("userId")
                                ?: item.intOrNull("user_id")
                            rows.add(CliScopeRow(pkg, userId))
                        }
                    }
                    is String -> {
                        val pkg = item.trim()
                        if (pkg.isNotEmpty()) rows.add(CliScopeRow(pkg))
                    }
                }
            }
            return rows
        }
        val table = parseTable(output)
        if (table != null) {
            return table.mapNotNull { row ->
                val pkg = (row["APP_PACKAGE"] ?: row["PACKAGE"])?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val userId = (row["USER_ID"] ?: row["USERID"])?.toIntOrNull()
                CliScopeRow(pkg, userId)
            }
        }
        if (isNoRecords(output)) return emptyList()
        return null
    }

    // ------------------------------------------------------------------ scope add

    fun parseScopeAdd(output: String): CliActionOutcome {
        val env = envelope(output)
        if (env != null) {
            if (env.optBoolean("success", false)) {
                return CliActionOutcome(
                    ok = true,
                    message = env.stringOrNull("data") ?: "Scope выдан",
                    parsed = true,
                )
            }
            return CliActionOutcome(
                ok = false,
                message = env.stringOrNull("error") ?: "Vector CLI вернул ошибку",
                parsed = true,
            )
        }
        val error = errorMessage(output)
        if (error != null) return CliActionOutcome(ok = false, message = error, parsed = true)
        val success = output.lineSequence().map { it.trim() }
            .firstOrNull { it.startsWith("Successfully", ignoreCase = true) }
        if (success != null) return CliActionOutcome(ok = true, message = success, parsed = true)
        val raw = output.trim().take(300)
        return CliActionOutcome(ok = false, message = raw.ifEmpty { null }, parsed = false)
    }

    // ------------------------------------------------------------------ log helpers

    /** Last [maxLines] non-blank lines of [output], in their original order. */
    fun lastNonEmptyLines(output: String, maxLines: Int): List<String> {
        if (maxLines <= 0) return emptyList()
        val lines = output.lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() }.toList()
        return if (lines.size <= maxLines) lines else lines.takeLast(maxLines)
    }

    // ------------------------------------------------------------------ internals

    private fun isNoRecords(output: String): Boolean =
        output.lineSequence().any {
            it.trim().trimEnd('.').equals("No records found", ignoreCase = true)
        }

    /**
     * Parses the ASCII table printed by `OutputFormatter.printTable`: uppercased header, a line of
     * dashes, then rows whose columns are separated by at least two spaces.
     */
    private fun parseTable(output: String): List<Map<String, String>>? {
        val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        if (lines.any { it.startsWith("Error:", ignoreCase = true) }) return null
        val sepIndex = lines.indexOfFirst { line -> line.length >= 3 && line.all { it == '-' } }
        if (sepIndex <= 0) return null
        val headers = lines[sepIndex - 1].split(COLUMN_GAP).map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        if (headers.isEmpty()) return null
        val rows = ArrayList<Map<String, String>>()
        for (i in sepIndex + 1 until lines.size) {
            val line = lines[i]
            if (line.length >= 3 && line.all { it == '-' }) continue
            var cells = line.split(COLUMN_GAP).map { it.trim() }
            if (cells.size < headers.size) {
                val singles = line.split(SINGLE_GAP).map { it.trim() }
                if (singles.size == headers.size) cells = singles
            }
            if (cells.size < headers.size) continue
            val row = LinkedHashMap<String, String>()
            headers.forEachIndexed { idx, header -> row[header] = cells.getOrElse(idx) { "" } }
            rows.add(row)
        }
        return rows
    }

    private fun findJsonObject(output: String): JSONObject? {
        val text = output.trim()
        var start = text.indexOf('{')
        while (start >= 0) {
            val tail = text.substring(start)
            runCatching { JSONObject(tail) }.getOrNull()?.let { return it }
            val lastBrace = tail.lastIndexOf('}')
            if (lastBrace > 0) {
                runCatching { JSONObject(tail.substring(0, lastBrace + 1)) }.getOrNull()?.let { return it }
            }
            start = text.indexOf('{', start + 1)
        }
        return null
    }

    /** The JSON envelope printed by `vector-cli --json` (always carries a `success` flag). */
    private fun envelope(output: String): JSONObject? {
        val obj = findJsonObject(output) ?: return null
        return obj.takeIf { it.has("success") }
    }

    private fun JSONObject.stringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val v = opt(key) ?: return null
        val s = if (v is String) v else v.toString()
        return s.trim().takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.longOrNull(key: String): Long? = when (val v = opt(key)) {
        is Number -> v.toLong()
        is String -> v.trim().toLongOrNull()
        else -> null
    }

    private fun JSONObject.intOrNull(key: String): Int? = when (val v = opt(key)) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull()
        else -> null
    }

    private fun JSONObject.booleanOrNull(key: String): Boolean? = when (val v = opt(key)) {
        is Boolean -> v
        is String -> v.trim().lowercase().toBooleanStrictOrNull()
        else -> null
    }
}
