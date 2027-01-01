package com.kolla.tweaks.core.store

import com.kolla.tweaks.core.PlanRow
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.OptionSpec
import com.kolla.tweaks.feature.TweakConfig

/**
 * Pure helpers around [TweakConfig] used by the engine, handlers and backup codec:
 * normalize option values against the catalog, turn them into flat preference entries and render
 * human-readable Russian diffs. No Android imports — unit-testable on the JVM.
 */
object OptionValues {
    /**
     * Drops unknown keys, clamps ints to `[min, max]`, snaps sliders to their step and fills
     * defaults for every option declared by [spec].
     */
    fun resolve(spec: FeatureSpec, config: TweakConfig): TweakConfig =
        config.normalized(spec.options).resolved(spec.options)

    /**
     * Flat preference map for the declared options of [spec] only (never unknown keys).
     * Values are resolved (missing keys replaced by catalog defaults, out-of-range clamped).
     */
    fun prefValues(spec: FeatureSpec, config: TweakConfig): Map<String, Any> {
        val resolved = resolve(spec, config)
        val out = LinkedHashMap<String, Any>()
        for (opt in spec.options) {
            when (opt) {
                is OptionSpec.Toggle -> out[opt.key] = resolved.bool(opt.key, opt.default)
                is OptionSpec.SliderInt -> out[opt.key] = resolved.int(opt.key, opt.default)
            }
        }
        return out
    }

    /** Human-readable value of one option: «Включено»/«Выключено» or «100 %». */
    fun formatOption(opt: OptionSpec, config: TweakConfig): String = when (opt) {
        is OptionSpec.Toggle -> if (config.bool(opt.key, opt.default)) "Включено" else "Выключено"
        is OptionSpec.SliderInt -> TweakConfig.format(opt, config.int(opt.key, opt.default))
    }

    /** Diff rows (title, old → new) for options that differ between [from] and [to]. */
    fun diffRows(spec: FeatureSpec, from: TweakConfig, to: TweakConfig): List<PlanRow> {
        val a = resolve(spec, from)
        val b = resolve(spec, to)
        val rows = ArrayList<PlanRow>()
        for (opt in spec.options) {
            val old = formatOption(opt, a)
            val new = formatOption(opt, b)
            if (old != new) rows += PlanRow(opt.title, old, new)
        }
        return rows
    }
}
