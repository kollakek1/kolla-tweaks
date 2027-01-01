package com.kolla.tweaks.feature

/**
 * Normalized option values of one tweak. Only the types the catalog actually uses are modelled:
 * booleans (toggles) and ints (sliders). Missing keys fall back to the option's default.
 */
data class TweakConfig(
    val booleans: Map<String, Boolean> = emptyMap(),
    val ints: Map<String, Int> = emptyMap(),
) {
    fun bool(key: String, default: Boolean = false): Boolean = booleans[key] ?: default
    fun int(key: String, default: Int = 0): Int = ints[key] ?: default

    fun withBoolean(key: String, value: Boolean): TweakConfig =
        copy(booleans = booleans + (key to value))

    fun withInt(key: String, value: Int): TweakConfig = copy(ints = ints + (key to value))

    /** Drops keys that are not declared by [options] and clamps out-of-range ints. */
    fun normalized(options: List<OptionSpec>): TweakConfig {
        var b = booleans
        var i = ints
        val boolKeys = options.filter { it is OptionSpec.Toggle }.map { it.key }.toSet()
        val intKeys = options.filter { it is OptionSpec.SliderInt }.map { it.key }.toSet()
        b = b.filterKeys { it in boolKeys }
        i = i.filterKeys { it in intKeys }
        for (opt in options) {
            if (opt is OptionSpec.SliderInt && i.containsKey(opt.key)) {
                val v = i.getValue(opt.key).coerceIn(opt.min, opt.max)
                i = i + (opt.key to snapToStep(v, opt))
            }
        }
        return TweakConfig(b, i)
    }

    /** Resolves this config against [options], filling defaults for missing keys. */
    fun resolved(options: List<OptionSpec>): TweakConfig {
        var result = normalized(options)
        for (opt in options) {
            when (opt) {
                is OptionSpec.Toggle -> if (!result.booleans.containsKey(opt.key)) {
                    result = result.withBoolean(opt.key, opt.default)
                }
                is OptionSpec.SliderInt -> if (!result.ints.containsKey(opt.key)) {
                    result = result.withInt(opt.key, opt.default)
                }
            }
        }
        return result
    }

    fun isEmpty(): Boolean = booleans.isEmpty() && ints.isEmpty()

    companion object {
        val EMPTY = TweakConfig()

        fun snapToStep(value: Int, spec: OptionSpec.SliderInt): Int {
            if (spec.step <= 1) return value.coerceIn(spec.min, spec.max)
            val offset = value - spec.min
            val snapped = spec.min + Math.round(offset / spec.step.toDouble()).toInt() * spec.step
            return snapped.coerceIn(spec.min, spec.max)
        }

        /** For UI labels: "60 %", "100 %". */
        fun format(spec: OptionSpec.SliderInt, value: Int): String = "$value${spec.unit}"
    }
}
