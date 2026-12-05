package com.lifetrack.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Applies the approved 90-day GPS retention boundary to durable offline operations.
 * GPS payloads fail closed when timestamps are missing or malformed. Trip summaries
 * remain as statistics; expired coordinate fields are removed. Non-GPS operations,
 * notably SOS, are never changed by this policy.
 */
object LocationRetentionPolicy {
    private val coordinateKeys = listOf("start_latitude", "start_longitude", "end_latitude", "end_longitude")

    fun sanitize(operation: SyncOperationEntity, cutoffMs: Long): SyncOperationEntity? = try {
        when (operation.type) {
            "location" -> {
                val payload = JSONObject(operation.payloadJson)
                val timestamp = payload.optString("recorded_at").takeIf(String::isNotBlank)
                    ?.let { Instant.parse(it).toEpochMilli() }
                if (timestamp == null || timestamp < cutoffMs) null else operation
            }
            "route_points" -> sanitizeRoute(operation, cutoffMs)
            "trip_summary" -> sanitizeSummary(operation, cutoffMs)
            else -> operation
        }
    } catch (_: Exception) {
        when (operation.type) {
            "location", "route_points" -> null
            "trip_summary" -> sanitizeSummaryWithoutCoordinates(operation)
            else -> operation
        }
    }

    private fun sanitizeRoute(operation: SyncOperationEntity, cutoffMs: Long): SyncOperationEntity? {
        val payload = JSONObject(operation.payloadJson)
        // Match backend's parent-trip rule: a late point cannot revive an expired trip route.
        if (payload.has("start_time_ms") && payload.optLong("start_time_ms", Long.MIN_VALUE) < cutoffMs) return null
        val points = payload.optJSONArray("points") ?: return null
        val retained = JSONArray()
        for (index in 0 until points.length()) {
            val point = points.optJSONObject(index) ?: continue
            if (point.optLong("recorded_at_ms", Long.MIN_VALUE) >= cutoffMs) retained.put(point)
        }
        if (retained.length() == 0) return null
        if (retained.length() == points.length()) return operation
        payload.put("points", retained)
        return operation.copy(payloadJson = payload.toString())
    }

    private fun sanitizeSummary(operation: SyncOperationEntity, cutoffMs: Long): SyncOperationEntity {
        val payload = JSONObject(operation.payloadJson)
        val startTime = if (payload.has("start_time_ms")) payload.optLong("start_time_ms", Long.MIN_VALUE) else Long.MIN_VALUE
        if (startTime >= cutoffMs) return operation
        coordinateKeys.forEach { payload.remove(it) }
        return operation.copy(payloadJson = payload.toString())
    }

    private fun sanitizeSummaryWithoutCoordinates(operation: SyncOperationEntity): SyncOperationEntity {
        val payload = runCatching { JSONObject(operation.payloadJson) }.getOrElse { JSONObject() }
        coordinateKeys.forEach { payload.remove(it) }
        return operation.copy(payloadJson = payload.toString())
    }
}
