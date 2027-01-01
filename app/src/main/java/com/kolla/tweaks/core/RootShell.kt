package com.kolla.tweaks.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class ShellResult(
    val ok: Boolean,
    val output: String,
    val exitCode: Int = -1,
    val timedOut: Boolean = false,
)

/**
 * Root shell (`su -c <script>`). Used by root tweaks, Vector CLI fallback, system probes and
 * diagnostics. Never throws: failures are reported through [ShellResult].
 */
open class RootShell {
    open suspend fun run(script: String, timeoutSec: Long = 15): ShellResult = withContext(Dispatchers.IO) {
        try {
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
                runCatching { process.destroyForcibly() }
                ShellResult(
                    ok = false,
                    output = synchronized(output) { output.toString() } + "\n[timeout ${timeoutSec}s]",
                    exitCode = -1,
                    timedOut = true,
                )
            } else {
                pump.join(800)
                val text = synchronized(output) { output.toString() }
                ShellResult(process.exitValue() == 0, text, process.exitValue())
            }
        } catch (t: Throwable) {
            ShellResult(false, t.message ?: t.javaClass.simpleName, -1)
        }
    }

    /** Quick root check: `su -c id -u` equals "0". */
    suspend fun isRootActive(): Boolean {
        val r = run("id -u", timeoutSec = 8)
        return r.ok && r.output.lineSequence().any { it.trim() == "0" }
    }
}
