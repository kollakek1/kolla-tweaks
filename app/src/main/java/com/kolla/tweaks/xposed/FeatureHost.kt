package com.kolla.tweaks.xposed

import android.content.SharedPreferences
import android.util.Log
import io.github.libxposed.api.XposedInterface

/**
 * Reconciles installed suites with remote preferences for one target (process/package).
 *
 * - Missing preference key => disabled (safe default).
 * - Safe-mode key (`safe_mode`) => every suite is treated as off.
 * - Enabled suite not installed => install; on any throwable, roll back its partial hooks.
 * - Disabled suite installed => uninstall (unhook + cleanup).
 * - Preference changes arrive on a Binder thread; every entry point is synchronized.
 */
class FeatureHost(
    private val api: XposedInterface,
    private val log: (priority: Int, tag: String, msg: String, tr: Throwable?) -> Unit,
    private val suites: List<FeatureSuite> = FeatureCatalog.createSuites(),
) {
    private val installed = HashMap<String, FeatureInstall>()
    private val failing = HashSet<String>()
    private val suitesById = suites.associateBy { it.id }
    private var prefs: SharedPreferences? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var target: TargetInfo? = null

    @Synchronized
    fun attachPreferences(newPrefs: SharedPreferences?) {
        if (prefs === newPrefs) return
        prefs?.let { old -> listener?.let { old.unregisterOnSharedPreferenceChangeListener(it) } }
        prefs = newPrefs
        listener =
            if (newPrefs != null) {
                SharedPreferences.OnSharedPreferenceChangeListener { _, key -> onPreferenceChanged(key) }
                    .also { newPrefs.registerOnSharedPreferenceChangeListener(it) }
            } else {
                null
            }
        reconcileLocked()
    }

    /** Primary target is ready (first package loaded in a hooked process). */
    @Synchronized
    fun onTarget(newTarget: TargetInfo) {
        target = newTarget
        reconcileLocked()
    }

    /** Extra package loaded in the same process. Suites in this module target exact processes. */
    @Synchronized
    fun onAdditionalPackage(extra: TargetInfo) {
        log(Log.DEBUG, TAG, "additional package loaded: ${extra.packageName} in ${extra.processName}", null)
    }

    @Synchronized
    fun reconcile() {
        reconcileLocked()
    }

    private fun onPreferenceChanged(key: String?) {
        // Called by Vector on a Binder thread with the new value already applied to the map.
        val current = target
        if (current == null) {
            reconcileLocked()
            return
        }
        val config = ConfigView(prefs)
        val before = installed.keys.toList()
        reconcileLocked()
        for (id in before) {
            val suite = suitesById[id] ?: continue
            if (installed.containsKey(id)) {
                runCatching { suite.onConfigChanged(config, key) }
                    .onFailure { log(Log.WARN, TAG, "suite=$id onConfigChanged failed", it) }
            }
        }
    }

    private fun reconcileLocked() {
        val current = target ?: return
        val config = ConfigView(prefs)
        for (suite in suites) {
            if (!suite.appliesTo(current)) continue
            val want = config.enabled(suite.id)
            val have = installed[suite.id]
            if (want && have == null) {
                install(suite, current, config)
            } else if (!want && have != null) {
                uninstall(suite, current)
            }
        }
    }

    private fun install(suite: FeatureSuite, current: TargetInfo, config: ConfigView) {
        val installer = FeatureInstaller(api, suite.id)
        try {
            suite.install(installer, current, config)
            val install = installer.commit()
            installed[suite.id] = install
            failing.remove(suite.id)
            log(
                Log.INFO,
                TAG,
                "installed suite=${suite.id} hooks=${install.hookCount} target=${current.packageName ?: current.processName}",
                null,
            )
        } catch (t: Throwable) {
            installer.rollback()
            failing.add(suite.id)
            log(Log.ERROR, TAG, "install failed suite=${suite.id}; rolled back", t)
        }
    }

    private fun uninstall(suite: FeatureSuite, current: TargetInfo) {
        val install = installed.remove(suite.id) ?: return
        try {
            install.uninstall()
            log(
                Log.INFO,
                TAG,
                "uninstalled suite=${suite.id} target=${current.packageName ?: current.processName}",
                null,
            )
        } catch (t: Throwable) {
            log(Log.ERROR, TAG, "uninstall failed suite=${suite.id}", t)
        }
    }

    /** Hot reload: stop listeners and remove hooks/side effects owned by this generation. */
    @Synchronized
    fun teardown() {
        prefs?.let { p -> listener?.let { p.unregisterOnSharedPreferenceChangeListener(it) } }
        listener = null
        prefs = null
        val current = target
        installed.values.forEach { runCatching { it.uninstall() } }
        installed.clear()
        failing.clear()
        target = null
        if (current != null) log(Log.INFO, TAG, "host torn down for ${current.processName}", null)
    }

    companion object {
        const val TAG = "VectorContext"
    }
}
