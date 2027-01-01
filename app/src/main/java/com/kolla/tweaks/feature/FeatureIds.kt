package com.kolla.tweaks.feature

/**
 * Feature ids shared by the manager UI and the hooked-process code. Keep them stable: they are
 * part of the remote-preferences contract (`feature_<id>_enabled`). No Android/libxposed imports.
 */
object FeatureIds {
    const val FULLSCREEN_AOD = "fullscreen_aod"
    const val NOTIF_GAP_FIX = "notif_gap_fix"
    const val COMPACT_CALL_BANNER = "compact_call_banner"
    const val DUAL_SIM_SIGNAL_STACK = "dual_sim_signal_stack"
    const val GAMECUBE_PANEL_TEMPS = "gamecube_panel_temps"
    const val GAMECUBE_PERF_STATS = "gamecube_perf_stats"

    val ALL: List<String> = listOf(
        FULLSCREEN_AOD,
        NOTIF_GAP_FIX,
        COMPACT_CALL_BANNER,
        DUAL_SIM_SIGNAL_STACK,
        GAMECUBE_PANEL_TEMPS,
        GAMECUBE_PERF_STATS,
    )
}

/**
 * libxposed remote-preferences layout. One group (`kolla_settings`) shared by the manager app
 * (read/write through IXposedService) and hooked processes (read-only, live change callbacks).
 * The manager's private SharedPreferences file uses the same name and is the local source of truth.
 */
object FeaturePrefs {
    const val GROUP = "kolla_settings"

    const val FEATURE_PREFIX = "feature_"
    const val ENABLED_SUFFIX = "_enabled"

    /** Global kill switch read by the module: when true every feature suite is treated as off. */
    const val SAFE_MODE = "safe_mode"

    /** Bumped whenever the manager pushes a new config bundle; reserved for future remote files. */
    const val CONFIG_VERSION = "config_version"

    /** Local-only keys (theme, restore point limit, …) are never mirrored to the daemon. */
    const val LOCAL_ONLY_PREFIX = "ui_"

    fun key(featureId: String): String = "$FEATURE_PREFIX${featureId}$ENABLED_SUFFIX"

    fun featureIdOf(key: String): String? =
        key.takeIf { it.startsWith(FEATURE_PREFIX) && it.endsWith(ENABLED_SUFFIX) }
            ?.removePrefix(FEATURE_PREFIX)
            ?.removeSuffix(ENABLED_SUFFIX)
}

/** Keys for per-feature options. Stored flat in the same preferences group as feature toggles. */
object OptionKeys {
    const val CALL_BANNER_ALL_APPS = "call_banner_all_apps"
    const val SIGNAL_STACK_HIDE_TYPE = "signal_stack_hide_type"
    const val SIGNAL_STACK_TYPE_SCALE = "signal_stack_type_scale"
}
