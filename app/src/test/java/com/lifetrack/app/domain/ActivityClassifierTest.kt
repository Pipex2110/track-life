package com.lifetrack.app.domain

import com.google.android.gms.location.DetectedActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActivityClassifierTest {
    private fun vehicle(confidence: Int = 90) = listOf(DetectedActivity(DetectedActivity.IN_VEHICLE, confidence))
    private fun walking(confidence: Int = 90) = listOf(DetectedActivity(DetectedActivity.WALKING, confidence))

    @Test fun binaryStatesExist() {
        assertEquals("A pie", ActivityState.ON_FOOT.label)
        assertEquals("En vehículo", ActivityState.IN_VEHICLE.label)
    }

    @Test fun changesStateOnlyAfterThreeConsecutiveConfirmations() {
        val classifier = ActivityClassifier()
        assertEquals(ActivityState.ON_FOOT, classifier.classify(vehicle(), null))
        assertEquals(ActivityState.ON_FOOT, classifier.classify(vehicle(), null))
        assertEquals(ActivityState.IN_VEHICLE, classifier.classify(vehicle(), null))
    }

    @Test fun transitionConfidenceAppliesImmediately() {
        val classifier = ActivityClassifier()
        assertEquals(ActivityState.IN_VEHICLE, classifier.classify(vehicle(confidence = 100), null))
    }

    @Test fun trustedTransitionOverridesConflictingGpsSpeed() {
        val classifier = ActivityClassifier()
        val trustedVehicle = DetectedActivity(DetectedActivity.IN_VEHICLE, 100)
        val slowLocation = android.location.Location("test").apply { setSpeed(1f) }
        assertEquals(ActivityState.IN_VEHICLE, classifier.classify(listOf(trustedVehicle), slowLocation))
    }

    @Test fun stillTransitionEndsVehicleClassificationImmediately() {
        val classifier = ActivityClassifier()
        assertEquals(ActivityState.IN_VEHICLE, classifier.classify(vehicle(confidence = 100), null))
        assertEquals(
            ActivityState.ON_FOOT,
            classifier.classify(listOf(DetectedActivity(DetectedActivity.STILL, 100)), null)
        )
    }

    @Test fun vehicleSpeedThresholdMatchesAutomaticTripStartRange() {
        val classifier = ActivityClassifier()
        val moving = android.location.Location("test").apply { setSpeed(3.6f) }
        repeat(3) { classifier.classify(emptyList(), moving) }
        assertEquals(ActivityState.IN_VEHICLE, classifier.classify(emptyList(), moving))
    }

    @Test fun lowConfidenceReadingsAreIgnored() {
        val classifier = ActivityClassifier()
        repeat(5) { assertEquals(ActivityState.ON_FOOT, classifier.classify(vehicle(confidence = 30), null)) }
    }

    @Test fun interruptedCandidateResetsConfirmation() {
        val classifier = ActivityClassifier()
        classifier.classify(vehicle(), null)
        classifier.classify(vehicle(), null)
        classifier.classify(walking(), null)
        assertEquals(ActivityState.ON_FOOT, classifier.classify(vehicle(), null))
    }

    @Test fun bicycleCountsAsVehicleAndRunningAsFoot() {
        val classifier = ActivityClassifier()
        repeat(3) { classifier.classify(listOf(DetectedActivity(DetectedActivity.ON_BICYCLE, 90)), null) }
        assertEquals(ActivityState.IN_VEHICLE, classifier.classify(listOf(DetectedActivity(DetectedActivity.ON_BICYCLE, 90)), null))
        repeat(3) { classifier.classify(listOf(DetectedActivity(DetectedActivity.RUNNING, 90)), null) }
        assertEquals(ActivityState.ON_FOOT, classifier.classify(listOf(DetectedActivity(DetectedActivity.RUNNING, 90)), null))
    }
}
