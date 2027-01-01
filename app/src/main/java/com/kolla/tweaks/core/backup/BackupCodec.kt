package com.kolla.tweaks.core.backup

import com.kolla.tweaks.core.model.ImportChange
import com.kolla.tweaks.core.model.ImportPreview
import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.SavedFeatureConfig
import com.kolla.tweaks.core.store.JournalCodec
import com.kolla.tweaks.core.store.OptionValues
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.OptionSpec
import com.kolla.tweaks.feature.TweakConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Backup JSON schema v1 (pure Kotlin, org.json; no Android imports).
 *
 * ```
 * {
 *   "app": "com.kolla.tweaks",
 *   "schema": 1,
 *   "createdAt": 1798737144000,
 *   "versionName": "2.0.0",
 *   "safeMode": false,
 *   "features": {
 *     "compact_call_banner": {
 *       "enabled": true,
 *       "options": { "booleans": { "call_banner_all_apps": true }, "ints": {} }
 *     }
 *   },
 *   "journal": [ ... ]            // optional, present only when exported with the journal
 * }
 * ```
 *
 * Rules:
 *  - `app` must equal [APP_ID]; `schema` is an int and must be `<= CURRENT_SCHEMA` (a newer file
 *    is rejected with an explicit message telling the user to update the app);
 *  - malformed JSON / empty input / files larger than [MAX_BYTES] (2 MB) are rejected;
 *  - unknown feature ids and unknown option keys are skipped with a warning;
 *  - option values are type-checked, clamped to `[min, max]` and snapped to the slider step with
 *    a warning when corrected; missing options fall back to catalog defaults;
 *  - the stored `journal` is informational only: import never injects journal entries, it only
 *    writes its own `IMPORT` entry;
 *  - nothing from the file is executed: only allow-listed catalog feature ids and their declared
 *    option keys are ever written.
 */
object BackupCodec {
    const val APP_ID = "com.kolla.tweaks"
    const val CURRENT_SCHEMA = 1
    const val MAX_BYTES = 2 * 1024 * 1024
    const val VERSION_NAME = "2.0.0"

    private const val KEY_APP = "app"
    private const val KEY_SCHEMA = "schema"
    private const val KEY_CREATED_AT = "createdAt"
    private const val KEY_VERSION_NAME = "versionName"
    private const val KEY_SAFE_MODE = "safeMode"
    private const val KEY_FEATURES = "features"
    private const val KEY_JOURNAL = "journal"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_OPTIONS = "options"
    private const val KEY_BOOLEANS = "booleans"
    private const val KEY_INTS = "ints"

    /**
     * Serializes the current saved config to schema v1 JSON. When [journal] is non-null the
     * journal array is embedded (export with journal).
     */
    fun encode(
        saved: Map<String, SavedFeatureConfig>,
        safeMode: Boolean,
        journal: List<JournalEntry>? = null,
        specs: List<FeatureSpec> = KollaCatalog.features,
        versionName: String = VERSION_NAME,
        createdAt: Long = System.currentTimeMillis(),
    ): String {
        val root = JSONObject()
        root.put(KEY_APP, APP_ID)
        root.put(KEY_SCHEMA, CURRENT_SCHEMA)
        root.put(KEY_CREATED_AT, createdAt)
        root.put(KEY_VERSION_NAME, versionName)
        root.put(KEY_SAFE_MODE, safeMode)
        val features = JSONObject()
        for (spec in specs) {
            val cfg = saved[spec.id] ?: continue
            features.put(spec.id, encodeFeature(spec, cfg))
        }
        root.put(KEY_FEATURES, features)
        if (journal != null) root.put(KEY_JOURNAL, JournalCodec.toJsonArray(journal))
        return root.toString(2)
    }

    private fun encodeFeature(spec: FeatureSpec, cfg: SavedFeatureConfig): JSONObject {
        val resolved = OptionValues.resolve(spec, cfg.options)
        val booleans = JSONObject()
        val ints = JSONObject()
        for (opt in spec.options) {
            when (opt) {
                is OptionSpec.Toggle -> booleans.put(opt.key, resolved.bool(opt.key, opt.default))
                is OptionSpec.SliderInt -> ints.put(opt.key, resolved.int(opt.key, opt.default))
            }
        }
        val options = JSONObject().put(KEY_BOOLEANS, booleans).put(KEY_INTS, ints)
        return JSONObject().put(KEY_ENABLED, cfg.enabled).put(KEY_OPTIONS, options)
    }

    /**
     * Parses + validates [raw] and returns a preview with warnings and the list of changes against
     * [current] (resolved saved config of every catalog feature). Never throws.
     */
    fun decode(
        raw: String,
        current: Map<String, SavedFeatureConfig> = emptyMap(),
        specs: List<FeatureSpec> = KollaCatalog.features,
    ): ImportPreview {
        if (raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return ImportPreview(valid = false, error = "Файл слишком большой: максимум 2 МБ.", raw = raw)
        }
        if (raw.isBlank()) return invalid("Файл пуст или повреждён.", raw)
        val root = try {
            JSONObject(raw.trim())
        } catch (t: Throwable) {
            return invalid("Файл повреждён: не удалось прочитать JSON.", raw)
        }

        val app = root.opt(KEY_APP) as? String
        if (app != APP_ID) return invalid("Это не резервная копия Kolla Tweaks.", raw)

        val schemaNumber = root.opt(KEY_SCHEMA) as? Number
        val schema = schemaNumber?.toInt()
            ?: return invalid("Файл повреждён: не указана версия схемы.", raw)
        if (schema > CURRENT_SCHEMA) {
            return invalid(
                "Файл создан более новой версией Kolla Tweaks (schema $schema). Обновите приложение.",
                raw,
            )
        }

        val createdAt = (root.opt(KEY_CREATED_AT) as? Number)?.toLong()
        val versionName = (root.opt(KEY_VERSION_NAME) as? String)?.takeIf { it.isNotBlank() }
        val safeMode = root.opt(KEY_SAFE_MODE) as? Boolean
        val journalIncluded = root.has(KEY_JOURNAL) && root.opt(KEY_JOURNAL) is JSONArray
        val featuresRaw = root.opt(KEY_FEATURES)
        if (featuresRaw != null && featuresRaw !is JSONObject) {
            return invalid("Файл повреждён: раздел features имеет неверный формат.", raw)
        }

        val warnings = ArrayList<String>()
        val byId = specs.associateBy { it.id }
        val imported = LinkedHashMap<String, SavedFeatureConfig>()
        val featuresJson = featuresRaw as? JSONObject ?: JSONObject()
        val ids = featuresJson.keys()
        while (ids.hasNext()) {
            val id = ids.next()
            val spec = byId[id]
            if (spec == null) {
                warnings += "Неизвестный твик $id — пропущен"
                continue
            }
            val entry = featuresJson.opt(id) as? JSONObject
            if (entry == null) {
                warnings += "Твик ${spec.title} ($id) пропущен: некорректный формат."
                continue
            }
            val enabled = entry.opt(KEY_ENABLED) as? Boolean ?: false
            val options = parseOptions(spec, entry.opt(KEY_OPTIONS) as? JSONObject, warnings)
            imported[id] = SavedFeatureConfig(enabled = enabled, options = options)
        }

        val normalizedCurrent = LinkedHashMap<String, SavedFeatureConfig>()
        for (spec in specs) {
            val cfg = current[spec.id] ?: SavedFeatureConfig()
            normalizedCurrent[spec.id] = SavedFeatureConfig(cfg.enabled, OptionValues.resolve(spec, cfg.options))
        }

        val changes = ArrayList<ImportChange>()
        for (spec in specs) {
            val wanted = imported[spec.id] ?: continue
            val now = normalizedCurrent.getValue(spec.id)
            if (now.enabled != wanted.enabled) {
                changes += ImportChange(
                    featureId = spec.id,
                    title = spec.title,
                    from = enabledLabel(now.enabled),
                    to = enabledLabel(wanted.enabled),
                )
            }
            for (opt in spec.options) {
                val from = OptionValues.formatOption(opt, now.options)
                val to = OptionValues.formatOption(opt, wanted.options)
                if (from != to) {
                    changes += ImportChange(featureId = spec.id, title = opt.title, from = from, to = to)
                }
            }
        }

        return ImportPreview(
            valid = true,
            error = null,
            createdAt = createdAt,
            schema = schema,
            savedAtVersion = versionName,
            safeMode = safeMode,
            current = normalizedCurrent,
            imported = imported,
            changes = changes,
            warnings = warnings,
            journalIncluded = journalIncluded,
            raw = raw,
        )
    }

    private fun parseOptions(
        spec: FeatureSpec,
        optionsJson: JSONObject?,
        warnings: MutableList<String>,
    ): TweakConfig {
        val booleans = HashMap<String, Boolean>()
        val ints = HashMap<String, Int>()
        val byKey = spec.options.associateBy { it.key }

        val boolJson = optionsJson?.opt(KEY_BOOLEANS)
        if (boolJson != null && boolJson !is JSONObject) {
            warnings += "Параметры booleans у твика ${spec.id} повреждены — использованы значения по умолчанию."
        }
        val boolObj = boolJson as? JSONObject
        if (boolObj != null) {
            val keys = boolObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                when (val opt = byKey[key]) {
                    is OptionSpec.Toggle -> {
                        val value = boolObj.opt(key)
                        if (value is Boolean) {
                            booleans[key] = value
                        } else {
                            warnings += "Параметр $key у твика ${spec.id} пропущен: ожидается логическое значение."
                        }
                    }
                    is OptionSpec.SliderInt -> warnings += "Неизвестный параметр $key у твика ${spec.id} — пропущен"
                    null -> warnings += "Неизвестный параметр $key у твика ${spec.id} — пропущен"
                }
            }
        }

        val intJson = optionsJson?.opt(KEY_INTS)
        if (intJson != null && intJson !is JSONObject) {
            warnings += "Параметры ints у твика ${spec.id} повреждены — использованы значения по умолчанию."
        }
        val intObj = intJson as? JSONObject
        if (intObj != null) {
            val keys = intObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                when (val opt = byKey[key]) {
                    is OptionSpec.SliderInt -> {
                        val value = intObj.opt(key)
                        val number = (value as? Number)?.toDouble()
                        if (number == null || number.isNaN() || number.isInfinite()) {
                            warnings += "Параметр $key у твика ${spec.id} пропущен: ожидается число."
                            continue
                        }
                        val rawInt = number
                            .coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble())
                            .toInt()
                        val clamped = rawInt.coerceIn(opt.min, opt.max)
                        val snapped = TweakConfig.snapToStep(clamped, opt)
                        when {
                            rawInt < opt.min || rawInt > opt.max ->
                                warnings += "Параметр $key у твика ${spec.id} вне диапазона: $rawInt → $snapped (исправлено)."
                            snapped != rawInt ->
                                warnings += "Параметр $key у твика ${spec.id} скорректирован по шагу: $rawInt → $snapped."
                        }
                        ints[key] = snapped
                    }
                    is OptionSpec.Toggle -> warnings += "Неизвестный параметр $key у твика ${spec.id} — пропущен"
                    null -> warnings += "Неизвестный параметр $key у твика ${spec.id} — пропущен"
                }
            }
        }

        return TweakConfig(booleans, ints).normalized(spec.options).resolved(spec.options)
    }

    private fun enabledLabel(enabled: Boolean): String = if (enabled) "Включено" else "Выключено"

    private fun invalid(message: String, raw: String): ImportPreview =
        ImportPreview(valid = false, error = message, raw = raw)
}
