package com.lifetrack.app.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object LifeTrackDatabaseMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE location_samples ADD COLUMN tripId INTEGER")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS trips (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL," +
                    "startTime INTEGER NOT NULL," +
                    "endTime INTEGER," +
                    "distanceMeters REAL NOT NULL," +
                    "durationSeconds INTEGER NOT NULL," +
                    "averageSpeedMps REAL NOT NULL," +
                    "maxSpeedMps REAL NOT NULL," +
                    "startLatitude REAL," +
                    "startLongitude REAL," +
                    "endLatitude REAL," +
                    "endLongitude REAL," +
                    "status TEXT NOT NULL)"
            )
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS sync_operations (" +
                    "operationId TEXT NOT NULL PRIMARY KEY," +
                    "type TEXT NOT NULL," +
                    "payloadJson TEXT NOT NULL," +
                    "createdAt INTEGER NOT NULL," +
                    "attempts INTEGER NOT NULL," +
                    "status TEXT NOT NULL," +
                    "lastError TEXT)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_operations_status_createdAt ON sync_operations(status, createdAt)")
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE trips ADD COLUMN clientTripId TEXT")
            db.execSQL("ALTER TABLE trips ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_trips_clientTripId ON trips(clientTripId)")
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS alert_rules (id INTEGER NOT NULL PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL, enabled INTEGER NOT NULL, speedKmh REAL NOT NULL, latitude REAL, longitude REAL, radiusMeters REAL NOT NULL, batteryPercent INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS alert_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, ruleId INTEGER NOT NULL, title TEXT NOT NULL, message TEXT NOT NULL, type TEXT NOT NULL, createdAt INTEGER NOT NULL, notified INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_alert_history_createdAt ON alert_history(createdAt)")
            db.execSQL("CREATE TABLE IF NOT EXISTS frequent_places (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, latitude REAL NOT NULL, longitude REAL NOT NULL, radiusMeters REAL NOT NULL, visits INTEGER NOT NULL, lastVisit INTEGER NOT NULL, userDefined INTEGER NOT NULL)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_frequent_places_latitude_longitude ON frequent_places(latitude, longitude)")
            db.execSQL("INSERT OR IGNORE INTO alert_rules (id,name,type,enabled,speedKmh,latitude,longitude,radiusMeters,batteryPercent,updatedAt) VALUES (1,'Velocidad alta','SPEED',1,90.0,NULL,NULL,150.0,20,${System.currentTimeMillis()})")
            db.execSQL("INSERT OR IGNORE INTO alert_rules (id,name,type,enabled,speedKmh,latitude,longitude,radiusMeters,batteryPercent,updatedAt) VALUES (2,'Batería baja','LOW_BATTERY',1,90.0,NULL,NULL,150.0,20,${System.currentTimeMillis()})")
        }
    }

    /** Account-scopes SOS outbox rows to prevent a different signed-in user from sending them. */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE sync_operations ADD COLUMN accountId TEXT")
            // Older SOS rows have no trustworthy owner binding; quarantine rather than send under
            // whichever account happens to sign in next. Other operation types remain unchanged.
            db.execSQL("UPDATE sync_operations SET status = 'FAILED', attempts = attempts + 1, lastError = 'SOS anterior sin cuenta asociada; revisar antes de reintentar' WHERE type = 'sos' AND accountId IS NULL")
        }
    }

    /** Debe incluir cada migración nueva; la usa LifeTrackDatabase.create(). */
    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
}
