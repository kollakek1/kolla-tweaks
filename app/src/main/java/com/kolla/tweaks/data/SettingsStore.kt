package com.kolla.tweaks.data

import android.content.Context
import android.content.SharedPreferences
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.FeaturePrefs
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.OptionSpec
import com.kolla.tweaks.feature.TweakConfig
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Manager-app side settings with a libxposed remote mirror.
 *
 * - Source of truth: the app's private `kolla_settings` SharedPreferences. It works even when
 *   Vector is absent or the service binder is not bound.
 * - Mirror: libxposed remote preferences group `kolla_settings` (daemon SQLite). Hooked
 *   processes read it read-only and receive live diff callbacks.
 * - Every remote write goes through one Editor so hooked processes receive one diff bundle.
 * - Keys starting with `ui_` are local-only and never mirrored.
 */
object SettingsStore {
    /** Local mirror file + remote group share the name on purpose. */
    const val LOCAL_NAME = FeaturePrefs.GROUP

    fun local(context: Context): SharedPreferences =
        context.getSharedPreferences(LOCAL_NAME, Context.MODE_PRIVATE)

    fun ui(context: Context): SharedPreferences =
        context.getSharedPreferences("kolla_ui", Context.MODE_PRIVATE)

    fun remote(service: XposedService?): SharedPreferences? =
        service?.let { runCatching { it.getRemotePreferences(FeaturePrefs.GROUP) }.getOrNull() }

    // ---------------------------------------------------------------- reads (local wins)

    fun isEnabled(context: Context, featureId: String): Boolean =
        local(context).getBoolean(FeaturePrefs.key(featureId), false)

    fun readBoolean(context: Context, key: String, default: Boolean = false): Boolean =
        runCatching { local(context).getBoolean(key, default) }.getOrDefault(default)

    fun readInt(context: Context, key: String, default: Int = 0): Int =
        runCatching { local(context).getInt(key, default) }.getOrDefault(default)

    fun readString(context: Context, key: String, default: String? = null): String? =
        runCatching { local(context).getString(key, default) }.getOrDefault(default)

    fun isSafeMode(context: Context): Boolean =
        readBoolean(context, FeaturePrefs.SAFE_MODE, false)

    /** Reads saved option values for [spec], normalized and filled with catalog defaults. */
    fun readConfig(context: Context, spec: FeatureSpec): TweakConfig {
        if (spec.options.isEmpty()) return TweakConfig.EMPTY
        val prefs = local(context)
        val booleans = HashMap<String, Boolean>()
        val ints = HashMap<String, Int>()
        for (opt in spec.options) {
            when (opt) {
                is OptionSpec.Toggle -> booleans[opt.key] =
                    runCatching { prefs.getBoolean(opt.key, opt.default) }.getOrDefault(opt.default)
                is OptionSpec.SliderInt -> ints[opt.key] =
                    runCatching { prefs.getInt(opt.key, opt.default) }.getOrDefault(opt.default)
            }
        }
        return TweakConfig(booleans, ints).normalized(spec.options).resolved(spec.options)
    }

    /** Snapshot of every feature's saved config for restore points / backups. */
    fun readAllSaved(context: Context): Map<String, SavedSnapshot> =
        KollaCatalog.features.associate { spec ->
            spec.id to SavedSnapshot(
                enabled = isEnabled(context, spec.id),
                options = readConfig(context, spec),
            )
        }

    data class SavedSnapshot(val enabled: Boolean, val options: TweakConfig)

    // ---------------------------------------------------------------- writes

    /** Persists one value locally, then mirrors it. Returns true when the remote mirror succeeded. */
    suspend fun writeValue(
        context: Context,
        service: XposedService?,
        key: String,
        value: Any?,
    ): Boolean = withContext(Dispatchers.IO) {
        val localEditor = local(context).edit()
        localEditor.putValue(key, value)
        localEditor.commit()
        if (key.startsWith(FeaturePrefs.LOCAL_ONLY_PREFIX)) return@withContext true
        val remote = remote(service) ?: return@withContext false
        runCatching {
            val editor = remote.edit()
            editor.putValue(key, value)
            editor.commit()
        }.getOrDefault(false)
    }

    /** Writes several keys as one local transaction and one remote diff bundle. */
    suspend fun writeValues(
        context: Context,
        service: XposedService?,
        values: Map<String, Any?>,
    ): Boolean = withContext(Dispatchers.IO) {
        if (values.isEmpty()) return@withContext true
        val localEditor = local(context).edit()
        val remoteEditor = remote(service)?.edit()
        for ((key, value) in values) {
            localEditor.putValue(key, value)
            if (remoteEditor != null && !key.startsWith(FeaturePrefs.LOCAL_ONLY_PREFIX)) {
                remoteEditor.putValue(key, value)
            }
        }
        localEditor.commit()
        if (remoteEditor == null) return@withContext false
        runCatching { remoteEditor.commit() }.getOrDefault(false)
    }

    /**
     * Called when IXposedService binds: copies local keys that are missing or differ into remote
     * in a single edit. Never clears the group, so hooked processes do not see a transient
     * all-off state. Skips `ui_*` keys.
     */
    suspend fun syncLocalToRemote(context: Context, service: XposedService?): Int =
        withContext(Dispatchers.IO) {
            val remote = remote(service) ?: return@withContext 0
            val localAll = local(context).all
            if (localAll.isEmpty()) return@withContext 0
            val remoteAll = runCatching { remote.all }.getOrDefault(emptyMap())
            val editor = remote.edit()
            var changed = 0
            for ((key, value) in localAll) {
                if (key.startsWith(FeaturePrefs.LOCAL_ONLY_PREFIX) || value == null) continue
                if (remoteAll[key] == value) continue
                editor.putValue(key, value)
                changed++
            }
            if (changed == 0) return@withContext 0
            val ok = runCatching { editor.commit() }.getOrDefault(false)
            if (ok) changed else 0
        }

    private fun SharedPreferences.Editor.putValue(key: String, value: Any?): SharedPreferences.Editor =
        when (value) {
            null -> remove(key)
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Float -> putFloat(key, value)
            is String -> putString(key, value)
            is Set<*> -> {
                @Suppress("UNCHECKED_CAST")
                putStringSet(key, (value as Set<String>).toSet())
            }
            else -> throw IllegalArgumentException("Unsupported preference type for $key: ${value::class}")
        }
}
