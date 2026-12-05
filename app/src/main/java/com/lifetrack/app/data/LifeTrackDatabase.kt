package com.lifetrack.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [LocationSample::class, TripEntity::class, SyncOperationEntity::class, AlertRuleEntity::class, AlertHistoryEntity::class, FrequentPlaceEntity::class], version = 6, exportSchema = true)
abstract class LifeTrackDatabase : RoomDatabase() {
    abstract fun locationDao(): LocationDao
    abstract fun tripDao(): TripDao
    abstract fun syncOperationDao(): SyncOperationDao
    abstract fun alertDao(): AlertDao
    abstract fun frequentPlaceDao(): FrequentPlaceDao

    companion object {
        const val NAME = "lifetrack.db"
        const val GUEST_NAME = "lifetrack_guest.db"

        /**
         * Opens only the unowned legacy store. Authenticated code must use AccountDatabaseProvider.
         */
        @Deprecated("Legacy/unowned store only; use AccountDatabaseProvider for authenticated accounts.")
        fun create(context: Context): LifeTrackDatabase = createNamed(context, NAME)

        /** Opens a validated database filename with every registered Room migration. */
        internal fun createNamed(context: Context, databaseName: String): LifeTrackDatabase {
            require(databaseName == NAME || databaseName == GUEST_NAME || databaseName.matches(Regex("lifetrack_account_[a-f0-9]{64}\\.db"))) {
                "Unsupported Life Track database name"
            }
            return Room.databaseBuilder(
                context.applicationContext,
                LifeTrackDatabase::class.java,
                databaseName
            ).addMigrations(*LifeTrackDatabaseMigrations.ALL).build()
        }
    }
}
