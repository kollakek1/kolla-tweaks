package com.kolla.tweaks.xposed.suites

import android.util.Log
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.xposed.ConfigView
import com.kolla.tweaks.xposed.FeatureInstaller
import com.kolla.tweaks.xposed.FeatureSuite
import com.kolla.tweaks.xposed.TargetInfo

/**
 * Live CPU/battery temperatures inside the GameCube performance panel
 * (`com.vivo.gamecube`, OriginOS 5, 6 & 7).
 *
 * Ported from OriginHooks `GameCubePanelTempsHook` + the `PKG_VIVO_GAMECUBE` branch of
 * `OriginHooksModule` (which skips the `:daemon` process; Kolla's `TargetRouting` already
 * limits this module to the main `com.vivo.gamecube` process).
 *
 * How it plugs into Kolla:
 *  - `FeatureHost` installs/uninstalls the suite from `feature_gamecube_panel_temps_enabled`
 *    (and `safe_mode`), so there is no in-suite `runHookInstall` gate; the controller keeps
 *    upstream's call-time gate, refreshed live from `config.enabled(id)` and on every
 *    `onConfigChanged` callback;
 *  - `OriginHooksModule.onPrefsChanged` forwarding is replaced by [onConfigChanged];
 *  - `OriginHooksModule.onHotReloading`'s `cleanupForHotReload()` call is replaced by
 *    `installer.onUninstall`, which also runs when the tweak is switched off;
 *  - there are no options, so the only relevant preference keys are the feature toggle
 *    (and `safe_mode`).
 */
class GameCubePanelTempsSuite : FeatureSuite {
    override val id: String = FeatureIds.GAMECUBE_PANEL_TEMPS

    /** Controller of the current install; null while uninstalled. */
    @Volatile
    private var controller: GameCubePanelTempsController? = null

    override fun appliesTo(target: TargetInfo): Boolean =
        !target.isSystemServer && target.packageName == PKG_GAMECUBE

    override fun install(installer: FeatureInstaller, target: TargetInfo, config: ConfigView) {
        val classLoader = target.classLoader ?: error("no GameCube classloader")
        val current = GameCubePanelTempsController(installer, id, config)
        controller = current
        installer.onUninstall {
            current.cleanupForHotReload()
            if (controller === current) controller = null
            installer.api.log(Log.INFO, LOG_TAG, "GameCube panel temps uninstalled")
        }
        current.install(classLoader)
        installer.api.log(
            Log.INFO,
            LOG_TAG,
            "GameCubePanelTemps installed in ${target.processName} " +
                "(enabled=${current.isEnabledNow()})",
        )
    }

    override fun onConfigChanged(config: ConfigView, key: String?) {
        controller?.onRemotePrefsChanged(config, key)
    }

    companion object {
        private const val LOG_TAG = "VectorContext"
        private const val PKG_GAMECUBE = "com.vivo.gamecube"
    }
}
