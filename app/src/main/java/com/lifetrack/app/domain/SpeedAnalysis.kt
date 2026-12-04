package com.lifetrack.app.domain

import com.lifetrack.app.data.LocationSample
import kotlin.math.*

/** Analysis of a recorded route. Segments are distance-based (default 1 km). */
data class SpeedSegment(
    val index: Int,
    val startTime: Long,
    val endTime: Long,
    val distanceMeters: Double,
    val averageSpeedMps: Double,
    val maxSpeedMps: Double,
    val startLatitude: Double,
    val startLongitude: Double,
    val endLatitude: Double,
    val endLongitude: Double
)

object SpeedAnalyzer {
    fun buildSegments(samples: List<LocationSample>, segmentMeters: Double = 1000.0): List<SpeedSegment> {
        if (samples.size < 2) return emptyList()
        val sorted = samples.sortedBy { it.timestamp }
        val result = mutableListOf<SpeedSegment>()
        var bucket = mutableListOf<LocationSample>()
        var bucketDistance = 0.0
        var index = 1

        fun flush() {
            if (bucket.size < 2 || bucketDistance <= 0.0) return
            val speeds = bucket.map { it.speedMps.toDouble().coerceAtLeast(0.0) }
            result += SpeedSegment(
                index = index++,
                startTime = bucket.first().timestamp,
                endTime = bucket.last().timestamp,
                distanceMeters = bucketDistance,
                averageSpeedMps = weightedAverageSpeed(bucket),
                maxSpeedMps = speeds.maxOrNull() ?: 0.0,
                startLatitude = bucket.first().latitude,
                startLongitude = bucket.first().longitude,
                endLatitude = bucket.last().latitude,
                endLongitude = bucket.last().longitude
            )
            bucket = mutableListOf()
            bucketDistance = 0.0
        }

        bucket += sorted.first()
        for (i in 1 until sorted.size) {
            val previous = sorted[i - 1]
            val current = sorted[i]
            val leg = distanceMeters(previous.latitude, previous.longitude, current.latitude, current.longitude)
            if (leg <= 0.0) continue
            bucket += current
            bucketDistance += leg
            if (bucketDistance >= segmentMeters) flush()
        }
        flush()
        return result
    }

    fun overallAverageSpeed(samples: List<LocationSample>): Double = weightedAverageSpeed(samples)

    private fun weightedAverageSpeed(samples: List<LocationSample>): Double {
        if (samples.size < 2) return samples.firstOrNull()?.speedMps?.toDouble() ?: 0.0
        var weighted = 0.0
        var totalDistance = 0.0
        for (i in 1 until samples.size) {
            val a = samples[i - 1]
            val b = samples[i]
            val d = distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
            if (d > 0) {
                weighted += ((a.speedMps + b.speedMps) / 2.0) * d
                totalDistance += d
            }
        }
        return if (totalDistance > 0) weighted / totalDistance else samples.map { it.speedMps.toDouble() }.average()
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}
