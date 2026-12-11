package com.lifetrack.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Stable payload contract shared with POST /sync. */
object SyncOperationFactory {
    /** Durable SOS operation. The server emits WebSocket/FCM only after it commits this operation. */
    fun sos(circleId: Long?, latitude: Double?, longitude: Double?, message: String, accountId: String, now: Long = System.currentTimeMillis()): SyncOperationEntity {
        require(accountId.isNotBlank()) { "La alerta SOS debe estar asociada a una cuenta" }
        require((latitude == null) == (longitude == null)) { "La ubicación SOS debe incluir latitud y longitud" }
        require(latitude == null || latitude in -90.0..90.0) { "Latitud SOS inválida" }
        require(longitude == null || longitude in -180.0..180.0) { "Longitud SOS inválida" }
        require(message.isNotBlank() && message.length <= 500) { "Mensaje SOS inválido" }
        val payload = JSONObject().put("message", message)
        circleId?.let { require(it > 0L); payload.put("circle_id", it) }
        if (latitude != null && longitude != null) {
            payload.put("latitude", latitude).put("longitude", longitude)
        }
        return SyncOperationEntity(
            operationId = "sos-${UUID.randomUUID()}", type = "sos",
            payloadJson = payload.toString(), createdAt = now, accountId = accountId
        )
    }

    fun completedTrip(trip: TripEntity, now: Long = System.currentTimeMillis(), accountId: String? = null): SyncOperationEntity {
        require(trip.status == "COMPLETED") { "Solo se sincronizan viajes completados" }
        require(trip.id > 0L) { "El viaje debe estar guardado en Room antes de sincronizar" }
        val clientTripId = trip.clientTripId ?: "android-trip-${trip.id}"
        val payload = JSONObject()
            .put("client_trip_id", clientTripId)
            .put("start_time_ms", trip.startTime)
            .put("end_time_ms", trip.endTime)
            .put("distance_meters", trip.distanceMeters.coerceAtLeast(0.0))
            .put("duration_seconds", trip.durationSeconds.coerceAtLeast(0L))
            .put("average_speed_kmh", (trip.averageSpeedMps * 3.6).coerceAtLeast(0.0))
            .put("max_speed_kmh", (trip.maxSpeedMps * 3.6).coerceAtLeast(0.0))
        trip.startLatitude?.let { payload.put("start_latitude", it) }
        trip.startLongitude?.let { payload.put("start_longitude", it) }
        trip.endLatitude?.let { payload.put("end_latitude", it) }
        trip.endLongitude?.let { payload.put("end_longitude", it) }

        return SyncOperationEntity(
            operationId = UUID.randomUUID().toString(),
            type = "trip_summary",
            payloadJson = payload.toString(),
            createdAt = now,
            accountId = accountId
        )
    }
    fun locationSample(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        speedKmh: Double?,
        activity: String,
        batteryPct: Int?,
        recordedAtMs: Long,
        now: Long = System.currentTimeMillis(),
        accountId: String? = null
    ): SyncOperationEntity {
        val payload = JSONObject()
            .put("latitude", latitude)
            .put("longitude", longitude)
            .put("activity", activity)
            .put("recorded_at", java.time.Instant.ofEpochMilli(recordedAtMs).toString())
        accuracyMeters?.let { payload.put("accuracy_m", it) }
        speedKmh?.let { payload.put("speed_kmh", it) }
        batteryPct?.let { payload.put("battery_pct", it) }

        return SyncOperationEntity(
            operationId = "location-${java.util.UUID.randomUUID()}",
            type = "location",
            payloadJson = payload.toString(),
            createdAt = now,
            accountId = accountId
        )
    }

    /** Máximo de puntos por operación; coincide con el límite del backend (TripRouteBatchPayload). */
    const val MAX_ROUTE_POINTS_PER_BATCH = 500

    /**
     * Convierte la etiqueta interna guardada en Room (ActivityState.name: ON_FOOT / IN_VEHICLE)
     * a la etiqueta que exige el backend ("A pie" / "En vehículo"). Los valores ya traducidos se respetan.
     */
    fun backendActivity(stored: String): String = when (stored) {
        "IN_VEHICLE", "En vehículo" -> "En vehículo"
        else -> "A pie"
    }

    /**
     * Divide la ruta completa en lotes de hasta [MAX_ROUTE_POINTS_PER_BATCH] puntos.
     * `sequence` es el índice global dentro del viaje (no se reinicia en cada lote) y cada operación
     * recibe un `createdAt` posterior al del resumen del viaje, de modo que el servidor
     * siempre procese primero el `trip_summary`.
     */
    fun routeBatches(trip: TripEntity, samples: List<LocationSample>, now: Long = System.currentTimeMillis(), accountId: String? = null): List<SyncOperationEntity> =
        samples.chunked(MAX_ROUTE_POINTS_PER_BATCH).mapIndexed { batchIndex, chunk ->
            routePoints(
                trip = trip,
                samples = chunk,
                now = now + 1 + batchIndex,
                firstSequence = batchIndex * MAX_ROUTE_POINTS_PER_BATCH,
                accountId = accountId
            )
        }

    fun routePoints(
        trip: TripEntity,
        samples: List<LocationSample>,
        now: Long = System.currentTimeMillis(),
        firstSequence: Int = 0,
        accountId: String? = null
    ): SyncOperationEntity {
        require(trip.status == "COMPLETED") { "Solo se sincronizan rutas de viajes completados" }
        require(samples.isNotEmpty()) { "La ruta debe contener al menos un punto" }
        require(samples.size <= MAX_ROUTE_POINTS_PER_BATCH) { "Máximo $MAX_ROUTE_POINTS_PER_BATCH puntos por lote" }
        val clientTripId = trip.clientTripId ?: "android-trip-${trip.id}"
        val points = JSONArray()
        samples.forEachIndexed { index, sample ->
            points.put(JSONObject()
                .put("point_id", sample.id.toString())
                .put("sequence", firstSequence + index)
                .put("recorded_at_ms", sample.timestamp)
                .put("latitude", sample.latitude)
                .put("longitude", sample.longitude)
                .put("accuracy_m", sample.accuracyMeters)
                .put("speed_kmh", sample.speedMps * 3.6)
                .put("activity", backendActivity(sample.activity)))
        }
        // Include the parent trip timestamp so local retention can reject late route batches.
        val payload = JSONObject()
            .put("client_trip_id", clientTripId)
            .put("start_time_ms", trip.startTime)
            .put("points", points)
        return SyncOperationEntity(
            operationId = "route-${clientTripId}-${samples.first().id}-${samples.last().id}",
            type = "route_points", payloadJson = payload.toString(), createdAt = now,
            accountId = accountId
        )
    }

}
