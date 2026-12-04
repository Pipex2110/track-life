package com.lifetrack.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FrequentPlaceDao {
    @Query("SELECT * FROM frequent_places ORDER BY visits DESC, lastVisit DESC") fun observeAll(): Flow<List<FrequentPlaceEntity>>
    @Query("SELECT * FROM frequent_places WHERE abs(latitude - :lat) < 0.002 AND abs(longitude - :lon) < 0.002 LIMIT 1") suspend fun findNear(lat: Double, lon: Double): FrequentPlaceEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(place: FrequentPlaceEntity): Long
    @Query("UPDATE frequent_places SET name = :name, radiusMeters = :radius WHERE id = :id") suspend fun rename(id: Long, name: String, radius: Double)
    @Query("DELETE FROM frequent_places WHERE id = :id") suspend fun delete(id: Long)
}
