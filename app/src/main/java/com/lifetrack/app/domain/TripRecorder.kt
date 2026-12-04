package com.lifetrack.app.domain

import android.location.Location
import com.lifetrack.app.data.TripEntity

/** Automatic trip state machine. Thresholds are intentionally conservative and tunable after field testing. */
class TripRecorder(
    private val startSpeedMps: Float = 3.33f, // 12 km/h
    private val startHoldMs: Long = 45_000L,
    private val stopSpeedMps: Float = 1.11f, // 4 km/h
    private val stopHoldMs: Long = 180_000L
) {
    private var active: TripEntity? = null
    private var candidateStartAt: Long? = null
    private var candidateStopAt: Long? = null
    private var lastLocation: Location? = null
    private var movingSeconds = 0L
    private var speedSamples = 0
    private var speedSum = 0.0
    private var maxSpeed = 0.0
    private var distance = 0.0

    fun restore(trip: TripEntity?) {
        active = trip
        candidateStartAt = null
        candidateStopAt = null
        lastLocation = null
        movingSeconds = trip?.durationSeconds ?: 0L
        speedSamples = 0
        speedSum = trip?.averageSpeedMps?.let { it * movingSeconds } ?: 0.0
        maxSpeed = trip?.maxSpeedMps ?: 0.0
        distance = trip?.distanceMeters ?: 0.0
    }

    fun activeTrip(): TripEntity? = active

    /** Attach the Room-generated id so subsequent updates/finalization target the persisted row. */
    fun assignActiveTripId(id: Long) {
        if (id > 0L) active = active?.copy(id = id)
    }

    fun process(location: Location, activity: ActivityState): Decision {
        val now = location.time
        val speed = if (location.hasSpeed()) location.speed else 0f
        val dt = lastLocation?.let { ((now - it.time).coerceAtLeast(0L) / 1000L).coerceAtMost(60L) } ?: 0L
        if (dt > 0) movingSeconds += dt

        if (lastLocation != null) {
            val segment = location.distanceTo(lastLocation!!).toDouble()
            if (segment <= 500.0 && segment >= 0.0) distance += segment
        }
        if (speed > 0f) {
            speedSamples++
            speedSum += speed
            maxSpeed = maxOf(maxSpeed, speed.toDouble())
        }
        lastLocation = location

        if (active == null) {
            val shouldStart = activity == ActivityState.IN_VEHICLE && speed >= startSpeedMps
            candidateStartAt = if (shouldStart) candidateStartAt ?: now else null
            if (candidateStartAt != null && now - candidateStartAt!! >= startHoldMs) {
                val start = TripEntity(
                    startTime = candidateStartAt!!,
                    startLatitude = location.latitude,
                    startLongitude = location.longitude,
                    status = "ACTIVE"
                )
                active = start
                candidateStartAt = null
                candidateStopAt = null
                // Start trip statistics from the moment the trip is confirmed.
                lastLocation = location
                movingSeconds = 0L
                speedSamples = if (speed > 0f) 1 else 0
                speedSum = if (speed > 0f) speed.toDouble() else 0.0
                maxSpeed = speed.toDouble()
                distance = 0.0
                return Decision.Start(start)
            }
            return Decision.None
        }

        val stopCandidate = speed <= stopSpeedMps && activity == ActivityState.ON_FOOT
        candidateStopAt = if (stopCandidate) candidateStopAt ?: now else null
        if (candidateStopAt != null && now - candidateStopAt!! >= stopHoldMs) {
            val trip = active!!.copy(
                endTime = candidateStopAt,
                distanceMeters = distance,
                durationSeconds = (candidateStopAt!! - active!!.startTime).coerceAtLeast(0L) / 1000L,
                averageSpeedMps = if (speedSamples > 0) speedSum / speedSamples else 0.0,
                maxSpeedMps = maxSpeed,
                endLatitude = location.latitude,
                endLongitude = location.longitude,
                status = "COMPLETED"
            )
            active = null
            candidateStopAt = null
            candidateStartAt = null
            return Decision.Finish(trip)
        }
        return Decision.Update(active!!.copy(
            distanceMeters = distance,
            durationSeconds = (now - active!!.startTime).coerceAtLeast(0L) / 1000L,
            averageSpeedMps = if (speedSamples > 0) speedSum / speedSamples else 0.0,
            maxSpeedMps = maxSpeed
        ))
    }

    sealed interface Decision {
        data object None : Decision
        data class Start(val trip: TripEntity) : Decision
        data class Update(val trip: TripEntity) : Decision
        data class Finish(val trip: TripEntity) : Decision
    }
}
