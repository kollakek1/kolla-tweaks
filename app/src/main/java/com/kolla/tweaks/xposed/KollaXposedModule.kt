package com.kolla.tweaks.xposed

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.kolla.tweaks.feature.FeaturePrefs
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam

/**
 * The one and only Java entry class of the module (META-INF/xposed/java_init.list).
 *
 * One entry class is required for hot reload. The manager UI in the same APK is ordinary app
 * code: Vector never invokes it, and this class never references UI/Compose/service classes.
 * This module has no system_server suites, so `system_server` detaches immediately.
 */
class KollaXposedModule : XposedModule() {
    private var host: FeatureHost? = null
    private var prefs: SharedPreferences? = null
    private var processName: String = ""
    private var target: TargetInfo? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        processName = param.processName
        log(
            Log.INFO,
            TAG,
            "loaded process=$processName system=${param.isSystemServer} " +
                "framework=$frameworkName ($frameworkVersionCode) api=$apiVersion",
        )

        if (param.isSystemServer || !TargetRouting.isInterestingProcess(processName)) {
            log(Log.DEBUG, TAG, "not a target process; detaching from lifecycle callbacks")
            detach()
            return
        }

        prefs = fetchPrefs()
        host = FeatureHost(this, { priority, tag, msg, tr -> log(priority, tag, msg, tr) }).also { it.attachPreferences(prefs) }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onPackageLoaded(param: PackageLoadedParam) {
        // Package scope expands to every component process; only host processes stay attached.
        if (!TargetRouting.isInterestingProcess(processName)) return
        if (param.packageName !in TargetRouting.TARGET_PACKAGES) return
        val info =
            TargetInfo(
                processName = processName,
                isSystemServer = false,
                packageName = param.packageName,
                classLoader = param.defaultClassLoader,
                appInfo = param.applicationInfo,
            )
        if (!param.isFirstPackage) {
            host?.onAdditionalPackage(info)
            return
        }
        prefs = prefs ?: fetchPrefs()
        host?.attachPreferences(prefs)
        target = info
        host?.onTarget(info)
    }

    /**
     * Old generation. Stop everything owned by this generation before returning true.
     * Saved state contains only classloader-neutral values (framework objects, primitives,
     * strings, app classloaders), never instances of module-defined classes.
     */
    override fun onHotReloading(param: HotReloadingParam): Boolean {
        val current = target
        val saved = HashMap<String, Any?>()
        saved[KEY_PROCESS] = processName
        saved[KEY_PACKAGE] = current?.packageName
        saved[KEY_CLASSLOADER] = current?.classLoader
        saved[KEY_APP_INFO] = current?.appInfo
        param.setSavedInstanceState(saved)

        host?.teardown()
        host = null
        prefs = null
        target = null
        log(Log.INFO, TAG, "hot reload: old generation torn down in $processName")
        return true
    }

    /**
     * New generation. Package lifecycle callbacks are not replayed after hot reload, so restore
     * saved target info and reinstall suites that are still enabled in remote preferences.
     */
    override fun onHotReloaded(param: HotReloadedParam) {
        param.oldHookHandles.forEach { runCatching { it.unhook() } }

        val saved = param.savedInstanceState as? Map<*, *>
        processName = saved?.get(KEY_PROCESS) as? String ?: param.processName
        val pkg = saved?.get(KEY_PACKAGE) as? String
        val loader = saved?.get(KEY_CLASSLOADER) as? ClassLoader
        val appInfo = saved?.get(KEY_APP_INFO) as? ApplicationInfo

        prefs = fetchPrefs()
        host = FeatureHost(this, { priority, tag, msg, tr -> log(priority, tag, msg, tr) }).also { it.attachPreferences(prefs) }

        if (loader != null && pkg != null && TargetRouting.isInterestingProcess(processName)) {
            val info =
                TargetInfo(
                    processName = processName,
                    isSystemServer = false,
                    packageName = pkg,
                    classLoader = loader,
                    appInfo = appInfo,
                )
            target = info
            host?.onTarget(info)
        }
        log(Log.INFO, TAG, "hot reload: new generation installed in $processName (pkg=$pkg)")
    }

    private fun fetchPrefs(): SharedPreferences? =
        runCatching { getRemotePreferences(FeaturePrefs.GROUP) }
            .onFailure { log(Log.WARN, TAG, "remote preferences unavailable", it) }
            .getOrNull()


    companion object {
        /** Vector routes this exact tag into its module log (`vector-cli log cat`). */
        const val TAG = "VectorContext"
        private const val KEY_PROCESS = "process_name"
        private const val KEY_PACKAGE = "package_name"
        private const val KEY_CLASSLOADER = "class_loader"
        private const val KEY_APP_INFO = "app_info"
    }
}
