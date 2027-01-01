package com.kolla.tweaks.core

import com.kolla.tweaks.core.handlers.FullscreenAodHandler
import com.kolla.tweaks.core.handlers.VectorFeatureHandler
import com.kolla.tweaks.core.model.VectorSnapshot
import com.kolla.tweaks.core.store.OptionValues
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.OptionKeys
import com.kolla.tweaks.feature.OptionSpec
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.feature.TweakConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionNormalizationTest {

    private val dualSpec = KollaCatalog.featureOrThrow(FeatureIds.DUAL_SIM_SIGNAL_STACK)
    private val bannerSpec = KollaCatalog.featureOrThrow(FeatureIds.COMPACT_CALL_BANNER)
    private val scaleSpec = dualSpec.options.first { it.key == OptionKeys.SIGNAL_STACK_TYPE_SCALE } as OptionSpec.SliderInt

    @Test
    fun normalize_dropsUnknownKeys_clampsAndSnaps() {
        val raw = TweakConfig(
            booleans = mapOf(
                OptionKeys.SIGNAL_STACK_HIDE_TYPE to true,
                "unknown_toggle" to true,
                OptionKeys.CALL_BANNER_ALL_APPS to false, // belongs to another feature
            ),
            ints = mapOf(
                OptionKeys.SIGNAL_STACK_TYPE_SCALE to 103,
                "unknown_number" to 7,
            ),
        )
        val normalized = raw.normalized(dualSpec.options)
        assertEquals(mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true), normalized.booleans)
        assertEquals(mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 105), normalized.ints)
        // normalized() does not invent defaults for missing keys
        assertEquals(mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true), TweakConfig(booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true)).normalized(dualSpec.options).booleans)
    }

    @Test
    fun normalize_clampsToRange() {
        assertEquals(
            80,
            TweakConfig(ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to -5)).normalized(dualSpec.options).int(OptionKeys.SIGNAL_STACK_TYPE_SCALE),
        )
        assertEquals(
            120,
            TweakConfig(ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 999)).normalized(dualSpec.options).int(OptionKeys.SIGNAL_STACK_TYPE_SCALE),
        )
        assertEquals(
            100,
            TweakConfig(ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 100)).normalized(dualSpec.options).int(OptionKeys.SIGNAL_STACK_TYPE_SCALE),
        )
    }

    @Test
    fun resolve_fillsCatalogDefaults() {
        val resolved = OptionValues.resolve(dualSpec, TweakConfig.EMPTY)
        assertFalse(resolved.bool(OptionKeys.SIGNAL_STACK_HIDE_TYPE, true))
        assertEquals(100, resolved.int(OptionKeys.SIGNAL_STACK_TYPE_SCALE, -1))
        // normalized() drops unknown keys and clamps, resolved() fills defaults.
        val resolvedWithJunk = OptionValues.resolve(
            dualSpec,
            TweakConfig(booleans = mapOf("junk" to true), ints = mapOf("junk" to 42)),
        )
        assertEquals(resolved, resolvedWithJunk)

        val banner = OptionValues.resolve(bannerSpec, TweakConfig.EMPTY)
        assertTrue(banner.bool(OptionKeys.CALL_BANNER_ALL_APPS, false))
        assertTrue(banner.ints.isEmpty())
        // Option-less feature stays empty.
        assertTrue(OptionValues.resolve(KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD), TweakConfig(booleans = mapOf("x" to true))).isEmpty())
    }

    @Test
    fun prefValues_writesOnlyDeclaredKeys_resolved() {
        val values = OptionValues.prefValues(
            dualSpec,
            TweakConfig(
                booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true, "evil_key" to true),
                ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 500, "evil_int" to 1),
            ),
        )
        assertEquals(
            mapOf<String, Any>(
                OptionKeys.SIGNAL_STACK_HIDE_TYPE to true,
                OptionKeys.SIGNAL_STACK_TYPE_SCALE to 120,
            ),
            values,
        )
        // Partial draft: the missing toggle is filled with its default instead of being omitted.
        val partial = OptionValues.prefValues(dualSpec, TweakConfig(ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 110)))
        assertEquals(
            mapOf<String, Any>(
                OptionKeys.SIGNAL_STACK_HIDE_TYPE to false,
                OptionKeys.SIGNAL_STACK_TYPE_SCALE to 110,
            ),
            partial,
        )
        assertTrue(OptionValues.prefValues(KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD), TweakConfig.EMPTY).isEmpty())
    }

    @Test
    fun formatOption_toggleAndSlider() {
        val off = TweakConfig(booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to false))
        val on = TweakConfig(booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true))
        val hideSpec = dualSpec.options.first { it.key == OptionKeys.SIGNAL_STACK_HIDE_TYPE }
        assertEquals("Выключено", OptionValues.formatOption(hideSpec, off))
        assertEquals("Включено", OptionValues.formatOption(hideSpec, on))
        assertEquals("100%", OptionValues.formatOption(scaleSpec, TweakConfig(ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 100))))
        assertEquals("85%", OptionValues.formatOption(scaleSpec, TweakConfig(ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 85))))
        // Defaults are used for missing keys.
        assertEquals("Выключено", OptionValues.formatOption(hideSpec, TweakConfig.EMPTY))
        assertEquals("100%", OptionValues.formatOption(scaleSpec, TweakConfig.EMPTY))
    }

    @Test
    fun diffRows_reportsOnlyChangedOptions_withCatalogTitles() {
        val from = TweakConfig(
            booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to false),
            ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 100),
        )
        val to = TweakConfig(
            booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true),
            ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 115),
        )
        val rows = OptionValues.diffRows(dualSpec, from, to)
        assertEquals(2, rows.size)
        assertEquals(PlanRow("Скрыть тип сети (4G/5G)", "Выключено", "Включено"), rows[0])
        assertEquals(PlanRow("Размер индикатора сети", "100%", "115%"), rows[1])

        // Unchanged options (even if written differently but normalizing equal) produce no rows.
        val same = OptionValues.diffRows(dualSpec, from, TweakConfig(ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 102)))
        assertTrue(same.isEmpty())
    }

    @Test
    fun snapToStep_roundsToNearestStep() {
        assertEquals(100, TweakConfig.snapToStep(100, scaleSpec))
        assertEquals(100, TweakConfig.snapToStep(102, scaleSpec))
        assertEquals(105, TweakConfig.snapToStep(103, scaleSpec))
        assertEquals(120, TweakConfig.snapToStep(119, scaleSpec))
        assertEquals(120, TweakConfig.snapToStep(500, scaleSpec))
        assertEquals(80, TweakConfig.snapToStep(10, scaleSpec))
    }

    // ---------------------------------------------------------------- AOD handler pure logic

    @Test
    fun aodParse_fullAndPropMeansActive() {
        val snap = FullscreenAodHandler.parseProbeOutput(
            """
            uid=0
            prop=1
            full=1
            doze=0
            panel=full_screen_enable=1 lcd=on
            sspid=1234 5678
            """.trimIndent(),
        )
        assertTrue(snap.rootActive)
        assertTrue(snap.fullScreenAodEnabled)
        assertTrue(snap.fullAodProp)
        assertFalse(snap.dozeAlwaysOn)
        assertTrue(snap.fullAodActive)
        assertEquals(1234L, snap.systemServerPid)
        assertTrue(snap.panel.contains("full_screen_enable=1"))
        assertEquals("1", FullscreenAodHandler.rawOrUnset(snap.rawFull))
        assertEquals("не задано", FullscreenAodHandler.rawOrUnset("null"))
        assertEquals("не задано", FullscreenAodHandler.rawOrUnset(""))
    }

    @Test
    fun aodParse_noRootAndUnsetValues() {
        val snap = FullscreenAodHandler.parseProbeOutput("uid=\nprop=\nfull=null\ndoze=null\npanel=\n")
        assertFalse(snap.rootActive)
        assertFalse(snap.fullAodActive)
        assertNull(snap.systemServerPid)
    }

    @Test
    fun aodScripts_containVerifiedSequence() {
        val script = FullscreenAodHandler.ENABLE_SCRIPT
        val d = "$"
        val required = listOf(
            "settings put secure full_screen_aod_enabled 1",
            "old=${d}(getprop ro.vivo.keyguard_full_aod.enable)",
            "if [ \"${d}old\" != \"1\" ]; then",
            "setprop ro.vivo.keyguard_full_aod.enable 1 2>/dev/null",
            "if [ -x /data/adb/ksu/bin/resetprop ]; then",
            "/data/adb/ksu/bin/resetprop ro.vivo.keyguard_full_aod.enable 1 2>/dev/null",
            "elif command -v resetprop >/dev/null 2>&1; then",
            "resetprop ro.vivo.keyguard_full_aod.enable 1 2>/dev/null",
            "new=${d}(getprop ro.vivo.keyguard_full_aod.enable)",
            "echo \"AOD_PROP_FAILED=${d}new\"",
            "exit 3",
            "boot_id=${d}(cat /proc/sys/kernel/random/boot_id 2>/dev/null)",
            "echo \"${d}boot_id\" > /data/local/tmp/.aod_ss_ready 2>/dev/null",
            "chmod 666 /data/local/tmp/.aod_ss_ready 2>/dev/null",
            "for n in vectord zygisk-ptrace64 zygiskd64; do",
            "p=${d}(pidof ${d}n)",
            "[ -n \"${d}p\" ] && kill -9 ${d}p 2>/dev/null",
            "sleep 1",
            "echo \"AOD_READY prop=${d}(getprop ro.vivo.keyguard_full_aod.enable) full=${d}(settings get secure full_screen_aod_enabled)\"",
            "echo AOD_SOFT_REBOOT",
            "if [ -x /data/adb/ksud ]; then",
            "/data/adb/ksud soft-reboot",
            "elif [ -x /data/adb/ksu/bin/ksud ]; then",
            "/data/adb/ksu/bin/ksud soft-reboot",
            "kill -9 ${d}(pidof system_server)",
        )
        for (fragment in required) {
            assertTrue("ENABLE_SCRIPT must contain: $fragment", script.contains(fragment))
        }

        val rollback = FullscreenAodHandler.ROLLBACK_SCRIPT
        assertTrue(rollback.contains("settings put secure full_screen_aod_enabled 0"))
        assertTrue(rollback.contains("settings put secure doze_always_on 0"))
        assertTrue(rollback.contains("AOD_DISABLED"))

        val probe = FullscreenAodHandler.PROBE_SCRIPT
        assertTrue(probe.contains("echo \"uid=${d}(id -u 2>/dev/null)\""))
        assertTrue(probe.contains("echo \"prop=${d}(getprop ro.vivo.keyguard_full_aod.enable 2>/dev/null)\""))
        assertTrue(probe.contains("echo \"full=${d}(settings get secure full_screen_aod_enabled 2>/dev/null)\""))
        assertTrue(probe.contains("echo \"doze=${d}(settings get secure doze_always_on 2>/dev/null)\""))
        assertTrue(probe.contains("/sys/lcm/aod_disp_info"))

        assertTrue(FullscreenAodHandler.RESIDUAL_NOTE.contains("Fullscreen AOD выключен"))
        assertTrue(FullscreenAodHandler.RESIDUAL_NOTE.contains("ro.vivo.keyguard_full_aod.enable=1"))
        assertTrue(FullscreenAodHandler.RESIDUAL_NOTE.contains("после полной перезагрузки устройства"))
    }

    // ---------------------------------------------------------------- Vector handler pure logic

    @Test
    fun vectorTargetProcess_mapsRestartTargetToHostPackage() {
        assertEquals("com.android.systemui", VectorFeatureHandler.targetProcess(KollaCatalog.featureOrThrow(FeatureIds.NOTIF_GAP_FIX)))
        assertEquals("com.android.systemui", VectorFeatureHandler.targetProcess(KollaCatalog.featureOrThrow(FeatureIds.COMPACT_CALL_BANNER)))
        assertEquals("com.android.systemui", VectorFeatureHandler.targetProcess(KollaCatalog.featureOrThrow(FeatureIds.DUAL_SIM_SIGNAL_STACK)))
        assertEquals("com.vivo.gamecube", VectorFeatureHandler.targetProcess(KollaCatalog.featureOrThrow(FeatureIds.GAMECUBE_PANEL_TEMPS)))
        assertEquals("com.vivo.gamecube", VectorFeatureHandler.targetProcess(KollaCatalog.featureOrThrow(FeatureIds.GAMECUBE_PERF_STATS)))
    }

    @Test
    fun vectorUnavailableReason_exactRussianReasons() {
        val spec = KollaCatalog.featureOrThrow(FeatureIds.NOTIF_GAP_FIX)

        assertEquals(
            "Vector не найден или не запущен. Проверьте Vector (LSPosed).",
            VectorFeatureHandler.unavailableReason(spec, VectorSnapshot()),
        )
        assertEquals(
            "Модуль Kolla Tweaks выключен в Vector.",
            VectorFeatureHandler.unavailableReason(
                spec,
                VectorSnapshot(bound = true, moduleEnabled = false),
            ),
        )
        assertEquals(
            "Не выдан scope: com.android.systemui.",
            VectorFeatureHandler.unavailableReason(
                spec,
                VectorSnapshot(bound = true, moduleEnabled = true, serviceScopes = emptyList()),
            ),
        )
        val gameSpec = KollaCatalog.featureOrThrow(FeatureIds.GAMECUBE_PANEL_TEMPS)
        assertEquals(
            "Не выдан scope: com.vivo.gamecube.",
            VectorFeatureHandler.unavailableReason(
                gameSpec,
                VectorSnapshot(bound = true, moduleEnabled = true, serviceScopes = listOf("com.android.systemui")),
            ),
        )
        assertNull(
            VectorFeatureHandler.unavailableReason(
                spec,
                VectorSnapshot(bound = true, moduleEnabled = true, serviceScopes = listOf("com.android.systemui")),
            ),
        )
        // Service bound with scopes implies module enabled even if the CLI flag is unknown.
        assertNull(
            VectorFeatureHandler.unavailableReason(
                spec,
                VectorSnapshot(bound = true, moduleEnabled = null, serviceScopes = listOf("com.android.systemui")),
            ),
        )
        // Root feature has no Vector requirement.
        assertNull(
            VectorFeatureHandler.unavailableReason(
                KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD),
                VectorSnapshot(),
            ),
        )
    }

    @Test
    fun catalogRestartTargets_matchingPendingSemantics() {
        assertEquals(RestartTarget.SOFT_REBOOT, KollaCatalog.featureOrThrow(FeatureIds.FULLSCREEN_AOD).restart)
        assertEquals(RestartTarget.SYSTEM_UI, KollaCatalog.featureOrThrow(FeatureIds.COMPACT_CALL_BANNER).restart)
        assertEquals(RestartTarget.GAMECUBE, KollaCatalog.featureOrThrow(FeatureIds.GAMECUBE_PERF_STATS).restart)
    }
}
