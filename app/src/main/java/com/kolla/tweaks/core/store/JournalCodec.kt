package com.kolla.tweaks.core.store

import com.kolla.tweaks.core.model.JournalEntry
import com.kolla.tweaks.core.model.JournalKind
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Pure-Kotlin JSON codec for the action journal (stored in `kolla_meta` and optionally exported
 * inside backup files). No Android imports so it is unit-testable on the JVM.
 *
 * Format: JSON array, newest entry first. Unknown/corrupt entries are skipped on decode.
 */
object JournalCodec {
    /** Journal is capped at 200 newest entries. */
    const val MAX_ENTRIES = 200

    fun toJson(entry: JournalEntry): JSONObject = JSONObject().apply {
        put("id", entry.id)
        put("timestamp", entry.timestamp)
        put("kind", entry.kind.name)
        if (entry.featureId != null) put("featureId", entry.featureId) else put("featureId", JSONObject.NULL)
        put("title", entry.title)
        put("detail", entry.detail)
        put("success", entry.success)
    }

    fun fromJson(obj: JSONObject): JournalEntry? = runCatching {
        val kind = JournalKind.valueOf(obj.getString("kind"))
        val featureId = if (obj.isNull("featureId")) null else obj.optString("featureId").takeIf { it.isNotEmpty() }
        JournalEntry(
            id = obj.optString("id").takeIf { it.isNotEmpty() } ?: UUID.randomUUID().toString(),
            timestamp = obj.optLong("timestamp", 0L),
            kind = kind,
            featureId = featureId,
            title = obj.optString("title", ""),
            detail = obj.optString("detail", ""),
            success = obj.optBoolean("success", true),
        )
    }.getOrNull()

    fun toJsonArray(entries: List<JournalEntry>): JSONArray {
        val array = JSONArray()
        for (entry in entries) array.put(toJson(entry))
        return array
    }

    fun fromJsonArray(array: JSONArray?): List<JournalEntry> {
        if (array == null) return emptyList()
        val out = ArrayList<JournalEntry>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            fromJson(obj)?.let { out += it }
        }
        return out
    }

    fun encode(entries: List<JournalEntry>): String = toJsonArray(entries).toString()

    fun decode(json: String?): List<JournalEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { fromJsonArray(JSONArray(json)) }.getOrDefault(emptyList())
    }

    /** Prepends [entry] (newest first) and keeps at most [cap] entries. */
    fun append(existing: List<JournalEntry>, entry: JournalEntry, cap: Int = MAX_ENTRIES): List<JournalEntry> =
        (listOf(entry) + existing).take(cap.coerceAtLeast(1))
}
