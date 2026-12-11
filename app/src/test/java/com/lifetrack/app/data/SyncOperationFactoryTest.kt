package com.lifetrack.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// org.json es real solo bajo Robolectric (el android.jar de pruebas contiene stubs).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncOperationFactoryTest {
    private val trip = TripEntity(
        id = 7, startTime = 1_764_700_000_000L, endTime = 1_764_700_600_000L,
        status = "COMPLETED", clientTripId = "android-trip-7"
    )

    private fun samples(count: Int, activity: String = "IN_VEHICLE") = (1..count).map {
        LocationSample(id = it.toLong(), timestamp = 1_764_700_000_000L + it * 1000, latitude = 9.93,
            longitude = -84.08, accuracyMeters = 5f, speedMps = 10f, activity = activity, tripId = 7)
    }

    @Test fun backendActivityTranslatesInternalNames() {
        assertEquals("En vehículo", SyncOperationFactory.backendActivity("IN_VEHICLE"))
        assertEquals("A pie", SyncOperationFactory.backendActivity("ON_FOOT"))
        assertEquals("En vehículo", SyncOperationFactory.backendActivity("En vehículo"))
        assertEquals("A pie", SyncOperationFactory.backendActivity("cualquier cosa"))
    }

    @Test fun routePointsUseTheLabelsTheBackendAccepts() {
        val op = SyncOperationFactory.routeBatches(trip, samples(2)).single()
        val points = JSONObject(op.payloadJson).getJSONArray("points")
        assertEquals("En vehículo", points.getJSONObject(0).getString("activity"))
        assertEquals("route_points", op.type)
        assertEquals(trip.startTime, JSONObject(op.payloadJson).getLong("start_time_ms"))
    }

    @Test fun longRoutesAreSplitInBatchesOf500WithGlobalSequence() {
        val ops = SyncOperationFactory.routeBatches(trip, samples(1_201), now = 1_000L)
        assertEquals(3, ops.size)
        val sizes = ops.map { JSONObject(it.payloadJson).getJSONArray("points").length() }
        assertEquals(listOf(500, 500, 201), sizes)
        val firstSeqOfSecond = JSONObject(ops[1].payloadJson).getJSONArray("points").getJSONObject(0).getInt("sequence")
        val lastSeqOfThird = JSONObject(ops[2].payloadJson).getJSONArray("points").getJSONObject(200).getInt("sequence")
        assertEquals(500, firstSeqOfSecond)
        assertEquals(1_200, lastSeqOfThird)
    }

    @Test fun routeOperationsAreCreatedAfterTheTripSummary() {
        val summary = SyncOperationFactory.completedTrip(trip, now = 5_000L)
        val routes = SyncOperationFactory.routeBatches(trip, samples(600), now = 5_000L)
        assertTrue(routes.all { it.createdAt > summary.createdAt })
        assertTrue(routes[1].createdAt > routes[0].createdAt)
    }

    @Test fun routeOperationIdsAreStableForIdempotentRetries() {
        val a = SyncOperationFactory.routeBatches(trip, samples(10)).single().operationId
        val b = SyncOperationFactory.routeBatches(trip, samples(10)).single().operationId
        assertEquals(a, b)
    }


    @Test fun sosOperationContainsCircleAndCoordinatesAndUsesHighPriorityType() {
        val op = SyncOperationFactory.sos(42L, 9.93, -84.08, "Necesito ayuda", accountId = "42", now = 123L)
        val payload = JSONObject(op.payloadJson)
        assertEquals("sos", op.type)
        assertEquals("42", op.accountId)
        assertEquals(123L, op.createdAt)
        assertEquals(42L, payload.getLong("circle_id"))
        assertEquals(9.93, payload.getDouble("latitude"), 0.000001)
        assertEquals(-84.08, payload.getDouble("longitude"), 0.000001)
        assertEquals("Necesito ayuda", payload.getString("message"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sosRejectsIncompleteCoordinatePair() {
        SyncOperationFactory.sos(42L, 9.93, null, "Necesito ayuda", accountId = "42")
    }


    @Test fun trackingOperationsCarryTheAccountOwner() {
        val summary = SyncOperationFactory.completedTrip(trip, accountId = "42")
        val route = SyncOperationFactory.routeBatches(trip, samples(2), accountId = "42").single()
        val location = SyncOperationFactory.locationSample(
            latitude = 9.93, longitude = -84.08, accuracyMeters = 5f, speedKmh = 0.0,
            activity = "A pie", batteryPct = 80, recordedAtMs = 1_764_700_000_000L,
            accountId = "42"
        )
        assertEquals("42", summary.accountId)
        assertEquals("42", route.accountId)
        assertEquals("42", location.accountId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun activeTripsAreNotSynchronized() {
        SyncOperationFactory.completedTrip(trip.copy(status = "ACTIVE"))
    }
}
