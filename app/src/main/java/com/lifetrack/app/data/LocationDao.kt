package com.lifetrack.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {
    @Insert suspend fun insert(sample: LocationSample)

    @Query("SELECT * FROM location_samples ORDER BY timestamp DESC LIMIT 1000")
    fun observeRecent(): Flow<List<LocationSample>>

    @Query("SELECT * FROM location_samples WHERE timestamp < :before ORDER BY timestamp DESC LIMIT 1")
    suspend fun latestBefore(before: Long): LocationSample?

    @Query("SELECT * FROM location_samples ORDER BY timestamp DESC LIMIT 1")
    fun observeLatest(): Flow<LocationSample?>

    @Query("SELECT timestamp FROM location_samples ORDER BY timestamp DESC LIMIT 1")
    suspend fun latestSampleTimestamp(): Long?

    @Query("SELECT * FROM location_samples ORDER BY timestamp DESC LIMIT 1")
    suspend fun latestSample(): LocationSample?

    @Query("SELECT * FROM location_samples WHERE tripId = :tripId ORDER BY timestamp ASC")
    fun observeForTrip(tripId: Long): Flow<List<LocationSample>>

    @Query("SELECT * FROM location_samples WHERE tripId = :tripId ORDER BY timestamp ASC")
    suspend fun samplesForTrip(tripId: Long): List<LocationSample>

    @Query("DELETE FROM location_samples WHERE timestamp < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}
