package com.lifetrack.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLocationPolicyTest {
    @Test fun startsInConservativeStationaryProfile() {
        val policy = AdaptiveLocationPolicy()
        assertEquals(AdaptiveLocationPolicy.Mode.STATIONARY, policy.currentMode())
        assertEquals(AdaptiveLocationPolicy.Priority.LOW_POWER, policy.profile().priority)
        assertEquals(300_000L, policy.profile().intervalMs)
    }

    @Test fun ignoresLowConfidenceAndUnknownHints() {
        val policy = AdaptiveLocationPolicy()
        assertFalse(policy.observe(AdaptiveLocationPolicy.Hint.VEHICLE, 40))
        assertFalse(policy.observe(AdaptiveLocationPolicy.Hint.UNKNOWN, 99))
        assertEquals(AdaptiveLocationPolicy.Mode.STATIONARY, policy.currentMode())
    }

    @Test fun requiresConfirmationBeforeWalkingMode() {
        val policy = AdaptiveLocationPolicy()
        assertFalse(policy.observe(AdaptiveLocationPolicy.Hint.WALKING, 75))
        assertEquals(AdaptiveLocationPolicy.Mode.STATIONARY, policy.currentMode())
        assertTrue(policy.observe(AdaptiveLocationPolicy.Hint.WALKING, 75))
        assertEquals(AdaptiveLocationPolicy.Mode.WALKING, policy.currentMode())
        assertEquals(AdaptiveLocationPolicy.Priority.BALANCED, policy.profile().priority)
    }

    @Test fun highConfidenceVehicleSwitchesImmediately() {
        val policy = AdaptiveLocationPolicy()
        assertTrue(policy.observe(AdaptiveLocationPolicy.Hint.VEHICLE, 90))
        assertEquals(AdaptiveLocationPolicy.Mode.VEHICLE, policy.currentMode())
        assertEquals(15_000L, policy.profile().intervalMs)
        assertEquals(AdaptiveLocationPolicy.Priority.HIGH_ACCURACY, policy.profile().priority)
    }

    @Test fun stationaryRequiresConfirmationAfterMovement() {
        val policy = AdaptiveLocationPolicy()
        policy.observe(AdaptiveLocationPolicy.Hint.VEHICLE, 90)
        assertFalse(policy.observe(AdaptiveLocationPolicy.Hint.STILL, 80))
        assertEquals(AdaptiveLocationPolicy.Mode.VEHICLE, policy.currentMode())
        assertTrue(policy.observe(AdaptiveLocationPolicy.Hint.STILL, 80))
        assertEquals(AdaptiveLocationPolicy.Mode.STATIONARY, policy.currentMode())
    }

    @Test fun powerSaveFurtherReducesStationaryAndWalkingWork() {
        val policy = AdaptiveLocationPolicy()
        val normalStill = policy.profile()
        val saverStill = policy.profile(powerSaveEnabled = true)
        assertEquals(300_000L, normalStill.intervalMs)
        assertEquals(600_000L, saverStill.intervalMs)
        assertEquals(30 * 60_000L, saverStill.maxDelayMs)

        policy.observe(AdaptiveLocationPolicy.Hint.WALKING, 75)
        policy.observe(AdaptiveLocationPolicy.Hint.WALKING, 75)
        val normalWalk = policy.profile()
        val saverWalk = policy.profile(powerSaveEnabled = true)
        assertEquals(90_000L, normalWalk.intervalMs)
        assertEquals(180_000L, saverWalk.intervalMs)
        assertEquals(AdaptiveLocationPolicy.Priority.LOW_POWER, saverWalk.priority)
    }

    @Test fun powerSaveNeverDowngradesVehicleSafetyProfile() {
        val policy = AdaptiveLocationPolicy()
        policy.observe(AdaptiveLocationPolicy.Hint.VEHICLE, 90)
        val normal = policy.profile()
        val saver = policy.profile(powerSaveEnabled = true)
        assertEquals(normal, saver)
        assertEquals(AdaptiveLocationPolicy.Priority.HIGH_ACCURACY, saver.priority)
        assertEquals(15_000L, saver.intervalMs)
    }

    @Test fun repeatedCurrentHintResetsPendingTransition() {
        val policy = AdaptiveLocationPolicy()
        assertFalse(policy.observe(AdaptiveLocationPolicy.Hint.WALKING, 70))
        assertFalse(policy.observe(AdaptiveLocationPolicy.Hint.STILL, 90))
        assertFalse(policy.observe(AdaptiveLocationPolicy.Hint.WALKING, 70))
        assertEquals(AdaptiveLocationPolicy.Mode.STATIONARY, policy.currentMode())
    }
}
