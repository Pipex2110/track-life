package com.lifetrack.app.domain

import com.lifetrack.app.data.LocationSample
import kotlin.math.*

/** Lightweight clustering for likely frequent places; final thresholds can be tuned with real GPS data. */
object FrequentPlaceAnalyzer {
    data class Place(val latitude: Double, val longitude: Double, val visits: Int, val lastVisit: Long)

    fun analyze(samples: List<LocationSample>, radiusMeters: Double = 120.0): List<Place> {
        val clusters = mutableListOf<MutablePlace>()
        samples.sortedByDescending { it.timestamp }.forEach { sample ->
            val existing = clusters.minByOrNull { distanceMeters(it.lat, it.lon, sample.latitude, sample.longitude) }
            if (existing != null && distanceMeters(existing.lat, existing.lon, sample.latitude, sample.longitude) <= radiusMeters) {
                val n = existing.visits + 1
                existing.lat = (existing.lat * existing.visits + sample.latitude) / n
                existing.lon = (existing.lon * existing.visits + sample.longitude) / n
                existing.visits = n
                existing.lastVisit = max(existing.lastVisit, sample.timestamp)
            } else {
                clusters += MutablePlace(sample.latitude, sample.longitude, 1, sample.timestamp)
            }
        }
        return clusters.filter { it.visits >= 3 }.sortedByDescending { it.visits }.map { Place(it.lat, it.lon, it.visits, it.lastVisit) }
    }

    private data class MutablePlace(var lat: Double, var lon: Double, var visits: Int, var lastVisit: Long)
    private fun distanceMeters(a: Double, b: Double, c: Double, d: Double): Double {
        val r = 6371000.0; val p1 = Math.toRadians(a); val p2 = Math.toRadians(c)
        val dp = Math.toRadians(c - a); val dl = Math.toRadians(d - b)
        val x = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
        return 2 * r * asin(sqrt(x.coerceIn(0.0, 1.0)))
    }
}
