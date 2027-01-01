package com.kolla.tweaks

import android.content.Context
import com.kolla.tweaks.core.DefaultKollaEngine
import com.kolla.tweaks.core.DiagnosticsRunner
import com.kolla.tweaks.core.KollaEngine
import com.kolla.tweaks.core.RootShell
import com.kolla.tweaks.core.vector.DefaultVectorRepository
import com.kolla.tweaks.core.vector.VectorRepository
import com.kolla.tweaks.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Manual dependency container shared by the whole app process. The module half
 * (package `xposed`) never references this class; it lives in Vector's injection classloader.
 */
class KollaContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val rootShell: RootShell = RootShell()
    val vector: VectorRepository = DefaultVectorRepository(appContext)
    val diagnostics: DiagnosticsRunner = DiagnosticsRunner(appContext, rootShell, vector)
    val engine: KollaEngine = DefaultKollaEngine(appContext, rootShell, vector, diagnostics)

    init {
        // When Vector's service binder arrives (or its scope changes), push local prefs to the
        // daemon in one bundle and re-probe everything.
        appScope.launch {
            vector.snapshot
                .map { it.bound to it.scopes }
                .distinctUntilChanged()
                .collect { (bound, _) ->
                    if (bound) {
                        runCatching { SettingsStore.syncLocalToRemote(appContext, vector.service) }
                        runCatching { engine.refresh() }
                    }
                }
        }
    }
}
