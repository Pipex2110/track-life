package com.lifetrack.app.domain

import android.location.Location
import com.google.android.gms.location.DetectedActivity

/** Binary activity classifier. Recognition is primary; GPS is used as supporting evidence. */
class ActivityClassifier(
    private val minConfidence: Int = 60,
    private val vehicleSpeedMps: Float = 3.5f,
    private val footSpeedMps: Float = 3.0f
) {
    private var lastStable = ActivityState.ON_FOOT
    private var candidate: ActivityState? = null
    private var candidateCount = 0

    fun classify(activities: List<DetectedActivity>, location: Location?): ActivityState {
        val top = activities.filter { it.confidence >= minConfidence }.maxByOrNull { it.confidence }
        val recognition = when (top?.type) {
            DetectedActivity.STILL -> ActivityState.ON_FOOT
            DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE -> ActivityState.IN_VEHICLE
            DetectedActivity.ON_FOOT, DetectedActivity.RUNNING, DetectedActivity.WALKING -> ActivityState.ON_FOOT
            else -> null
        }
        val speed = location?.takeIf { it.hasSpeed() }?.speed
        val gpsHint = speed?.let {
            when {
                it >= vehicleSpeedMps -> ActivityState.IN_VEHICLE
                it <= footSpeedMps -> ActivityState.ON_FOOT
                else -> null
            }
        }
        val proposed = when {
            (top?.confidence ?: 0) >= 95 && recognition != null -> recognition
            recognition == ActivityState.IN_VEHICLE && gpsHint != ActivityState.ON_FOOT -> ActivityState.IN_VEHICLE
            recognition == ActivityState.ON_FOOT && gpsHint != ActivityState.IN_VEHICLE -> ActivityState.ON_FOOT
            gpsHint != null && recognition == null -> gpsHint
            else -> lastStable
        }
        if (proposed == lastStable) {
            candidate = null
            candidateCount = 0
            return lastStable
        }
        // Transition API events are edge-triggered and carry confidence 100; accept them
        // immediately so the vehicle profile and trip recorder do not wait for extra GPS fixes.
        if ((top?.confidence ?: 0) >= 95) {
            lastStable = proposed
            candidate = null
            candidateCount = 0
            return lastStable
        }
        if (candidate == proposed) candidateCount++ else {
            candidate = proposed
            candidateCount = 1
        }
        if (candidateCount >= 3) {
            lastStable = proposed
            candidate = null
            candidateCount = 0
        }
        return lastStable
    }

    fun restore(state: ActivityState) {
        lastStable = state
        candidate = null
        candidateCount = 0
    }
}
