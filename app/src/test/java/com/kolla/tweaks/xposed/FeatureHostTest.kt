package com.kolla.tweaks.xposed

import android.content.SharedPreferences
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.feature.FeaturePrefs
import com.kolla.tweaks.feature.OptionKeys
import io.github.libxposed.api.XposedInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Executable
import java.lang.reflect.Proxy

/**
 * Pure-JVM tests for the hooked-process host: install/uninstall reconciliation, safe mode,
 * option change fan-out and teardown on hot reload. Uses an in-memory SharedPreferences and
 * dynamic proxies for the libxposed interfaces (no Android framework is invoked).
 */
class FeatureHostTest {

    // -------------------------------------------------------------- fakes

    private class FakePrefs(initial: Map<String, Any> = emptyMap()) : SharedPreferences {
        val map = HashMap<String, Any>(initial)
        private val listeners = LinkedHashSet<SharedPreferences.OnSharedPreferenceChangeListener>()

        fun putAndNotify(key: String, value: Any) {
            map[key] = value
            listeners.toList().forEach { it.onSharedPreferenceChanged(this, key) }
        }

        override fun getAll(): MutableMap<String, *> = HashMap(map)
        override fun getString(key: String, defValue: String?): String? = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            map[key] as? MutableSet<String> ?: defValues
        override fun getInt(key: String, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = map.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clear = false
            override fun putString(key: String, value: String?) = apply { pending[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?) = apply { pending[key] = values }
            override fun putInt(key: String, value: Int) = apply { pending[key] = value }
            override fun putLong(key: String, value: Long) = apply { pending[key] = value }
            override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
            override fun remove(key: String) = apply { pending[key] = null }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean {
                if (clear) map.clear()
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
                pending.clear()
                return true
            }
            override fun apply() {
                commit()
            }
        }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) {
            if (listener != null) listeners.add(listener)
        }

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) {
            listeners.remove(listener)
        }

        fun listenerCount(): Int = listeners.size
    }

    private class FakeHandle(
        val hookId: String?,
        private val origin: Executable,
    ) : XposedInterface.HookHandle {
        var unhooked = false
        override fun getExecutable(): Executable = origin
        override fun unhook() {
            unhooked = true
        }
        override fun getId(): String? = hookId
        override fun replaceHook(hooker: XposedInterface.Hooker): XposedInterface.HookHandle = this
    }

    private class HookBuilderImpl(
        private val origin: Executable,
        private val onIntercept: (FakeHandle) -> Unit,
    ) : XposedInterface.HookBuilder {
        private var id: String? = null
        private var priority: Int = XposedInterface.PRIORITY_DEFAULT
        private var mode: XposedInterface.ExceptionMode = XposedInterface.ExceptionMode.DEFAULT
        override fun setPriority(priority: Int): XposedInterface.HookBuilder = apply { this.priority = priority }
        override fun setExceptionMode(mode: XposedInterface.ExceptionMode): XposedInterface.HookBuilder =
            apply { this.mode = mode }
        override fun intercept(hooker: XposedInterface.Hooker): XposedInterface.HookHandle {
            val handle = FakeHandle(id, origin)
            onIntercept(handle)
            return handle
        }
        override fun setId(id: String?): XposedInterface.HookBuilder = apply { this.id = id }
    }

    private class HookRecorder {
        val handles = ArrayList<FakeHandle>()

        val api: XposedInterface = Proxy.newProxyInstance(
            XposedInterface::class.java.classLoader,
            arrayOf(XposedInterface::class.java),
        ) { _, method, args ->
            when (method.name) {
                "hook" -> HookBuilderImpl(args[0] as Executable) { handles.add(it) }
                "toString" -> "FakeXposedInterface"
                "hashCode" -> System.identityHashCode(this)
                else -> null
            }
        } as XposedInterface
    }

    private class FakeSuite(
        override val id: String,
        private val packageName: String = "com.android.systemui",
    ) : FeatureSuite {
        var installs = 0
        var uninstalls = 0
        val configKeys = ArrayList<String?>()
        var lastConfig: ConfigView? = null
        var uninstallCleanupRan = false

        override fun appliesTo(target: TargetInfo): Boolean =
            !target.isSystemServer && target.packageName == packageName

        override fun install(installer: FeatureInstaller, target: TargetInfo, config: ConfigView) {
            installs++
            lastConfig = config
            installer.hook(Dummy::class.java.getDeclaredMethod("run"), "probe") { chain -> chain.proceed() }
            installer.onUninstall {
                uninstallCleanupRan = true
            }
        }

        override fun onConfigChanged(config: ConfigView, key: String?) {
            configKeys.add(key)
            lastConfig = config
        }
    }

    private class Dummy {
        @Suppress("unused")
        fun run() = Unit
    }

    private fun target(pkg: String = "com.android.systemui"): TargetInfo =
        TargetInfo(processName = pkg, isSystemServer = false, packageName = pkg, classLoader = javaClass.classLoader)

    private fun host(
        prefs: SharedPreferences?,
        recorder: HookRecorder,
        suites: List<FeatureSuite>,
        logs: MutableList<String> = ArrayList(),
    ): FeatureHost = FeatureHost(
        api = recorder.api,
        log = { _, tag, msg, _ -> logs.add("$tag: $msg") },
        suites = suites,
    ).also { it.attachPreferences(prefs) }

    // -------------------------------------------------------------- tests

    @Test
    fun disabledByDefaultInstallsNothing() {
        val prefs = FakePrefs()
        val rec = HookRecorder()
        val suite = FakeSuite(FeatureIds.NOTIF_GAP_FIX)
        val h = host(prefs, rec, listOf(suite))
        h.onTarget(target())
        assertEquals(0, suite.installs)
        assertTrue(rec.handles.isEmpty())
    }

    @Test
    fun enablingInstallsAndDisablingUnhooksWithCleanup() {
        val prefs = FakePrefs()
        val rec = HookRecorder()
        val suite = FakeSuite(FeatureIds.NOTIF_GAP_FIX)
        val h = host(prefs, rec, listOf(suite))
        h.onTarget(target())
        assertEquals(0, suite.installs)

        prefs.putAndNotify(FeaturePrefs.key(FeatureIds.NOTIF_GAP_FIX), true)
        assertEquals(1, suite.installs)
        assertEquals(1, rec.handles.size)
        assertFalse(rec.handles[0].unhooked)
        assertEquals("${FeatureIds.NOTIF_GAP_FIX}:probe", rec.handles[0].hookId)

        prefs.putAndNotify(FeaturePrefs.key(FeatureIds.NOTIF_GAP_FIX), false)
        assertEquals(1, suite.uninstalls + if (suite.uninstallCleanupRan) 1 else 0)
        assertTrue(rec.handles[0].unhooked)
        assertTrue(suite.uninstallCleanupRan)
    }

    @Test
    fun optionChangeKeepsSuiteInstalledAndNotifiesIt() {
        val key = FeaturePrefs.key(FeatureIds.COMPACT_CALL_BANNER)
        val prefs = FakePrefs(mapOf(key to true, OptionKeys.CALL_BANNER_ALL_APPS to true))
        val rec = HookRecorder()
        val suite = FakeSuite(FeatureIds.COMPACT_CALL_BANNER)
        val h = host(prefs, rec, listOf(suite))
        h.onTarget(target())
        assertEquals(1, suite.installs)
        assertTrue(suite.lastConfig!!.bool(OptionKeys.CALL_BANNER_ALL_APPS, false))

        prefs.putAndNotify(OptionKeys.CALL_BANNER_ALL_APPS, false)
        assertEquals(1, suite.installs) // no reinstall
        assertEquals(1, rec.handles.size)
        assertEquals(listOf<String?>(OptionKeys.CALL_BANNER_ALL_APPS), suite.configKeys)
        assertFalse(suite.lastConfig!!.bool(OptionKeys.CALL_BANNER_ALL_APPS, true))
    }

    @Test
    fun onlyMatchingPackageIsServed() {
        val prefs = FakePrefs(mapOf(FeaturePrefs.key(FeatureIds.NOTIF_GAP_FIX) to true))
        val rec = HookRecorder()
        val suite = FakeSuite(FeatureIds.NOTIF_GAP_FIX, packageName = "com.android.systemui")
        val h = host(prefs, rec, listOf(suite))
        h.onTarget(target("com.vivo.gamecube"))
        assertEquals(0, suite.installs)

        // In the same host a system_server target must never install package suites either.
        h.onTarget(TargetInfo("system_server", true, "android", javaClass.classLoader, null))
        assertEquals(0, suite.installs)
    }

    @Test
    fun safeModeUninstallsEverythingAndRestoresWhenCleared() {
        val key = FeaturePrefs.key(FeatureIds.DUAL_SIM_SIGNAL_STACK)
        val prefs = FakePrefs(mapOf(key to true))
        val rec = HookRecorder()
        val suite = FakeSuite(FeatureIds.DUAL_SIM_SIGNAL_STACK)
        val h = host(prefs, rec, listOf(suite))
        h.onTarget(target())
        assertEquals(1, suite.installs)
        assertEquals(1, rec.handles.size)

        prefs.putAndNotify(FeaturePrefs.SAFE_MODE, true)
        assertTrue(rec.handles[0].unhooked)
        assertEquals(1, suite.uninstalls + if (suite.uninstallCleanupRan) 1 else 0)

        // While safe mode is on, enabling a feature key must not install anything.
        prefs.putAndNotify(FeaturePrefs.key(FeatureIds.COMPACT_CALL_BANNER), true)
        assertFalse(suite.lastConfig!!.enabled(FeatureIds.DUAL_SIM_SIGNAL_STACK))

        prefs.putAndNotify(FeaturePrefs.SAFE_MODE, false)
        assertEquals(2, suite.installs)
        assertEquals(2, rec.handles.size)
        assertFalse(rec.handles[1].unhooked)
    }

    @Test
    fun teardownUnregistersListenerAndUnhooks() {
        val key = FeaturePrefs.key(FeatureIds.GAMECUBE_PANEL_TEMPS)
        val prefs = FakePrefs(mapOf(key to true))
        val rec = HookRecorder()
        val suite = FakeSuite(FeatureIds.GAMECUBE_PANEL_TEMPS, packageName = "com.vivo.gamecube")
        val h = host(prefs, rec, listOf(suite))
        h.onTarget(target("com.vivo.gamecube"))
        assertEquals(1, rec.handles.size)
        assertEquals(1, prefs.listenerCount())

        h.teardown()
        assertTrue(rec.handles[0].unhooked)
        assertTrue(suite.uninstallCleanupRan)
        assertEquals(0, prefs.listenerCount())

        // After teardown further pref changes do nothing.
        prefs.putAndNotify(key, false)
        assertEquals(1, suite.installs)
    }

    @Test
    fun brokenSuiteDoesNotBreakOtherSuites() {
        val a = FeaturePrefs.key(FeatureIds.NOTIF_GAP_FIX)
        val b = FeaturePrefs.key(FeatureIds.DUAL_SIM_SIGNAL_STACK)
        val prefs = FakePrefs(mapOf(a to true, b to true))
        val rec = HookRecorder()
        val broken = object : FeatureSuite {
            override val id: String = FeatureIds.NOTIF_GAP_FIX
            override fun appliesTo(target: TargetInfo): Boolean = true
            override fun install(installer: FeatureInstaller, target: TargetInfo, config: ConfigView) {
                installer.hook(Dummy::class.java.getDeclaredMethod("run"), "half") { chain -> chain.proceed() }
                error("missing class on this ROM")
            }
        }
        val good = FakeSuite(FeatureIds.DUAL_SIM_SIGNAL_STACK)
        val logs = ArrayList<String>()
        val h = host(prefs, rec, listOf(broken, good), logs)
        h.onTarget(target())
        // Broken suite rolled back its partial hook; the healthy one is installed.
        assertEquals(1, good.installs)
        assertEquals(2, rec.handles.size)
        assertTrue(rec.handles[0].unhooked) // the half-registered hook of the broken suite
        assertNotNull(logs.firstOrNull { it.contains("install failed suite=${FeatureIds.NOTIF_GAP_FIX}") })
    }

    @Test
    fun installFailureIsRetriedOnNextReconcile() {
        val key = FeaturePrefs.key(FeatureIds.NOTIF_GAP_FIX)
        val prefs = FakePrefs(mapOf(key to true))
        val rec = HookRecorder()
        var fail = true
        val suite = object : FeatureSuite {
            override val id: String = FeatureIds.NOTIF_GAP_FIX
            override fun appliesTo(target: TargetInfo): Boolean = true
            override fun install(installer: FeatureInstaller, target: TargetInfo, config: ConfigView) {
                if (fail) error("not ready")
                installer.hook(Dummy::class.java.getDeclaredMethod("run"), "ok") { chain -> chain.proceed() }
            }
        }
        val h = host(prefs, rec, listOf(suite))
        h.onTarget(target())
        assertTrue(rec.handles.isEmpty())
        fail = false
        h.reconcile()
        assertEquals(1, rec.handles.size)
    }
}
