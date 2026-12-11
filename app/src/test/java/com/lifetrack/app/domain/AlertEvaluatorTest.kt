package com.lifetrack.app.domain

import com.lifetrack.app.data.LocationSample
import org.junit.Assert.*
import org.junit.Test

class AlertEvaluatorTest {
    private fun sample(t: Long, lat: Double = 9.9, lon: Double = -84.0, speed: Float = 0f) =
        LocationSample(timestamp=t, latitude=lat, longitude=lon, accuracyMeters=5f, speedMps=speed, activity="En vehículo")

    @Test fun speedRuleTriggersAboveThreshold() {
        val rule = AlertRule(1, "Velocidad", true, AlertRule.Type.SPEED, speedKmh = 90.0)
        val alert = AlertEvaluator.evaluate(rule, sample(1, speed = 20f), sample(2, speed = 26f))
        assertNotNull(alert)
        assertEquals(AlertRule.Type.SPEED, alert!!.type)
    }

    @Test fun arrivalTriggersWhenCrossingIntoGeofence() {
        val rule = AlertRule(2, "Casa", true, AlertRule.Type.ARRIVAL, latitude=9.9, longitude=-84.0, radiusMeters=100.0)
        val alert = AlertEvaluator.evaluate(rule, sample(2, lat=9.899), sample(3, lat=9.9001))
        assertNotNull(alert)
        assertEquals(AlertRule.Type.ARRIVAL, alert!!.type)
    }

    @Test fun departureTriggersWhenLeavingGeofence() {
        val rule = AlertRule(3, "Casa", true, AlertRule.Type.DEPARTURE, latitude=9.9, longitude=-84.0, radiusMeters=100.0)
        val alert = AlertEvaluator.evaluate(rule, sample(2, lat=9.9001), sample(3, lat=9.902))
        assertNotNull(alert)
        assertEquals(AlertRule.Type.DEPARTURE, alert!!.type)
    }
}
