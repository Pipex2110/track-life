package com.lifetrack.app.domain

import com.lifetrack.app.data.LocationSample
import com.lifetrack.app.data.TripEntity
import kotlin.math.abs

/** Pure, device-independent calculations for the driving dashboard. */
object DrivingStats {
    data class PeriodStats(
        val trips: Int,
        val distanceMeters: Double,
        val durationSeconds: Long,
        val averageSpeedMps: Double,
        val maxSpeedMps: Double
    )

    data class DrivingEvent(
        val timestamp: Long,
        val type: Type,
        val speedBeforeMps: Double,
        val speedAfterMps: Double,
        val deltaMps: Double
    ) {
        enum class Type { HARSH_ACCELERATION, HARSH_BRAKING, HIGH_SPEED }
    }

    fun summarize(trips: List<TripEntity>): PeriodStats {
        val completed = trips.filter { it.status == "COMPLETED" }
        val distance = completed.sumOf { it.distanceMeters }
        val duration = completed.sumOf { it.durationSeconds }
        val weighted = completed.sumOf { it.averageSpeedMps * it.distanceMeters }
        val avg = if (distance > 0) weighted / distance else 0.0
        val max = completed.maxOfOrNull { it.maxSpeedMps } ?: 0.0
        return PeriodStats(completed.size, distance, duration, avg, max)
    }

    fun events(samples: List<LocationSample>, highSpeedKmh: Double = 90.0): List<DrivingEvent> {
        val sorted = samples.sortedBy { it.timestamp }
        if (sorted.size < 2) return emptyList()
        val result = mutableListOf<DrivingEvent>()
        for (i in 1 until sorted.size) {
            val a = sorted[i - 1]
            val b = sorted[i]
            val dt = (b.timestamp - a.timestamp).coerceAtLeast(1L) / 1000.0
            if (dt > 5.0) continue
            val delta = b.speedMps.toDouble() - a.speedMps.toDouble()
            val acceleration = delta / dt
            if (acceleration >= 3.0) result += DrivingEvent(b.timestamp, DrivingEvent.Type.HARSH_ACCELERATION, a.speedMps.toDouble(), b.speedMps.toDouble(), delta)
            if (acceleration <= -3.0) result += DrivingEvent(b.timestamp, DrivingEvent.Type.HARSH_BRAKING, a.speedMps.toDouble(), b.speedMps.toDouble(), delta)
            if (b.speedMps * 3.6 >= highSpeedKmh && a.speedMps * 3.6 < highSpeedKmh) {
                result += DrivingEvent(b.timestamp, DrivingEvent.Type.HIGH_SPEED, a.speedMps.toDouble(), b.speedMps.toDouble(), delta)
            }
        }
        return result
    }

    fun filterByPeriod(trips: List<TripEntity>, start: Long, end: Long): List<TripEntity> =
        trips.filter { it.status == "COMPLETED" && it.startTime in start..end }
}
