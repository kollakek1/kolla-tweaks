package com.kolla.tweaks.core.store

import com.kolla.tweaks.core.model.SavedFeatureConfig
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.KollaCatalog

/**
 * Pure helpers that compare a saved configuration map with a restore-point / backup snapshot.
 *
 * Semantics:
 *  - only features present in [target] are considered for changes (absent ids stay untouched);
 *  - options are normalized against the current catalog ([OptionValues.resolve]) so a snapshot
 *    written by an older catalog still maps cleanly onto the current option schema.
 */
object RestorePointMerge {
    data class FeatureDelta(
        val featureId: String,
        val from: SavedFeatureConfig,
        val to: SavedFeatureConfig,
    )

    fun normalize(spec: FeatureSpec, cfg: SavedFeatureConfig): SavedFeatureConfig =
        SavedFeatureConfig(cfg.enabled, OptionValues.resolve(spec, cfg.options))

    /** Full catalog map: missing ids resolve to disabled + catalog defaults. */
    fun normalizeAll(
        configs: Map<String, SavedFeatureConfig>,
        specs: List<FeatureSpec> = KollaCatalog.features,
    ): Map<String, SavedFeatureConfig> {
        val out = LinkedHashMap<String, SavedFeatureConfig>()
        for (spec in specs) {
            out[spec.id] = normalize(spec, configs[spec.id] ?: SavedFeatureConfig())
        }
        return out
    }

    /** Features present in [target] whose normalized config differs from [current], in catalog order. */
    fun changed(
        current: Map<String, SavedFeatureConfig>,
        target: Map<String, SavedFeatureConfig>,
        specs: List<FeatureSpec> = KollaCatalog.features,
    ): List<FeatureDelta> {
        val before = normalizeAll(current, specs)
        val out = ArrayList<FeatureDelta>()
        for (spec in specs) {
            val wanted = target[spec.id] ?: continue
            val from = before.getValue(spec.id)
            val to = normalize(spec, wanted)
            if (from != to) out += FeatureDelta(spec.id, from, to)
        }
        return out
    }

    /** [current] with every id present in [target] replaced (normalized), ids absent kept. */
    fun merge(
        current: Map<String, SavedFeatureConfig>,
        target: Map<String, SavedFeatureConfig>,
        specs: List<FeatureSpec> = KollaCatalog.features,
    ): Map<String, SavedFeatureConfig> {
        val out = LinkedHashMap<String, SavedFeatureConfig>()
        for (spec in specs) {
            val cfg = target[spec.id] ?: current[spec.id] ?: SavedFeatureConfig()
            out[spec.id] = normalize(spec, cfg)
        }
        return out
    }
}
