package com.lifetrack.app.domain

import com.lifetrack.app.data.TripEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class DrivingStatsPeriodTest {
    @Test fun summarizeOnlyCountsCompletedTripsAndWeightsAverageByDistance() {
        val trips = listOf(
            TripEntity(startTime = 1L, distanceMeters = 1000.0, durationSeconds = 100, averageSpeedMps = 10.0, maxSpeedMps = 15.0, status = "COMPLETED"),
            TripEntity(startTime = 2L, distanceMeters = 3000.0, durationSeconds = 300, averageSpeedMps = 20.0, maxSpeedMps = 25.0, status = "COMPLETED"),
            TripEntity(startTime = 3L, distanceMeters = 500.0, durationSeconds = 50, averageSpeedMps = 5.0, maxSpeedMps = 8.0, status = "ACTIVE")
        )
        val result = DrivingStats.summarize(trips)
        assertEquals(2, result.trips)
        assertEquals(4000.0, result.distanceMeters, 0.001)
        assertEquals(400L, result.durationSeconds)
        assertEquals(17.5, result.averageSpeedMps, 0.001)
        assertEquals(25.0, result.maxSpeedMps, 0.001)
    }

    @Test fun periodFilterUsesTripStartTimestampAndCompletedStatus() {
        val trips = listOf(
            TripEntity(startTime = 100L, status = "COMPLETED"),
            TripEntity(startTime = 200L, status = "COMPLETED"),
            TripEntity(startTime = 250L, status = "ACTIVE")
        )
        assertEquals(1, DrivingStats.filterByPeriod(trips, 150L, 225L).size)
    }
}
