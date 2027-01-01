package com.kolla.tweaks.core.vector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Samples mirror Vector v2.2 `Cli.kt` / `CliHandler.kt`: text output goes through
 * `OutputFormatter` (key: value maps, ASCII tables with two-space gaps, `No records found.` for
 * empty lists, `Error: ...` on failure) and `--json` prints the Gson-serialized `CliResponse`
 * (`success`, `data`, `error`).
 */
class VectorCliParserTest {

    // ------------------------------------------------------------------ status

    @Test
    fun statusTextParsed() {
        val info = VectorCliParser.parseStatus(STATUS_TEXT)
        assertEquals("2.2", info?.frameworkVersion)
        assertEquals(222L, info?.versionCode)
        assertEquals(102, info?.apiVersion)
        assertEquals(1, info?.enabledModules)
        assertEquals(true, info?.statusNotification)
        assertNull(VectorCliParser.errorMessage(STATUS_TEXT))
    }

    @Test
    fun statusJsonParsed() {
        assertTrue(VectorCliParser.isJsonOutput(STATUS_JSON))
        val info = VectorCliParser.parseStatus(STATUS_JSON)
        assertEquals("2.2", info?.frameworkVersion)
        assertEquals(222L, info?.versionCode)
        assertEquals(102, info?.apiVersion)
        assertEquals(1, info?.enabledModules)
        assertEquals(true, info?.statusNotification)
        assertNull(VectorCliParser.errorMessage(STATUS_JSON))
    }

    @Test
    fun statusMinifiedJsonParsed() {
        val minified =
            """{"success":true,"data":{"Framework Version":"2.2 (222) abc1234","Version Code":222,"API Version":102,"Enabled Modules":3,"Status Notification":false}}"""
        val info = VectorCliParser.parseStatus(minified)
        assertEquals("2.2 (222) abc1234", info?.frameworkVersion)
        assertEquals(false, info?.statusNotification)
        assertEquals(3, info?.enabledModules)
    }

    @Test
    fun statusJsonWithLeadingNoiseParsed() {
        val noisy = "WARNING: linker: something harmless\n$STATUS_JSON\ntrailing line\n"
        assertTrue(VectorCliParser.isJsonOutput(noisy))
        assertEquals("2.2", VectorCliParser.parseStatus(noisy)?.frameworkVersion)
    }

    @Test
    fun statusJsonFailureIsNotAStatus() {
        assertTrue(VectorCliParser.isJsonOutput(STATUS_FAILURE_JSON))
        assertNull(VectorCliParser.parseStatus(STATUS_FAILURE_JSON))
        assertEquals("Socket Failure: No such file or directory", VectorCliParser.errorMessage(STATUS_FAILURE_JSON))
    }

    @Test
    fun statusTextFailureIsNotAStatus() {
        val out = "Error: Socket Failure: No such file or directory"
        assertFalse(VectorCliParser.isJsonOutput(out))
        assertNull(VectorCliParser.parseStatus(out))
        assertEquals("Socket Failure: No such file or directory", VectorCliParser.errorMessage(out))
    }

    @Test
    fun statusCliRefusedAsRootIsNotAStatus() {
        val out = "Permission denied: Vector CLI must run as root."
        assertNull(VectorCliParser.parseStatus(out))
        assertEquals(out, VectorCliParser.errorMessage(out))
    }

    @Test
    fun noiseOnlyOutputIsNotJson() {
        assertFalse(VectorCliParser.isJsonOutput(""))
        assertFalse(VectorCliParser.isJsonOutput("No vector module path found"))
        assertNull(VectorCliParser.parseStatus("No vector module path found"))
        assertNull(VectorCliParser.errorMessage("something unexpected"))
    }

    // ------------------------------------------------------------------ modules ls

    @Test
    fun modulesEnabledOnlyTextParsed() {
        val rows = VectorCliParser.parseModules(MODULES_ENABLED_TEXT)
        assertEquals(2, rows?.size)
        assertEquals("com.kolla.tweaks", rows?.get(0)?.packageName)
        assertEquals(10234, rows?.get(0)?.uid)
        assertEquals(true, rows?.get(0)?.enabled)
        assertEquals("com.vivo.helper", rows?.get(1)?.packageName)
        assertEquals(true, VectorCliParser.isModuleEnabled(MODULES_ENABLED_TEXT, "com.kolla.tweaks"))
        assertFalse(VectorCliParser.isModuleEnabled(MODULES_ENABLED_TEXT, "com.example.other")!!)
    }

    @Test
    fun modulesEmptyTextIsParsedAsEmptyList() {
        val rows = VectorCliParser.parseModules("No records found.")
        assertEquals(emptyList<CliModuleRow>(), rows)
        assertEquals(false, VectorCliParser.isModuleEnabled("No records found.", "com.kolla.tweaks"))
    }

    @Test
    fun modulesAllTextUsesStatusColumn() {
        val rows = VectorCliParser.parseModules(MODULES_ALL_TEXT)
        assertEquals(2, rows?.size)
        assertEquals(false, VectorCliParser.isModuleEnabled(MODULES_ALL_TEXT, "com.example.other"))
        assertEquals(true, VectorCliParser.isModuleEnabled(MODULES_ALL_TEXT, "com.kolla.tweaks"))
    }

    @Test
    fun modulesJsonParsed() {
        assertTrue(VectorCliParser.isJsonOutput(MODULES_JSON))
        val rows = VectorCliParser.parseModules(MODULES_JSON)
        assertEquals(2, rows?.size)
        assertEquals("com.example.other", rows?.get(0)?.packageName)
        assertEquals(20345, rows?.get(0)?.uid)
        assertEquals(false, rows?.get(0)?.enabled)
        assertEquals("com.kolla.tweaks", rows?.get(1)?.packageName)
        assertEquals(true, rows?.get(1)?.enabled)
        assertEquals(true, VectorCliParser.isModuleEnabled(MODULES_JSON, "com.kolla.tweaks"))
        assertEquals(false, VectorCliParser.isModuleEnabled(MODULES_JSON, "com.example.other"))
    }

    @Test
    fun modulesJsonEmptyIsDisabled() {
        val json = """{"success": true, "data": []}"""
        assertEquals(emptyList<CliModuleRow>(), VectorCliParser.parseModules(json))
        assertEquals(false, VectorCliParser.isModuleEnabled(json, "com.kolla.tweaks"))
    }

    @Test
    fun modulesJsonFailureIsUnknown() {
        val json = """{"success": false, "error": "Socket Failure: Connection refused", "isFdAttached": false}"""
        assertNull(VectorCliParser.parseModules(json))
        assertNull(VectorCliParser.isModuleEnabled(json, "com.kolla.tweaks"))
        assertEquals("Socket Failure: Connection refused", VectorCliParser.errorMessage(json))
    }

    @Test
    fun modulesTextFailureIsUnknown() {
        val out = "Error: Socket Failure: Connection refused"
        assertNull(VectorCliParser.parseModules(out))
        assertNull(VectorCliParser.isModuleEnabled(out, "com.kolla.tweaks"))
    }

    // ------------------------------------------------------------------ scope ls

    @Test
    fun scopeTextParsed() {
        val rows = VectorCliParser.parseScope(SCOPE_TEXT)
        assertEquals(2, rows?.size)
        assertEquals("com.android.systemui", rows?.get(0)?.packageName)
        assertEquals(0, rows?.get(0)?.userId)
        assertEquals("com.vivo.gamecube", rows?.get(1)?.packageName)
        assertEquals(0, rows?.get(1)?.userId)
    }

    @Test
    fun scopeEmptyTextIsEmptyList() {
        assertEquals(emptyList<CliScopeRow>(), VectorCliParser.parseScope("No records found."))
    }

    @Test
    fun scopeJsonParsed() {
        assertTrue(VectorCliParser.isJsonOutput(SCOPE_JSON))
        val rows = VectorCliParser.parseScope(SCOPE_JSON)
        assertEquals(2, rows?.size)
        assertEquals("com.android.systemui", rows?.get(0)?.packageName)
        assertEquals(0, rows?.get(0)?.userId)
        assertEquals("com.vivo.gamecube", rows?.get(1)?.packageName)
        assertEquals(0, rows?.get(1)?.userId)
    }

    @Test
    fun scopeJsonEmptyIsEmptyList() {
        assertEquals(emptyList<CliScopeRow>(), VectorCliParser.parseScope("""{"success": true, "data": []}"""))
    }

    @Test
    fun scopeJsonWithStringNumbersParsed() {
        val json = """{"success": true, "data": [{"APP_PACKAGE": "com.android.systemui", "USER_ID": "10"}]}"""
        val rows = VectorCliParser.parseScope(json)
        assertEquals(1, rows?.size)
        assertEquals("com.android.systemui", rows?.get(0)?.packageName)
        assertEquals(10, rows?.get(0)?.userId)
    }

    @Test
    fun scopeTextFailureIsUnknown() {
        val out = "Error: Module not found: lspd"
        assertNull(VectorCliParser.parseScope(out))
        assertEquals("Module not found: lspd", VectorCliParser.errorMessage(out))
    }

    @Test
    fun scopeJsonFailureIsUnknown() {
        val json = """{"success": false, "error": "Module not found: lspd", "isFdAttached": false}"""
        assertNull(VectorCliParser.parseScope(json))
        assertEquals("Module not found: lspd", VectorCliParser.errorMessage(json))
    }

    // ------------------------------------------------------------------ scope add

    @Test
    fun scopeAddTextSuccess() {
        val out = "Successfully appended 2 apps to com.kolla.tweaks scope."
        val outcome = VectorCliParser.parseScopeAdd(out)
        assertTrue(outcome.ok)
        assertTrue(outcome.parsed)
        assertEquals(out, outcome.message)
        assertNull(VectorCliParser.errorMessage(out))
    }

    @Test
    fun scopeAddJsonSuccess() {
        val json = """
            {
              "success": true,
              "data": "Successfully appended 2 apps to com.kolla.tweaks scope."
            }
        """.trimIndent()
        val outcome = VectorCliParser.parseScopeAdd(json)
        assertTrue(outcome.ok)
        assertTrue(outcome.parsed)
        assertEquals("Successfully appended 2 apps to com.kolla.tweaks scope.", outcome.message)
        assertNull(VectorCliParser.errorMessage(json))
    }

    @Test
    fun scopeAddTextFailure() {
        val outcome = VectorCliParser.parseScopeAdd("Error: No target apps provided.")
        assertFalse(outcome.ok)
        assertTrue(outcome.parsed)
        assertEquals("No target apps provided.", outcome.message)
    }

    @Test
    fun scopeAddJsonFailure() {
        val json = """{"success": false, "error": "Module not found: com.kolla.tweaks", "isFdAttached": false}"""
        val outcome = VectorCliParser.parseScopeAdd(json)
        assertFalse(outcome.ok)
        assertTrue(outcome.parsed)
        assertEquals("Module not found: com.kolla.tweaks", outcome.message)
    }

    @Test
    fun scopeAddStaticScopeRefusal() {
        val json = """
            {
              "success": false,
              "error": "com.kolla.tweaks fixes its scope in module.prop, so com.example.app cannot be added. It claims: com.android.systemui.",
              "isFdAttached": false
            }
        """.trimIndent()
        val outcome = VectorCliParser.parseScopeAdd(json)
        assertFalse(outcome.ok)
        assertEquals(
            "com.kolla.tweaks fixes its scope in module.prop, so com.example.app cannot be added. It claims: com.android.systemui.",
            outcome.message,
        )
    }

    @Test
    fun scopeAddUnknownOutput() {
        val outcome = VectorCliParser.parseScopeAdd("Something completely unexpected")
        assertFalse(outcome.ok)
        assertFalse(outcome.parsed)
        assertEquals("Something completely unexpected", outcome.message)

        val empty = VectorCliParser.parseScopeAdd("   ")
        assertFalse(empty.ok)
        assertFalse(empty.parsed)
        assertNull(empty.message)
    }

    // ------------------------------------------------------------------ errors / logs

    @Test
    fun errorMessageFindsSocketFailureWithoutErrorPrefix() {
        // `log cat` ignores transmit()'s result, so a dead socket only shows these stderr lines.
        val out = "Socket file not found at /data/adb/lspd/.cli_sock\nCurrent UID: 0"
        assertEquals(
            "Socket file not found at /data/adb/lspd/.cli_sock",
            VectorCliParser.errorMessage(out),
        )
    }

    @Test
    fun errorMessageOfPlainLogIsNull() {
        val out = "01-01 12:00:00.000  1234  1234 I VectorContext: com.kolla.tweaks: NotifGapFix installed"
        assertNull(VectorCliParser.errorMessage(out))
        assertFalse(VectorCliParser.isJsonOutput(out))
    }

    @Test
    fun lastNonEmptyLinesKeepsTail() {
        val log = "line 1\n\nline 2\r\n   \nline 3\nline 4\n"
        assertEquals(listOf("line 3", "line 4"), VectorCliParser.lastNonEmptyLines(log, 2))
        assertEquals(listOf("line 1", "line 2", "line 3", "line 4"), VectorCliParser.lastNonEmptyLines(log, 10))
        assertEquals(emptyList<String>(), VectorCliParser.lastNonEmptyLines(log, 0))
        assertEquals(emptyList<String>(), VectorCliParser.lastNonEmptyLines("\n  \n", 5))
    }

    @Test
    fun jsonLogLineDoesNotConfuseEnvelope() {
        // A module log line that happens to contain a JSON object without `success` is not an envelope.
        val out = "01-01 12:00:00.000 I VectorContext: payload {\"a\": 1}"
        assertFalse(VectorCliParser.isJsonOutput(out))
        assertNull(VectorCliParser.parseStatus(out))
        assertNull(VectorCliParser.parseModules(out))
        assertNull(VectorCliParser.parseScope(out))
    }

    companion object {
        private val STATUS_TEXT = """
            Framework Version: 2.2
            Version Code: 222
            API Version: 102
            Enabled Modules: 1
            Status Notification: true
        """.trimIndent()

        private val STATUS_JSON = """
            {
              "success": true,
              "data": {
                "Framework Version": "2.2",
                "Version Code": 222,
                "API Version": 102,
                "Enabled Modules": 1,
                "Status Notification": true
              }
            }
        """.trimIndent()

        private const val STATUS_FAILURE_JSON =
            """{"success": false, "error": "Socket Failure: No such file or directory", "isFdAttached": false}"""

        private val MODULES_ENABLED_TEXT = """
            PACKAGE               UID    STATUS 
            ----------------------------------
            com.kolla.tweaks      10234  enabled
            com.vivo.helper       20345  enabled
        """.trimIndent()

        private val MODULES_ALL_TEXT = """
            PACKAGE            UID    STATUS  
            ----------------------------------
            com.example.other  20345  disabled
            com.kolla.tweaks   10234  enabled 
        """.trimIndent()

        private val MODULES_JSON = """
            {
              "success": true,
              "data": [
                {
                  "PACKAGE": "com.example.other",
                  "UID": 20345,
                  "STATUS": "disabled"
                },
                {
                  "PACKAGE": "com.kolla.tweaks",
                  "UID": 10234,
                  "STATUS": "enabled"
                }
              ]
            }
        """.trimIndent()

        private val SCOPE_TEXT = """
            APP_PACKAGE           USER_ID
            ------------------------------
            com.android.systemui  0
            com.vivo.gamecube     0
        """.trimIndent()

        private val SCOPE_JSON = """
            {
              "success": true,
              "data": [
                {
                  "APP_PACKAGE": "com.android.systemui",
                  "USER_ID": 0
                },
                {
                  "APP_PACKAGE": "com.vivo.gamecube",
                  "USER_ID": 0
                }
              ]
            }
        """.trimIndent()
    }
}
