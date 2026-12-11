package com.lifetrack.app.domain

/** Pure policy: maps motion hints to a location profile with hysteresis. */
class AdaptiveLocationPolicy(
    private val confirmationsRequired: Int = 2,
    private val vehicleFastConfidence: Int = 85
) {
    enum class Mode { STATIONARY, WALKING, VEHICLE }
    enum class Hint { STILL, WALKING, VEHICLE, UNKNOWN }
    data class Profile(
        val mode: Mode,
        val intervalMs: Long,
        val minIntervalMs: Long,
        val minDistanceMeters: Float,
        val maxDelayMs: Long,
        val priority: Priority
    )
    enum class Priority { LOW_POWER, BALANCED, HIGH_ACCURACY }

    private var mode = Mode.STATIONARY
    private var candidate: Mode? = null
    private var candidateCount = 0

    fun currentMode(): Mode = mode

    /** Returns true only when a stable mode transition has been accepted. */
    fun observe(hint: Hint, confidence: Int): Boolean {
        if (hint == Hint.UNKNOWN || confidence < 60) return false
        val proposed = when (hint) {
            Hint.STILL -> Mode.STATIONARY
            Hint.WALKING -> Mode.WALKING
            Hint.VEHICLE -> Mode.VEHICLE
            Hint.UNKNOWN -> return false
        }
        if (proposed == mode) {
            candidate = null
            candidateCount = 0
            return false
        }
        // Activity Transition events carry confidence 100; accept these edge-triggered
        // signals immediately. Periodic fallback observations still use hysteresis.
        if (confidence >= 95 || (proposed == Mode.VEHICLE && confidence >= vehicleFastConfidence)) {
            mode = proposed
            candidate = null
            candidateCount = 0
            return true
        }
        if (candidate == proposed) candidateCount++ else {
            candidate = proposed
            candidateCount = 1
        }
        if (candidateCount >= confirmationsRequired) {
            mode = proposed
            candidate = null
            candidateCount = 0
            return true
        }
        return false
    }

    fun profile(powerSaveEnabled: Boolean = false): Profile = when (mode) {
        // Low-power balanced requests continue to provide a bounded freshness fallback
        // even when no other application requests location; passive-only would not.
        Mode.STATIONARY -> if (powerSaveEnabled) {
            Profile(mode, 10 * 60_000L, 5 * 60_000L, 150f, 30 * 60_000L, Priority.LOW_POWER)
        } else {
            Profile(mode, 5 * 60_000L, 2 * 60_000L, 100f, 10 * 60_000L, Priority.LOW_POWER)
        }
        Mode.WALKING -> if (powerSaveEnabled) {
            Profile(mode, 3 * 60_000L, 90_000L, 35f, 6 * 60_000L, Priority.LOW_POWER)
        } else {
            Profile(mode, 90_000L, 45_000L, 20f, 3 * 60_000L, Priority.BALANCED)
        }
        Mode.VEHICLE -> Profile(mode, 15_000L, 5_000L, 25f, 0L, Priority.HIGH_ACCURACY)
    }
}
