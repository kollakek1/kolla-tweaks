package com.kolla.tweaks.core

import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.JournalKind
import com.kolla.tweaks.core.model.RestorePoint
import com.kolla.tweaks.core.model.SavedFeatureConfig
import com.kolla.tweaks.core.store.JournalCodec
import com.kolla.tweaks.core.store.RestorePointCodec
import com.kolla.tweaks.core.store.RestorePointMerge
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.OptionKeys
import com.kolla.tweaks.feature.TweakConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePointMergeTest {

    @Test
    fun changed_onlyIncludesIdsPresentInTargetThatDiffer() {
        val current = mapOf(
            FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
            FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(enabled = false, options = TweakConfig.EMPTY),
            FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(
                enabled = true,
                options = TweakConfig(
                    booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true),
                    ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 110),
                ),
            ),
        )
        // Restore-point snapshot: AOD same enabled, compact enabled, dual unchanged; NOTIF_GAP_FIX
        // is absent from the target and must not show up.
        val target = mapOf(
            FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
            FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
            FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(
                enabled = true,
                options = TweakConfig(
                    booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true),
                    ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 110),
                ),
            ),
        )
        val deltas = RestorePointMerge.changed(current, target)
        assertEquals(1, deltas.size)
        val delta = deltas[0]
        assertEquals(FeatureIds.COMPACT_CALL_BANNER, delta.featureId)
        assertEquals(SavedFeatureConfig(false, TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to true))), delta.from)
        assertEquals(SavedFeatureConfig(true, TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to true))), delta.to)
    }

    @Test
    fun changed_normalizesOptionsAgainstCatalog() {
        val current = mapOf(
            FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(
                enabled = true,
                options = TweakConfig(ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 100)),
            ),
        )
        // Snapshot with an out-of-range value and an unknown key: normalized → clamped to 120.
        val target = mapOf(
            FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(
                enabled = true,
                options = TweakConfig(
                    booleans = mapOf("stale_key" to true),
                    ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 500),
                ),
            ),
        )
        val deltas = RestorePointMerge.changed(current, target)
        assertEquals(1, deltas.size)
        assertEquals(120, deltas[0].to.options.int(OptionKeys.SIGNAL_STACK_TYPE_SCALE))
        assertFalse(deltas[0].to.options.booleans.containsKey("stale_key"))
        assertFalse(deltas[0].to.options.bool(OptionKeys.SIGNAL_STACK_HIDE_TYPE, true))
    }

    @Test
    fun changed_emptyWhenOnlyMissingDefaultsDiffer() {
        val empty = SavedFeatureConfig(enabled = false, options = TweakConfig.EMPTY)
        val resolvedDefaults = SavedFeatureConfig(
            enabled = false,
            options = TweakConfig(
                booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to true),
            ),
        )
        val deltas = RestorePointMerge.changed(
            mapOf(FeatureIds.COMPACT_CALL_BANNER to empty),
            mapOf(FeatureIds.COMPACT_CALL_BANNER to resolvedDefaults),
        )
        assertTrue(deltas.isEmpty())
    }

    @Test
    fun merge_keepsAbsentIds_andReplacesPresent() {
        val current = mapOf(
            FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
            FeatureIds.NOTIF_GAP_FIX to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
            FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(enabled = false, options = TweakConfig.EMPTY),
        )
        val target = mapOf(
            FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(
                enabled = true,
                options = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false)),
            ),
        )
        val merged = RestorePointMerge.merge(current, target)
        // All catalog ids are present.
        assertEquals(KollaCatalog.features.map { it.id }.toSet(), merged.keys)
        // Absent from target → untouched.
        assertTrue(merged.getValue(FeatureIds.FULLSCREEN_AOD).enabled)
        assertTrue(merged.getValue(FeatureIds.NOTIF_GAP_FIX).enabled)
        // Present → replaced and resolved.
        val compact = merged.getValue(FeatureIds.COMPACT_CALL_BANNER)
        assertTrue(compact.enabled)
        assertFalse(compact.options.bool(OptionKeys.CALL_BANNER_ALL_APPS, true))
        // Unknown ids from current/target never leak into the catalog map.
        val withJunk = RestorePointMerge.merge(
            current + ("junk_feature" to SavedFeatureConfig(enabled = true)),
            target + ("junk_feature" to SavedFeatureConfig(enabled = true)),
        )
        assertFalse(withJunk.containsKey("junk_feature"))
    }

    @Test
    fun normalizeAll_fillsMissingCatalogFeaturesWithDefaults() {
        val all = RestorePointMerge.normalizeAll(emptyMap())
        assertEquals(KollaCatalog.features.size, all.size)
        for (spec in KollaCatalog.features) {
            val cfg = all.getValue(spec.id)
            assertFalse(cfg.enabled)
            assertEquals(spec.optionDefaults, cfg.options)
        }
    }

    // ---------------------------------------------------------------- codecs

    @Test
    fun restorePointCodec_roundTripsAndSortsNewestFirst() {
        val older = RestorePoint(
            id = "rp-older",
            timestamp = 1_000L,
            reason = "Перед применением «Fullscreen AOD»",
            auto = true,
            safeMode = false,
            features = mapOf(
                FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
                FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(
                    enabled = true,
                    options = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false)),
                ),
            ),
        )
        val newer = RestorePoint(
            id = "rp-newer",
            timestamp = 2_000L,
            reason = "Ручная точка",
            auto = false,
            safeMode = true,
            features = mapOf(
                FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(
                    enabled = false,
                    options = TweakConfig(
                        booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true),
                        ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 115),
                    ),
                ),
            ),
        )
        val encoded = RestorePointCodec.encode(listOf(older, newer))
        val decoded = RestorePointCodec.decode(encoded)
        assertEquals(listOf("rp-newer", "rp-older"), decoded.map { it.id })
        assertEquals(newer, decoded[0])
        assertEquals(older, decoded[1])
        assertEquals(decoded.sortedByDescending { it.timestamp }, decoded)

        assertTrue(RestorePointCodec.decode(null).isEmpty())
        assertTrue(RestorePointCodec.decode("not json").isEmpty())
        assertEquals(emptyList<RestorePoint>(), RestorePointCodec.decode("[]"))
    }

    @Test
    fun journalCodec_appendKeepsNewestFirstAndCapsAt200() {
        var journal = emptyList<JournalEntry>()
        for (i in 1..205) {
            val entry = JournalEntry(
                id = "id-$i",
                timestamp = i.toLong(),
                kind = JournalKind.APPLY,
                featureId = if (i % 2 == 0) FeatureIds.FULLSCREEN_AOD else null,
                title = "Запись $i",
                detail = "детали",
                success = i % 3 != 0,
            )
            journal = JournalCodec.append(journal, entry)
        }
        assertEquals(JournalCodec.MAX_ENTRIES, journal.size)
        assertEquals("id-205", journal.first().id)
        assertEquals("id-6", journal.last().id)
        assertTrue(journal.zipWithNext().all { (a, b) -> a.timestamp > b.timestamp })

        val decoded = JournalCodec.decode(JournalCodec.encode(journal))
        assertEquals(journal, decoded)
        assertNull(decoded[0].featureId) // id-205 (odd)
        assertTrue(decoded[0].success) // 205 % 3 != 0
        assertEquals(FeatureIds.FULLSCREEN_AOD, decoded[1].featureId) // id-204 (even)
        assertFalse(decoded[1].success) // 204 % 3 == 0
        assertEquals("id-203", decoded[2].id)
        assertTrue(decoded[2].success)
        assertNull(decoded[2].featureId)
    }

    @Test
    fun journalCodec_decodeSkipsCorruptEntries() {
        val raw = """
            [
              {"id":"ok","timestamp":5,"kind":"ROLLBACK","featureId":null,"title":"Откат","detail":"","success":true},
              {"id":"bad-kind","timestamp":6,"kind":"NOPE","title":"x"},
              {"id":"unknown-fields","timestamp":7,"kind":"SYSTEM","title":"Система","detail":"d","success":false,"extra":1},
              "not-an-object"
            ]
        """.trimIndent()
        val decoded = JournalCodec.decode(raw)
        assertEquals(2, decoded.size)
        assertEquals("ok", decoded[0].id)
        assertNull(decoded[0].featureId)
        assertEquals(JournalKind.ROLLBACK, decoded[0].kind)
        assertEquals("unknown-fields", decoded[1].id)
        assertEquals(JournalKind.SYSTEM, decoded[1].kind)
        assertFalse(decoded[1].success)
        assertTrue(JournalCodec.decode("garbage").isEmpty())
        assertTrue(JournalCodec.decode("").isEmpty())
    }
}
