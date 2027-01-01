package com.kolla.tweaks.xposed

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import com.kolla.tweaks.feature.FeaturePrefs
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.reflect.Executable

/** What the host is currently initialising. Never store this class in hot-reload saved state. */
class TargetInfo(
    val processName: String,
    val isSystemServer: Boolean,
    val packageName: String? = null,
    val classLoader: ClassLoader? = null,
    val appInfo: ApplicationInfo? = null,
)

/** Read-only view of remote preferences with safe defaults (missing key = off). */
class ConfigView(private val prefs: SharedPreferences?) {
    val loaded: Boolean get() = prefs != null

    /** Global kill switch: when enabled every feature suite is treated as off. */
    val safeMode: Boolean
        get() = runCatching { prefs?.getBoolean(FeaturePrefs.SAFE_MODE, false) == true }.getOrDefault(false)

    fun enabled(featureId: String, default: Boolean = false): Boolean {
        if (safeMode) return false
        return runCatching { prefs?.getBoolean(FeaturePrefs.key(featureId), default) ?: default }
            .getOrDefault(default)
    }

    fun bool(key: String, default: Boolean = false): Boolean =
        runCatching { prefs?.getBoolean(key, default) ?: default }.getOrDefault(default)

    fun int(key: String, default: Int = 0): Int =
        runCatching { prefs?.getInt(key, default) ?: default }.getOrDefault(default)

    fun long(key: String, default: Long = 0L): Long =
        runCatching { prefs?.getLong(key, default) ?: default }.getOrDefault(default)

    fun string(key: String, default: String? = null): String? =
        runCatching { prefs?.getString(key, default) ?: default }.getOrDefault(default)
}

/**
 * A feature suite owns the hooks of one feature. Implementations live in the module APK
 * (any package) and are referenced from [FeatureCatalog]; they run in the hooked process.
 */
interface FeatureSuite {
    val id: String

    /** Cheap check against the current package/process/system_server target. */
    fun appliesTo(target: TargetInfo): Boolean

    /**
     * Install hooks and any reversible state changes. Register every hook through [installer]
     * so a failure halfway through can be rolled back by the host.
     */
    fun install(installer: FeatureInstaller, target: TargetInfo, config: ConfigView)

    /**
     * Called on every remote-preferences change while the suite is installed. Suites that cache
     * option values must re-read them here (feature toggles are handled by the host).
     */
    fun onConfigChanged(config: ConfigView, key: String?) {}
}

/**
 * Collects hook handles and cleanup actions for one install attempt. If anything throws,
 * FeatureHost calls [rollback]; if it succeeds, [commit] hands ownership to FeatureHost.
 */
class FeatureInstaller(val api: XposedInterface, private val featureId: String) {
    private val handles = ArrayList<HookHandle>()
    private val cleanups = ArrayList<() -> Unit>()

    /**
     * Hooks with a stable id prefixed by the feature id, unique per executable + module.
     * [exceptionMode] null keeps the module default (protective, from module.prop).
     */
    fun hook(
        origin: Executable,
        id: String,
        exceptionMode: XposedInterface.ExceptionMode? = null,
        hooker: Hooker,
    ): HookHandle {
        val builder = api.hook(origin).setId("$featureId:$id")
        if (exceptionMode != null) builder.setExceptionMode(exceptionMode)
        return builder.intercept(hooker).also { handles.add(it) }
    }

    /** Register a reversible side effect (restore a field, stop a thread, unregister a receiver). */
    fun onUninstall(block: () -> Unit) {
        cleanups.add(block)
    }

    fun commit(): FeatureInstall = FeatureInstall(handles.toList(), cleanups.toList())

    fun rollback() {
        handles.asReversed().forEach { runCatching { it.unhook() } }
        cleanups.asReversed().forEach { runCatching { it() } }
        handles.clear()
        cleanups.clear()
    }
}

/** Live installation owned by FeatureHost. Uninstall is idempotent enough to call twice. */
class FeatureInstall(
    private val handles: List<HookHandle>,
    private val cleanups: List<() -> Unit>,
) {
    val hookCount: Int get() = handles.size

    fun uninstall() {
        handles.forEach { runCatching { it.unhook() } }
        cleanups.asReversed().forEach { runCatching { it() } }
    }
}
