package com.kolla.tweaks.core.store

import com.kolla.tweaks.core.model.RestorePoint
import com.kolla.tweaks.core.model.SavedFeatureConfig
import com.kolla.tweaks.feature.TweakConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure-Kotlin JSON codec for local restore points (stored as one JSON array in `kolla_meta`,
 * newest first). No Android imports so it is unit-testable on the JVM.
 */
object RestorePointCodec {
    fun toJson(point: RestorePoint): JSONObject {
        val features = JSONObject()
        for ((id, cfg) in point.features) {
            val booleans = JSONObject()
            for ((k, v) in cfg.options.booleans) booleans.put(k, v)
            val ints = JSONObject()
            for ((k, v) in cfg.options.ints) ints.put(k, v)
            val options = JSONObject().put("booleans", booleans).put("ints", ints)
            features.put(id, JSONObject().put("enabled", cfg.enabled).put("options", options))
        }
        return JSONObject()
            .put("id", point.id)
            .put("timestamp", point.timestamp)
            .put("reason", point.reason)
            .put("auto", point.auto)
            .put("safeMode", point.safeMode)
            .put("features", features)
    }

    fun fromJson(obj: JSONObject): RestorePoint? {
        return runCatching {
            val id = obj.optString("id")
            if (id.isBlank()) return null
            val featuresJson = obj.optJSONObject("features") ?: JSONObject()
            val features = LinkedHashMap<String, SavedFeatureConfig>()
            val keys = featuresJson.keys()
            while (keys.hasNext()) {
                val featureId = keys.next()
                val entry = featuresJson.optJSONObject(featureId) ?: continue
                val optionsJson = entry.optJSONObject("options")
                val booleans = HashMap<String, Boolean>()
                val ints = HashMap<String, Int>()
                val boolJson = optionsJson?.optJSONObject("booleans")
                if (boolJson != null) {
                    val bk = boolJson.keys()
                    while (bk.hasNext()) {
                        val key = bk.next()
                        (boolJson.opt(key) as? Boolean)?.let { booleans[key] = it }
                    }
                }
                val intJson = optionsJson?.optJSONObject("ints")
                if (intJson != null) {
                    val ik = intJson.keys()
                    while (ik.hasNext()) {
                        val key = ik.next()
                        (intJson.opt(key) as? Number)?.let { ints[key] = it.toInt() }
                    }
                }
                features[featureId] = SavedFeatureConfig(
                    enabled = entry.optBoolean("enabled", false),
                    options = TweakConfig(booleans, ints),
                )
            }
            RestorePoint(
                id = id,
                timestamp = obj.optLong("timestamp", 0L),
                reason = obj.optString("reason", ""),
                auto = obj.optBoolean("auto", false),
                safeMode = obj.optBoolean("safeMode", false),
                features = features,
            )
        }.getOrNull()
    }

    fun toJsonArray(points: List<RestorePoint>): JSONArray {
        val array = JSONArray()
        for (point in points) array.put(toJson(point))
        return array
    }

    fun fromJsonArray(array: JSONArray?): List<RestorePoint> {
        if (array == null) return emptyList()
        val out = ArrayList<RestorePoint>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            fromJson(obj)?.let { out += it }
        }
        return out
    }

    fun encode(points: List<RestorePoint>): String = toJsonArray(points).toString()

    /** Decodes and returns points sorted newest first. */
    fun decode(json: String?): List<RestorePoint> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { fromJsonArray(JSONArray(json)) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.timestamp }
    }
}
