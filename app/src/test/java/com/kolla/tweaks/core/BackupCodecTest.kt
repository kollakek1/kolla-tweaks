package com.kolla.tweaks.core

import com.kolla.tweaks.core.backup.BackupCodec
import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.JournalKind
import com.kolla.tweaks.core.model.SavedFeatureConfig
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.OptionKeys
import com.kolla.tweaks.feature.TweakConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private fun savedSample(): Map<String, SavedFeatureConfig> = mapOf(
        FeatureIds.FULLSCREEN_AOD to SavedFeatureConfig(enabled = true, options = TweakConfig.EMPTY),
        FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(
            enabled = true,
            options = TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false)),
        ),
        FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(
            enabled = true,
            options = TweakConfig(
                booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to true),
                ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 110),
            ),
        ),
    )

    @Test
    fun encodeDecode_roundTrip_schemaV1_noChanges() {
        val saved = savedSample()
        val raw = BackupCodec.encode(saved, safeMode = false, journal = null, versionName = "2.0.0", createdAt = 1234L)

        val json = JSONObject(raw)
        assertEquals("com.kolla.tweaks", json.getString("app"))
        assertEquals(1, json.getInt("schema"))
        assertEquals(1234L, json.getLong("createdAt"))
        assertEquals("2.0.0", json.getString("versionName"))
        assertFalse(json.getBoolean("safeMode"))
        assertFalse(json.has("journal"))
        assertEquals(3, json.getJSONObject("features").length())

        val preview = BackupCodec.decode(raw, current = saved)
        assertTrue(preview.valid)
        assertNull(preview.error)
        assertEquals(1, preview.schema)
        assertEquals(1234L, preview.createdAt)
        assertEquals("2.0.0", preview.savedAtVersion)
        assertEquals(false, preview.safeMode)
        assertFalse(preview.journalIncluded)
        assertTrue(preview.warnings.isEmpty())
        assertTrue(preview.changes.isEmpty())
        assertTrue(preview.current.keys.containsAll(listOf(
            FeatureIds.FULLSCREEN_AOD, FeatureIds.NOTIF_GAP_FIX, FeatureIds.COMPACT_CALL_BANNER,
            FeatureIds.DUAL_SIM_SIGNAL_STACK, FeatureIds.GAMECUBE_PANEL_TEMPS, FeatureIds.GAMECUBE_PERF_STATS,
        )))
        assertEquals(
            SavedFeatureConfig(true, TweakConfig(booleans = mapOf(OptionKeys.CALL_BANNER_ALL_APPS to false))),
            preview.imported[FeatureIds.COMPACT_CALL_BANNER],
        )
        assertEquals(
            110,
            preview.imported.getValue(FeatureIds.DUAL_SIM_SIGNAL_STACK).options.int(OptionKeys.SIGNAL_STACK_TYPE_SCALE),
        )
        // Feature without options round-trips with empty options.
        assertEquals(SavedFeatureConfig(true, TweakConfig.EMPTY), preview.imported[FeatureIds.FULLSCREEN_AOD])
        // Features absent from the backup are not in imported.
        assertFalse(preview.imported.containsKey(FeatureIds.NOTIF_GAP_FIX))
        assertEquals(raw, preview.raw)
    }

    @Test
    fun encode_withJournal_marksJournalIncluded_andDoesNotImportIt() {
        val journal = listOf(
            JournalEntry("id-1", 100L, JournalKind.APPLY, FeatureIds.COMPACT_CALL_BANNER, "Компактный баннер звонка", "ok", true),
            JournalEntry("id-2", 200L, JournalKind.ROLLBACK, null, "Отключение всех твиков", "", false),
        )
        val raw = BackupCodec.encode(savedSample(), safeMode = true, journal = journal)
        val json = JSONObject(raw)
        assertEquals(2, json.getJSONArray("journal").length())

        val preview = BackupCodec.decode(raw, current = emptyMap())
        assertTrue(preview.valid)
        assertTrue(preview.journalIncluded)
        assertEquals(true, preview.safeMode)
        // The embedded journal never becomes part of the imported config.
        assertEquals(3, preview.imported.size)
    }

    @Test
    fun decode_schemaNewer_returnsExactError() {
        val raw = JSONObject()
            .put("app", "com.kolla.tweaks")
            .put("schema", 2)
            .put("features", JSONObject())
            .toString()
        val preview = BackupCodec.decode(raw)
        assertFalse(preview.valid)
        assertEquals("Файл создан более новой версией Kolla Tweaks (schema 2). Обновите приложение.", preview.error)
        assertTrue(preview.imported.isEmpty())
        assertTrue(preview.changes.isEmpty())
    }

    @Test
    fun decode_schemaOneOrOlder_isAccepted() {
        val zero = JSONObject().put("app", "com.kolla.tweaks").put("schema", 0).toString()
        assertTrue(BackupCodec.decode(zero).valid)
        val one = JSONObject().put("app", "com.kolla.tweaks").put("schema", 1).toString()
        val preview = BackupCodec.decode(one)
        assertTrue(preview.valid)
        assertNull(preview.safeMode)
        assertTrue(preview.imported.isEmpty())
        assertTrue(preview.changes.isEmpty())
    }

    @Test
    fun decode_foreignApp_isRejected() {
        val raw = JSONObject().put("app", "com.example.other").put("schema", 1).toString()
        val preview = BackupCodec.decode(raw)
        assertFalse(preview.valid)
        assertEquals("Это не резервная копия Kolla Tweaks.", preview.error)
    }

    @Test
    fun decode_malformedOrEmptyOrMissingSchema_isRejected() {
        val malformed = BackupCodec.decode("{not valid json")
        assertFalse(malformed.valid)
        assertNotNull(malformed.error)
        assertTrue(malformed.error!!.contains("повреждён"))

        val empty = BackupCodec.decode("   ")
        assertFalse(empty.valid)

        val noSchema = JSONObject().put("app", "com.kolla.tweaks").toString()
        assertFalse(BackupCodec.decode(noSchema).valid)

        val badFeatures = JSONObject()
            .put("app", "com.kolla.tweaks")
            .put("schema", 1)
            .put("features", "oops")
            .toString()
        assertFalse(BackupCodec.decode(badFeatures).valid)
    }

    @Test
    fun decode_tooLarge_isRejectedBeforeParsing() {
        val huge = "{" + " ".repeat(BackupCodec.MAX_BYTES + 10) + "}"
        val preview = BackupCodec.decode(huge)
        assertFalse(preview.valid)
        assertEquals("Файл слишком большой: максимум 2 МБ.", preview.error)
    }

    @Test
    fun decode_unknownFeatureAndUnknownOptions_areSkippedWithWarnings() {
        val raw = JSONObject()
            .put("app", "com.kolla.tweaks")
            .put("schema", 1)
            .put(
                "features",
                JSONObject()
                    .put("future_tweak", JSONObject().put("enabled", true))
                    .put(
                        FeatureIds.COMPACT_CALL_BANNER,
                        JSONObject()
                            .put("enabled", true)
                            .put(
                                "options",
                                JSONObject()
                                    .put("booleans", JSONObject().put(OptionKeys.CALL_BANNER_ALL_APPS, false).put("bogus_flag", true))
                                    .put("ints", JSONObject().put("bogus_num", 5)),
                            ),
                    )
                    .put(
                        FeatureIds.DUAL_SIM_SIGNAL_STACK,
                        JSONObject()
                            .put("enabled", true)
                            .put(
                                "options",
                                JSONObject()
                                    .put("booleans", JSONObject().put(OptionKeys.SIGNAL_STACK_HIDE_TYPE, true))
                                    .put("ints", JSONObject().put(OptionKeys.SIGNAL_STACK_TYPE_SCALE, 500)),
                            ),
                    ),
            )
            .toString()

        val preview = BackupCodec.decode(raw)
        assertTrue(preview.valid)
        assertFalse(preview.imported.containsKey("future_tweak"))
        assertTrue(preview.warnings.any { it == "Неизвестный твик future_tweak — пропущен" })
        assertTrue(preview.warnings.any { it.contains("bogus_flag") && it.contains("Неизвестный параметр") })
        assertTrue(preview.warnings.any { it.contains("bogus_num") && it.contains("Неизвестный параметр") })
        assertTrue(preview.warnings.any { it.contains("вне диапазона") && it.contains("500") })

        val compact = preview.imported.getValue(FeatureIds.COMPACT_CALL_BANNER)
        assertFalse(compact.options.bool(OptionKeys.CALL_BANNER_ALL_APPS, true))
        assertFalse(compact.options.booleans.containsKey("bogus_flag"))
        assertFalse(compact.options.ints.containsKey("bogus_num"))

        val dual = preview.imported.getValue(FeatureIds.DUAL_SIM_SIGNAL_STACK)
        assertEquals(120, dual.options.int(OptionKeys.SIGNAL_STACK_TYPE_SCALE)) // clamped to max 120
        assertTrue(dual.options.bool(OptionKeys.SIGNAL_STACK_HIDE_TYPE))
    }

    @Test
    fun decode_clampsMinAndSnapsStep_andWarnsOnWrongTypes() {
        val raw = JSONObject()
            .put("app", "com.kolla.tweaks")
            .put("schema", 1)
            .put(
                "features",
                JSONObject().put(
                    FeatureIds.DUAL_SIM_SIGNAL_STACK,
                    JSONObject()
                        .put("enabled", true)
                        .put(
                            "options",
                            JSONObject()
                                .put("booleans", JSONObject().put(OptionKeys.SIGNAL_STACK_HIDE_TYPE, "yes"))
                                .put("ints", JSONObject().put(OptionKeys.SIGNAL_STACK_TYPE_SCALE, 103)),
                        ),
                ).put(
                    FeatureIds.DUAL_SIM_SIGNAL_STACK + "_min",
                    JSONObject(),
                ).put(
                    FeatureIds.COMPACT_CALL_BANNER,
                    JSONObject().put("enabled", false).put(
                        "options",
                        JSONObject().put("booleans", JSONObject().put(OptionKeys.CALL_BANNER_ALL_APPS, "nope")),
                    ),
                ),
            )
            .toString()

        val preview = BackupCodec.decode(raw)
        assertTrue(preview.valid)
        val dual = preview.imported.getValue(FeatureIds.DUAL_SIM_SIGNAL_STACK)
        // 103 snaps to the nearest step (105, step 5, range 80..120).
        assertEquals(105, dual.options.int(OptionKeys.SIGNAL_STACK_TYPE_SCALE))
        // Wrong type for a boolean falls back to the default and warns.
        assertFalse(dual.options.bool(OptionKeys.SIGNAL_STACK_HIDE_TYPE))
        assertTrue(preview.warnings.any { it.contains(OptionKeys.SIGNAL_STACK_HIDE_TYPE) && it.contains("ожидается логическое значение") })
        assertTrue(preview.warnings.any { it.contains(OptionKeys.SIGNAL_STACK_TYPE_SCALE) && it.contains("по шагу") })
        assertTrue(preview.warnings.any { it.contains("Неизвестный твик ${FeatureIds.DUAL_SIM_SIGNAL_STACK}_min — пропущен") })

        val compact = preview.imported.getValue(FeatureIds.COMPACT_CALL_BANNER)
        assertTrue(compact.options.bool(OptionKeys.CALL_BANNER_ALL_APPS, false)) // default true
    }

    @Test
    fun decode_clampsBelowMinimum() {
        val raw = JSONObject()
            .put("app", "com.kolla.tweaks")
            .put("schema", 1)
            .put(
                "features",
                JSONObject().put(
                    FeatureIds.DUAL_SIM_SIGNAL_STACK,
                    JSONObject().put("enabled", true).put(
                        "options",
                        JSONObject().put("ints", JSONObject().put(OptionKeys.SIGNAL_STACK_TYPE_SCALE, 50)),
                    ),
                ),
            )
            .toString()
        val preview = BackupCodec.decode(raw)
        assertTrue(preview.valid)
        assertEquals(80, preview.imported.getValue(FeatureIds.DUAL_SIM_SIGNAL_STACK).options.int(OptionKeys.SIGNAL_STACK_TYPE_SCALE))
        assertTrue(preview.warnings.any { it.contains("вне диапазона") && it.contains("50") && it.contains("80") })
    }

    @Test
    fun decode_buildsChangesAgainstCurrent() {
        val current = mapOf(
            FeatureIds.COMPACT_CALL_BANNER to SavedFeatureConfig(false, TweakConfig.EMPTY), // defaults: all_apps=true
            FeatureIds.DUAL_SIM_SIGNAL_STACK to SavedFeatureConfig(
                enabled = true,
                options = TweakConfig(
                    booleans = mapOf(OptionKeys.SIGNAL_STACK_HIDE_TYPE to false),
                    ints = mapOf(OptionKeys.SIGNAL_STACK_TYPE_SCALE to 100),
                ),
            ),
        )
        val raw = JSONObject()
            .put("app", "com.kolla.tweaks")
            .put("schema", 1)
            .put(
                "features",
                JSONObject()
                    .put(
                        FeatureIds.COMPACT_CALL_BANNER,
                        JSONObject().put("enabled", true).put(
                            "options",
                            JSONObject().put("booleans", JSONObject().put(OptionKeys.CALL_BANNER_ALL_APPS, false)),
                        ),
                    )
                    .put(
                        FeatureIds.DUAL_SIM_SIGNAL_STACK,
                        JSONObject().put("enabled", true).put(
                            "options",
                            JSONObject()
                                .put("booleans", JSONObject().put(OptionKeys.SIGNAL_STACK_HIDE_TYPE, true))
                                .put("ints", JSONObject().put(OptionKeys.SIGNAL_STACK_TYPE_SCALE, 115)),
                        ),
                    ),
            )
            .toString()

        val preview = BackupCodec.decode(raw, current)
        assertTrue(preview.valid)
        val changes = preview.changes
        assertEquals(4, changes.size)

        assertEquals(FeatureIds.COMPACT_CALL_BANNER, changes[0].featureId)
        assertEquals("Компактный баннер звонка", changes[0].title)
        assertEquals("Выключено", changes[0].from)
        assertEquals("Включено", changes[0].to)

        assertEquals(FeatureIds.COMPACT_CALL_BANNER, changes[1].featureId)
        assertEquals("Применять ко всем приложениям", changes[1].title)
        assertEquals("Включено", changes[1].from)
        assertEquals("Выключено", changes[1].to)

        assertEquals(FeatureIds.DUAL_SIM_SIGNAL_STACK, changes[2].featureId)
        assertEquals("Скрыть тип сети (4G/5G)", changes[2].title)
        assertEquals("Выключено", changes[2].from)
        assertEquals("Включено", changes[2].to)

        assertEquals(FeatureIds.DUAL_SIM_SIGNAL_STACK, changes[3].featureId)
        assertEquals("Размер индикатора сети", changes[3].title)
        assertEquals("100%", changes[3].from)
        assertEquals("115%", changes[3].to)
    }

    @Test
    fun decode_disabledFeatureWithoutOptionChanges_onlyReportsToggle() {
        val current = mapOf(
            FeatureIds.NOTIF_GAP_FIX to SavedFeatureConfig(enabled = false, options = TweakConfig.EMPTY),
        )
        val raw = JSONObject()
            .put("app", "com.kolla.tweaks")
            .put("schema", 1)
            .put(
                "features",
                JSONObject().put(FeatureIds.NOTIF_GAP_FIX, JSONObject().put("enabled", true)),
            )
            .toString()
        val preview = BackupCodec.decode(raw, current)
        assertTrue(preview.valid)
        assertEquals(1, preview.changes.size)
        assertEquals("Зазор под виджетом в шторке", preview.changes[0].title)
        assertEquals("Выключено", preview.changes[0].from)
        assertEquals("Включено", preview.changes[0].to)
        assertEquals(SavedFeatureConfig(true, TweakConfig.EMPTY), preview.imported[FeatureIds.NOTIF_GAP_FIX])
    }
}
