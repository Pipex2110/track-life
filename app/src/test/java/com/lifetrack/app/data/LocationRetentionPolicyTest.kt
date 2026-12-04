package com.lifetrack.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocationRetentionPolicyTest {
    private val cutoff = 1_800_000_000_000L

    private fun operation(type: String, payload: JSONObject) = SyncOperationEntity(
        operationId = "op-$type", type = type, payloadJson = payload.toString(),
        createdAt = cutoff, accountId = "owner-1"
    )

    @Test fun expiredLocationIsRemovedAndRecentLocationIsRetained() {
        val expired = operation("location", JSONObject().put("recorded_at", Instant.ofEpochMilli(cutoff - 1).toString()))
        val recent = operation("location", JSONObject().put("recorded_at", Instant.ofEpochMilli(cutoff).toString()))
        assertNull(LocationRetentionPolicy.sanitize(expired, cutoff))
        assertSame(recent, LocationRetentionPolicy.sanitize(recent, cutoff))
    }

    @Test fun malformedLocationTimestampFailsClosed() {
        val malformed = operation("location", JSONObject().put("recorded_at", "not-a-date"))
        assertNull(LocationRetentionPolicy.sanitize(malformed, cutoff))
    }

    @Test fun routeBatchDropsExpiredPointsAndPreservesOriginalSequence() {
        val points = JSONArray()
            .put(JSONObject().put("sequence", 4).put("recorded_at_ms", cutoff - 1).put("latitude", 9.0).put("longitude", -84.0))
            .put(JSONObject().put("sequence", 5).put("recorded_at_ms", cutoff).put("latitude", 10.0).put("longitude", -85.0))
        val route = operation("route_points", JSONObject().put("client_trip_id", "trip-1").put("points", points))
        val sanitized = LocationRetentionPolicy.sanitize(route, cutoff)!!
        val retained = JSONObject(sanitized.payloadJson).getJSONArray("points")
        assertEquals(1, retained.length())
        assertEquals(5, retained.getJSONObject(0).getInt("sequence"))
        assertEquals(10.0, retained.getJSONObject(0).getDouble("latitude"), 0.0)
    }

    @Test fun expiredTripSummaryKeepsStatisticsAndRemovesAllCoordinates() {
        val summary = operation("trip_summary", JSONObject()
            .put("start_time_ms", cutoff - 1)
            .put("distance_meters", 12_345.0)
            .put("duration_seconds", 600)
            .put("average_speed_kmh", 74.0)
            .put("max_speed_kmh", 110.0)
            .put("start_latitude", 9.9).put("start_longitude", -84.0)
            .put("end_latitude", 10.0).put("end_longitude", -85.0))
        val sanitized = JSONObject(LocationRetentionPolicy.sanitize(summary, cutoff)!!.payloadJson)
        assertEquals(12_345.0, sanitized.getDouble("distance_meters"), 0.0)
        assertEquals(600, sanitized.getInt("duration_seconds"))
        assertEquals(74.0, sanitized.getDouble("average_speed_kmh"), 0.0)
        assertEquals(110.0, sanitized.getDouble("max_speed_kmh"), 0.0)
        listOf("start_latitude", "start_longitude", "end_latitude", "end_longitude").forEach {
            assertFalse(sanitized.has(it))
        }
    }

    @Test fun nonGpsOperationsIncludingSosRemainUnchanged() {
        val sos = operation("sos", JSONObject().put("latitude", 9.9).put("longitude", -84.0).put("message", "help"))
        assertSame(sos, LocationRetentionPolicy.sanitize(sos, cutoff))
    }

    @Test fun routeWithNoRetainedPointsIsRemoved() {
        val points = JSONArray().put(JSONObject().put("recorded_at_ms", cutoff - 1))
        val route = operation("route_points", JSONObject().put("points", points))
        assertNull(LocationRetentionPolicy.sanitize(route, cutoff))
    }

    @Test fun recentPointCannotReviveAnExpiredParentTrip() {
        val points = JSONArray().put(JSONObject().put("recorded_at_ms", cutoff + 1).put("latitude", 9.9))
        val route = operation("route_points", JSONObject()
            .put("start_time_ms", cutoff - 1)
            .put("points", points))
        assertNull(LocationRetentionPolicy.sanitize(route, cutoff))
    }
}
