package com.lifetrack.app.data

import kotlinx.coroutines.flow.Flow

class MapRepository(private val db: LifeTrackDatabase) {
    fun latestLocation(): Flow<LocationSample?> = db.locationDao().observeLatest()
    fun recentTrips(): Flow<List<TripEntity>> = db.tripDao().observeRecent()
    fun routeForTrip(tripId: Long): Flow<List<LocationSample>> = db.locationDao().observeForTrip(tripId)
}
