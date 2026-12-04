package com.lifetrack.app.domain

import android.location.Location
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// android.location.Location necesita Robolectric: con el android.jar de stubs sus métodos no hacen nada.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TripRecorderTest {
    @Test
    fun startsAfterVehicleConfirmationWindow() {
        val recorder = TripRecorder(startHoldMs = 45_000L)
        var result: TripRecorder.Decision = TripRecorder.Decision.None
        var t = 1_000L
        repeat(6) {
            result = recorder.process(location(t, 4.0f), ActivityState.IN_VEHICLE)
            t += 10_000L
        }
        assertTrue(result is TripRecorder.Decision.Start)
    }

    @Test
    fun doesNotStopAtTrafficLightWhenStillVehicle() {
        val recorder = TripRecorder(startHoldMs = 0L)
        recorder.process(location(1_000L, 6.0f), ActivityState.IN_VEHICLE)
        val started = recorder.process(location(2_000L, 6.0f), ActivityState.IN_VEHICLE)
        assertTrue(started is TripRecorder.Decision.Start)
        var result: TripRecorder.Decision = TripRecorder.Decision.None
        var t = 20_000L
        repeat(20) {
            result = recorder.process(location(t, 0.0f), ActivityState.IN_VEHICLE)
            t += 10_000L
        }
        assertTrue(result !is TripRecorder.Decision.Finish)
    }


    @Test
    fun persistedTripIdIsKeptWhenTripFinishes() {
        val recorder = TripRecorder(startHoldMs = 0L, stopHoldMs = 0L)
        val started = recorder.process(location(1_000L, 6.0f), ActivityState.IN_VEHICLE)
        assertTrue(started is TripRecorder.Decision.Start)
        recorder.assignActiveTripId(42L)

        val finished = recorder.process(location(2_000L, 0.0f), ActivityState.ON_FOOT)
        assertTrue(finished is TripRecorder.Decision.Finish)
        assertTrue((finished as TripRecorder.Decision.Finish).trip.id == 42L)
    }

    private fun location(time: Long, speed: Float): Location = Location("test").apply {
        this.time = time
        latitude = 9.93
        longitude = -84.08
        accuracy = 5f
        setSpeed(speed)
    }
}
