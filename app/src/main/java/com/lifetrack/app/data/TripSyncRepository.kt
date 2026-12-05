package com.lifetrack.app.data

import com.lifetrack.app.account.LifeTrackApi
import org.json.JSONArray
import org.json.JSONObject

/** Reconciles the local trip cache with the server without replacing local pending data. */
class TripSyncRepository(
    private val db: LifeTrackDatabase,
    private val api: LifeTrackApi,
    private val isSessionCurrent: () -> Boolean = { true }
) {
    suspend fun reconcile(): ReconcileResult {
        val remote = api.listTrips()
        // A worker may finish its HTTP request after logout or an account switch.
        // Never merge that stale response into the local trip cache.
        if (!isSessionCurrent()) return ReconcileResult(remote.length(), 0, 0)
        val local = db.tripDao().completedTrips()
        val localByClientId = local.mapNotNull { trip ->
            (trip.clientTripId ?: "android-trip-${trip.id}").let { it to trip }
        }.toMap()

        var inserted = 0
        var markedSynced = 0
        for (i in 0 until remote.length()) {
            if (!isSessionCurrent()) return ReconcileResult(remote.length(), inserted, markedSynced)
            val item = remote.optJSONObject(i) ?: continue
            val clientId = item.optString("client_trip_id").takeIf { it.isNotBlank() } ?: continue
            val existing = localByClientId[clientId] ?: db.tripDao().findByClientTripId(clientId)
            if (existing == null) {
                db.tripDao().insert(item.toTripEntity(clientId, TripEntity.SYNCED))
                inserted++
            } else if (existing.status == "COMPLETED" && existing.syncStatus != TripEntity.SYNCED) {
                db.tripDao().update(existing.copy(clientTripId = clientId, syncStatus = TripEntity.SYNCED))
                markedSynced++
            }
        }
        return ReconcileResult(remote.length(), inserted, markedSynced)
    }

    private fun JSONObject.toTripEntity(clientId: String, syncStatus: String): TripEntity = TripEntity(
        startTime = optLong("start_time_ms", 0L),
        endTime = if (has("end_time_ms") && !isNull("end_time_ms")) optLong("end_time_ms") else null,
        distanceMeters = optDouble("distance_meters", 0.0),
        durationSeconds = optLong("duration_seconds", 0L),
        averageSpeedMps = optDouble("average_speed_kmh", 0.0) / 3.6,
        maxSpeedMps = optDouble("max_speed_kmh", 0.0) / 3.6,
        startLatitude = optionalDouble("start_latitude"),
        startLongitude = optionalDouble("start_longitude"),
        endLatitude = optionalDouble("end_latitude"),
        endLongitude = optionalDouble("end_longitude"),
        status = "COMPLETED",
        clientTripId = clientId,
        syncStatus = syncStatus
    )

    private fun JSONObject.optionalDouble(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key, Double.NaN).takeUnless { it.isNaN() } else null

    data class ReconcileResult(val remoteCount: Int, val inserted: Int, val markedSynced: Int)
}
