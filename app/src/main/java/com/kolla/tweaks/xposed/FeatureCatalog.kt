package com.kolla.tweaks.xposed

import com.kolla.tweaks.xposed.suites.CompactCallBannerSuite
import com.kolla.tweaks.xposed.suites.DualSimSignalStackSuite
import com.kolla.tweaks.xposed.suites.GameCubePanelTempsSuite
import com.kolla.tweaks.xposed.suites.GameCubePerfStatsSuite
import com.kolla.tweaks.xposed.suites.NotifGapFixSuite

/**
 * The single list of feature suites. Direct constructor references (no reflection, no
 * ServiceLoader) keep R8 able to see and keep every suite, wherever its package lives.
 * Add one line per new suite; nothing else in the host needs to change.
 */
object FeatureCatalog {
    fun createSuites(): List<FeatureSuite> =
        listOf(
            NotifGapFixSuite(),
            CompactCallBannerSuite(),
            DualSimSignalStackSuite(),
            GameCubePanelTempsSuite(),
            GameCubePerfStatsSuite(),
        )
}

/**
 * Which processes this module wants to stay loaded in. Vector expands a package scope to every
 * component process of that package; everything else detaches in `onModuleLoaded`.
 */
object TargetRouting {
    const val PKG_SYSTEMUI = "com.android.systemui"
    const val PKG_GAMECUBE = "com.vivo.gamecube"

    /** Exact process names that host at least one suite. GameCube's `:daemon` is excluded. */
    val TARGET_PROCESSES: Set<String> = setOf(PKG_SYSTEMUI, PKG_GAMECUBE)

    val TARGET_PACKAGES: Set<String> = setOf(PKG_SYSTEMUI, PKG_GAMECUBE)

    fun isInterestingProcess(processName: String): Boolean = processName in TARGET_PROCESSES
}
