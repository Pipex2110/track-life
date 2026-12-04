package com.lifetrack.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [LocationSample::class, TripEntity::class, SyncOperationEntity::class, AlertRuleEntity::class, AlertHistoryEntity::class, FrequentPlaceEntity::class], version = 6, exportSchema = false)
abstract class LifeTrackDatabase : RoomDatabase() {
    abstract fun locationDao(): LocationDao
    abstract fun tripDao(): TripDao
    abstract fun syncOperationDao(): SyncOperationDao
    abstract fun alertDao(): AlertDao
    abstract fun frequentPlaceDao(): FrequentPlaceDao

    companion object {
        const val NAME = "lifetrack.db"

        /** Único punto de construcción: garantiza que toda instancia registre TODAS las migraciones. */
        fun create(context: Context): LifeTrackDatabase =
            Room.databaseBuilder(context.applicationContext, LifeTrackDatabase::class.java, NAME)
                .addMigrations(*LifeTrackDatabaseMigrations.ALL)
                .build()
    }
}
