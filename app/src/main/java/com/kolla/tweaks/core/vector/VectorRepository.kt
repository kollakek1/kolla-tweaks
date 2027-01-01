package com.kolla.tweaks.core.vector

import com.kolla.tweaks.core.model.OperationResult
import com.kolla.tweaks.core.model.VectorSnapshot
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.flow.StateFlow

/** What the manager app uses to talk to Vector (LSPosed): binder service + root CLI fallback. */
interface VectorRepository {
    val snapshot: StateFlow<VectorSnapshot>

    /** Currently bound IXposedService, or null. Used by SettingsStore to mirror prefs to Vector. */
    val service: XposedService?

    /** Re-reads service state, running targets and (when root is available) CLI state. */
    suspend fun refresh()

    /**
     * Grants [scopes] to com.kolla.tweaks through `vector-cli scope add` (which also enables the
     * module). Never overwrites existing scope rows: union-safe. Requires root.
     */
    suspend fun grantScopes(scopes: List<String>): OperationResult

    /** Hot-reloads the module in all running targets via IXposedService (API 102). */
    suspend fun hotReload(): OperationResult

    /** Recent module log lines (Vector module log via CLI, falling back to logcat). */
    suspend fun fetchModuleLog(maxLines: Int = 200): String
}
