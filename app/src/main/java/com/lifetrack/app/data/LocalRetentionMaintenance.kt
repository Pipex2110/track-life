package com.lifetrack.app.data

import androidx.room.withTransaction

/** Executes local GPS retention atomically without deleting trip statistics or SOS operations. */
object LocalRetentionMaintenance {
    const val RETENTION_DAYS = 90L
    const val DAY_MS = 24L * 60L * 60L * 1000L

    suspend fun run(db: LifeTrackDatabase, nowMs: Long = System.currentTimeMillis()) {
        val cutoff = nowMs - RETENTION_DAYS * DAY_MS
        db.withTransaction {
            db.locationDao().deleteOlderThan(cutoff)
            db.tripDao().clearCoordinatesForTripsStartedBefore(cutoff)

            // Include failed rows too: they are retained for diagnosis, but expired GPS must
            // not remain in local storage or become transmissible after a manual retry.
            db.syncOperationDao().gpsOperations().forEach { operation ->
                // Older route batches predate start_time_ms in their payload. Resolve the
                // local parent trip as a second guard so a late point cannot revive its route.
                val expiredParentRoute = if (operation.type == "route_points") {
                    val clientTripId = runCatching {
                        org.json.JSONObject(operation.payloadJson).optString("client_trip_id")
                    }.getOrDefault("")
                    clientTripId.isNotBlank() &&
                        db.tripDao().findByClientTripId(clientTripId)?.startTime?.let { it < cutoff } == true
                } else false
                val sanitized = if (expiredParentRoute) null
                    else LocationRetentionPolicy.sanitize(operation, cutoff)
                when {
                    sanitized == null -> db.syncOperationDao().deleteOperations(listOf(operation.operationId))
                    sanitized.payloadJson != operation.payloadJson ->
                        db.syncOperationDao().updatePayload(operation.operationId, sanitized.payloadJson)
                }
            }
        }
    }
}
