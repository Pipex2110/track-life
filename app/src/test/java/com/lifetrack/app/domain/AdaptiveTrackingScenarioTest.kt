package com.lifetrack.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** End-to-end domain scenarios for adaptive tracking; no GPS hardware is required. */
class AdaptiveTrackingScenarioTest {
    @Test
    fun stationaryWalkingVehicleAndReturnToStationaryUseExpectedProfiles() {
        val policy = AdaptiveLocationPolicy()
        val stationary = policy.profile()
        assertEquals(AdaptiveLocationPolicy.Mode.STATIONARY, stationary.mode)
        assertEquals(5 * 60_000L, stationary.intervalMs)
        assertEquals(AdaptiveLocationPolicy.Priority.LOW_POWER, stationary.priority)

        assertFalse(policy.observe(AdaptiveLocationPolicy.Hint.WALKING, 70))
        assertTrue(policy.observe(AdaptiveLocationPolicy.Hint.WALKING, 70))
        val walking = policy.profile()
        assertEquals(AdaptiveLocationPolicy.Mode.WALKING, walking.mode)
        assertEquals(90_000L, walking.intervalMs)
        assertEquals(AdaptiveLocationPolicy.Priority.BALANCED, walking.priority)

        assertTrue(policy.observe(AdaptiveLocationPolicy.Hint.VEHICLE, 95))
        val vehicle = policy.profile(powerSaveEnabled = true)
        assertEquals(AdaptiveLocationPolicy.Mode.VEHICLE, vehicle.mode)
        assertEquals(15_000L, vehicle.intervalMs)
        assertEquals(AdaptiveLocationPolicy.Priority.HIGH_ACCURACY, vehicle.priority)

        assertTrue(policy.observe(AdaptiveLocationPolicy.Hint.STILL, 100))
        assertEquals(AdaptiveLocationPolicy.Mode.STATIONARY, policy.profile().mode)
    }

    @Test
    fun batterySaverNeverMakesVehicleTrackingLessFrequent() {
        val policy = AdaptiveLocationPolicy()
        policy.observe(AdaptiveLocationPolicy.Hint.VEHICLE, 95)
        val regular = policy.profile(powerSaveEnabled = false)
        val saver = policy.profile(powerSaveEnabled = true)
        assertEquals(regular.intervalMs, saver.intervalMs)
        assertEquals(regular.priority, saver.priority)
        assertEquals(regular.minDistanceMeters, saver.minDistanceMeters)
    }

    @Test
    fun weakOrUnknownSignalsCannotCauseAggressiveTracking() {
        val policy = AdaptiveLocationPolicy()
        repeat(8) { policy.observe(AdaptiveLocationPolicy.Hint.VEHICLE, 30) }
        policy.observe(AdaptiveLocationPolicy.Hint.UNKNOWN, 100)
        assertEquals(AdaptiveLocationPolicy.Mode.STATIONARY, policy.currentMode())
        assertEquals(AdaptiveLocationPolicy.Priority.LOW_POWER, policy.profile().priority)
    }
}
