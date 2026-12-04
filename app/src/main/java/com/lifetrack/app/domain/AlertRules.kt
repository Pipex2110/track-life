package com.lifetrack.app.domain

import com.lifetrack.app.data.LocationSample

data class AlertRule(
    val id: Long,
    val name: String,
    val enabled: Boolean,
    val type: Type,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Double = 150.0,
    val speedKmh: Double = 90.0
) {
    enum class Type { ARRIVAL, DEPARTURE, LOW_BATTERY, SPEED }
}

data class TriggeredAlert(
    val ruleId: Long,
    val ruleName: String,
    val type: AlertRule.Type,
    val timestamp: Long,
    val message: String
)

/** Pure local evaluator. It is intentionally side-effect free so server notifications can be added later. */
object AlertEvaluator {
    fun evaluate(rule: AlertRule, previous: LocationSample?, current: LocationSample, batteryPercent: Int? = null): TriggeredAlert? {
        if (!rule.enabled) return null
        return when (rule.type) {
            AlertRule.Type.SPEED -> if (current.speedMps * 3.6 >= rule.speedKmh) {
                TriggeredAlert(rule.id, rule.name, rule.type, current.timestamp, "Velocidad alta: ${String.format(java.util.Locale.US, "%.0f", current.speedMps * 3.6)} km/h")
            } else null
            AlertRule.Type.LOW_BATTERY -> if (batteryPercent != null && batteryPercent <= 20) {
                TriggeredAlert(rule.id, rule.name, rule.type, current.timestamp, "Batería baja: $batteryPercent%")
            } else null
            AlertRule.Type.ARRIVAL -> {
                val inside = isInside(rule, current)
                val wasOutside = previous == null || !isInside(rule, previous)
                if (inside && wasOutside) TriggeredAlert(rule.id, rule.name, rule.type, current.timestamp, "Llegada a ${rule.name}") else null
            }
            AlertRule.Type.DEPARTURE -> {
                val outside = !isInside(rule, current)
                val wasInside = previous != null && isInside(rule, previous)
                if (outside && wasInside) TriggeredAlert(rule.id, rule.name, rule.type, current.timestamp, "Salida de ${rule.name}") else null
            }
        }
    }

    private fun isInside(rule: AlertRule, sample: LocationSample): Boolean {
        val lat = rule.latitude ?: return false
        val lon = rule.longitude ?: return false
        return distanceMeters(lat, lon, sample.latitude, sample.longitude) <= rule.radiusMeters
    }

    fun distanceMeters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val r = 6371000.0
        val p1 = Math.toRadians(aLat); val p2 = Math.toRadians(bLat)
        val dp = Math.toRadians(bLat - aLat); val dl = Math.toRadians(bLon - aLon)
        val x = kotlin.math.sin(dp / 2).let { it * it } + kotlin.math.cos(p1) * kotlin.math.cos(p2) * kotlin.math.sin(dl / 2).let { it * it }
        return 2 * r * kotlin.math.asin(kotlin.math.sqrt(x.coerceIn(0.0, 1.0)))
    }
}
