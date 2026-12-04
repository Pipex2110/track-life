package com.lifetrack.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Insert
    suspend fun insert(trip: TripEntity): Long

    @Update
    suspend fun update(trip: TripEntity)

    @Query("SELECT * FROM trips WHERE status = 'ACTIVE' ORDER BY startTime DESC LIMIT 1")
    suspend fun activeTrip(): TripEntity?

    @Query("SELECT * FROM trips ORDER BY startTime DESC LIMIT 50")
    fun observeRecent(): Flow<List<TripEntity>>

    @Query("SELECT COUNT(*) FROM trips WHERE status = 'COMPLETED'")
    fun observeCompletedCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(distanceMeters), 0) FROM trips WHERE status = 'COMPLETED'")
    fun observeCompletedDistance(): Flow<Double>

    @Query("SELECT * FROM trips WHERE status = 'COMPLETED' ORDER BY startTime DESC")
    suspend fun completedTrips(): List<TripEntity>

    @Query("SELECT * FROM trips WHERE clientTripId = :clientTripId LIMIT 1")
    suspend fun findByClientTripId(clientTripId: String): TripEntity?

    /** Preserve the trip and all aggregate metrics while removing expired route coordinates. */
    @Query("UPDATE trips SET startLatitude = NULL, startLongitude = NULL, endLatitude = NULL, endLongitude = NULL WHERE startTime < :cutoff")
    suspend fun clearCoordinatesForTripsStartedBefore(cutoff: Long)

    @Query("DELETE FROM trips WHERE status = 'COMPLETED' AND endTime < :cutoff")
    suspend fun deleteCompletedOlderThan(cutoff: Long)
}
