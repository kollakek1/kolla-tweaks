package com.kolla.tweaks.core.store

import android.content.Context
import android.content.SharedPreferences
import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.RestorePoint
import com.kolla.tweaks.feature.RestartTarget

/**
 * Engine metadata stored in the separate `kolla_meta` SharedPreferences file (never mirrored to
 * Vector): journal, restore points, restore point limit and persisted pending/verified markers.
 *
 * All read-modify-write methods are synchronized so concurrent refresh/mutation coroutines never
 * lose journal entries or restore points.
 */
class MetaStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ journal

    @Synchronized
    fun journal(): List<JournalEntry> = JournalCodec.decode(prefs.getString(KEY_JOURNAL, null))

    @Synchronized
    fun appendJournal(entry: JournalEntry, cap: Int = JournalCodec.MAX_ENTRIES): List<JournalEntry> {
        val list = JournalCodec.append(journal(), entry, cap)
        prefs.edit().putString(KEY_JOURNAL, JournalCodec.encode(list)).commit()
        return list
    }

    @Synchronized
    fun saveJournal(entries: List<JournalEntry>) {
        val capped = entries.take(JournalCodec.MAX_ENTRIES)
        prefs.edit().putString(KEY_JOURNAL, JournalCodec.encode(capped)).commit()
    }

    // ------------------------------------------------------------------ restore points

    @Synchronized
    fun restorePoints(): List<RestorePoint> =
        RestorePointCodec.decode(prefs.getString(KEY_POINTS, null)).sortedByDescending { it.timestamp }

    @Synchronized
    fun saveRestorePoints(points: List<RestorePoint>): Boolean =
        prefs.edit()
            .putString(KEY_POINTS, RestorePointCodec.encode(points.sortedByDescending { it.timestamp }))
            .commit()

    @Synchronized
    fun restoreLimit(): Int =
        runCatching { prefs.getInt(KEY_LIMIT, DEFAULT_LIMIT) }.getOrDefault(DEFAULT_LIMIT)
            .coerceIn(MIN_LIMIT, MAX_LIMIT)

    @Synchronized
    fun setRestoreLimit(limit: Int) {
        prefs.edit().putInt(KEY_LIMIT, limit.coerceIn(MIN_LIMIT, MAX_LIMIT)).commit()
    }

    // ------------------------------------------------------------------ pending restart markers

    @Synchronized
    fun pendingRestart(featureId: String): RestartTarget? {
        val raw = prefs.getString(pendingKey(featureId), null) ?: return null
        return RestartTarget.entries.firstOrNull { it.name == raw }
    }

    @Synchronized
    fun setPendingRestart(featureId: String, target: RestartTarget?) {
        val editor = prefs.edit()
        if (target == null) editor.remove(pendingKey(featureId))
        else editor.putString(pendingKey(featureId), target.name)
        editor.commit()
    }

    @Synchronized
    fun setVerifiedAt(featureId: String, value: Long?) {
        val editor = prefs.edit()
        if (value == null) editor.remove(verifiedKey(featureId))
        else editor.putLong(verifiedKey(featureId), value)
        editor.commit()
    }

    @Synchronized
    fun verifiedAt(featureId: String): Long? {
        val key = verifiedKey(featureId)
        return if (prefs.contains(key)) prefs.getLong(key, 0L) else null
    }

    /** system_server pid captured right before Fullscreen AOD triggers its soft reboot. */
    @Synchronized
    fun pendingSsPid(featureId: String): Long? {
        val key = pendingPidKey(featureId)
        return if (prefs.contains(key)) prefs.getLong(key, 0L) else null
    }

    @Synchronized
    fun setPendingSsPid(featureId: String, pid: Long?) {
        val editor = prefs.edit()
        if (pid == null) editor.remove(pendingPidKey(featureId))
        else editor.putLong(pendingPidKey(featureId), pid)
        editor.commit()
    }

    companion object {
        const val NAME = "kolla_meta"
        const val DEFAULT_LIMIT = 10
        const val MIN_LIMIT = 3
        const val MAX_LIMIT = 30

        private const val KEY_JOURNAL = "journal"
        private const val KEY_POINTS = "restore_points"
        private const val KEY_LIMIT = "restore_limit"

        fun pendingKey(featureId: String): String = "pending_restart_$featureId"
        fun verifiedKey(featureId: String): String = "verified_at_$featureId"
        fun pendingPidKey(featureId: String): String = "pending_ss_pid_$featureId"
    }
}
