package com.lifetrack.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// El índice debe coincidir con MIGRATION_3_4 (Room valida el esquema al migrar).
@Entity(tableName = "trips", indices = [Index(value = ["clientTripId"])])
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTime: Long,
    val endTime: Long? = null,
    val distanceMeters: Double = 0.0,
    val durationSeconds: Long = 0,
    val averageSpeedMps: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val startLatitude: Double? = null,
    val startLongitude: Double? = null,
    val endLatitude: Double? = null,
    val endLongitude: Double? = null,
    val status: String = "ACTIVE",
    val clientTripId: String? = null,
    val syncStatus: String = SYNC_LOCAL_ONLY
) {
    companion object {
        const val SYNC_LOCAL_ONLY = "LOCAL_ONLY"
        const val SYNC_PENDING = "SYNC_PENDING"
        const val SYNCED = "SYNCED"
        const val SYNC_FAILED = "SYNC_FAILED"
    }
}
