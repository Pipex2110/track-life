package com.lifetrack.app.data

import androidx.room.Room
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalRetentionMaintenanceTest {
    @Test fun cleanupRemovesExpiredGpsButPreservesTripMetricsAndSosOutbox() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, LifeTrackDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val now = 1_800_000_000_000L
            val cutoff = now - LocalRetentionMaintenance.RETENTION_DAYS * LocalRetentionMaintenance.DAY_MS
            val tripId = db.tripDao().insert(
                TripEntity(
                    startTime = cutoff - 1_000,
                    endTime = cutoff - 500,
                    distanceMeters = 8_250.0,
                    durationSeconds = 900,
                    averageSpeedMps = 9.0,
                    maxSpeedMps = 20.0,
                    startLatitude = 9.9,
                    startLongitude = -84.0,
                    endLatitude = 10.0,
                    endLongitude = -85.0,
                    status = "COMPLETED",
                    clientTripId = "trip-expired"
                )
            )
            db.locationDao().insert(LocationSample(
                timestamp = cutoff - 1, latitude = 9.9, longitude = -84.0,
                accuracyMeters = 5f, speedMps = 2f, activity = "ON_FOOT", tripId = tripId
            ))
            db.locationDao().insert(LocationSample(
                timestamp = now - 1, latitude = 9.8, longitude = -84.1,
                accuracyMeters = 5f, speedMps = 2f, activity = "ON_FOOT"
            ))
            db.syncOperationDao().enqueue(SyncOperationEntity(
                operationId = "expired-location", type = "location",
                payloadJson = JSONObject().put("recorded_at", java.time.Instant.ofEpochMilli(cutoff - 1).toString()).toString(),
                createdAt = now, accountId = "owner"
            ))
            db.syncOperationDao().enqueue(SyncOperationEntity(
                operationId = "expired-route", type = "route_points",
                payloadJson = JSONObject().put("client_trip_id", "trip-expired")
                    .put("points", org.json.JSONArray().put(JSONObject().put("recorded_at_ms", cutoff - 1))).toString(),
                createdAt = now, accountId = "owner"
            ))
            db.syncOperationDao().enqueue(SyncOperationEntity(
                operationId = "expired-summary", type = "trip_summary",
                payloadJson = JSONObject().put("start_time_ms", cutoff - 1)
                    .put("distance_meters", 8250.0).put("start_latitude", 9.9).toString(),
                createdAt = now, accountId = "owner"
            ))
            db.syncOperationDao().enqueue(SyncOperationEntity(
                operationId = "failed-expired-location", type = "location",
                payloadJson = JSONObject().put("recorded_at", java.time.Instant.ofEpochMilli(cutoff - 1).toString()).toString(),
                createdAt = now, attempts = 1, status = SyncOperationEntity.STATUS_FAILED, accountId = "owner"
            ))
            db.syncOperationDao().enqueue(SyncOperationEntity(
                operationId = "sos-kept", type = "sos",
                payloadJson = JSONObject().put("latitude", 9.9).put("longitude", -84.0).put("message", "help").toString(),
                createdAt = now, accountId = "owner"
            ))

            LocalRetentionMaintenance.run(db, now)

            assertTrue(db.locationDao().samplesForTrip(tripId).isEmpty())
            assertEquals(now - 1, db.locationDao().latestSample()?.timestamp)
            val trip = db.tripDao().completedTrips().single()
            assertEquals(8_250.0, trip.distanceMeters, 0.0)
            assertEquals(900L, trip.durationSeconds)
            assertEquals(9.0, trip.averageSpeedMps, 0.0)
            assertEquals(20.0, trip.maxSpeedMps, 0.0)
            assertNull(trip.startLatitude)
            assertNull(trip.startLongitude)
            assertNull(trip.endLatitude)
            assertNull(trip.endLongitude)

            val pending = db.syncOperationDao().pending("owner", 20).associateBy { it.operationId }
            assertFalse(pending.containsKey("expired-location"))
            assertFalse(pending.containsKey("expired-route"))
            assertTrue(pending.containsKey("expired-summary"))
            assertTrue(pending.containsKey("sos-kept"))
            val summary = JSONObject(pending.getValue("expired-summary").payloadJson)
            assertEquals(8250.0, summary.getDouble("distance_meters"), 0.0)
            assertFalse(summary.has("start_latitude"))
            assertTrue(JSONObject(pending.getValue("sos-kept").payloadJson).has("latitude"))
            assertFalse(db.syncOperationDao().failed("owner", 20).any { it.operationId == "failed-expired-location" })
        } finally {
            db.close()
        }
    }
}
