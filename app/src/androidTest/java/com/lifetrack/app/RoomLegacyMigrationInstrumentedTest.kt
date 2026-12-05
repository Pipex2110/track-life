package com.lifetrack.app

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifetrack.app.data.LifeTrackDatabaseMigrations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Exercises every supported legacy start version against the production migration objects.
 * Fixtures are reconstructed from the checked-in SQL migration contract, not historical Room JSON.
 */
@RunWith(AndroidJUnit4::class)
class RoomLegacyMigrationInstrumentedTest {
    @Test fun everyLegacyVersionOneThroughFiveMigratesToSixWithoutLosingRows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (sourceVersion in 1..5) {
            val name = "lifetrack_migration_${sourceVersion}_${UUID.randomUUID().toString().replace("-", "")}.db"
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(name)
                    .callback(object : SupportSQLiteOpenHelper.Callback(sourceVersion) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            createFixture(db, sourceVersion)
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                            error("Fixture must be created directly at version $sourceVersion")
                        }
                    })
                    .build()
            )

            try {
                val db = helper.writableDatabase
                var currentVersion = sourceVersion
                while (currentVersion < 6) {
                    val migration = LifeTrackDatabaseMigrations.ALL.single { it.startVersion == currentVersion }
                    migration.migrate(db)
                    currentVersion = migration.endVersion
                }

                assertEquals("Migration path must reach v$sourceVersion -> v6", 6, currentVersion)
                assertEquals(1L, scalar(db, "SELECT COUNT(*) FROM location_samples"))
                db.query("SELECT timestamp, tripId FROM location_samples WHERE id = 1").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(500L, cursor.getLong(0))
                    if (sourceVersion == 1) assertTrue(cursor.isNull(1))
                    else assertEquals(10L, cursor.getLong(1))
                }

                assertEquals(if (sourceVersion == 1) 0L else 1L, scalar(db, "SELECT COUNT(*) FROM trips"))
                db.query("SELECT syncStatus FROM trips WHERE id = 10").use { cursor ->
                    if (sourceVersion == 1) assertEquals(false, cursor.moveToFirst())
                    else {
                        assertTrue(cursor.moveToFirst())
                        assertEquals(if (sourceVersion >= 4) "SYNCED" else "LOCAL_ONLY", cursor.getString(0))
                    }
                }

                assertEquals(if (sourceVersion < 3) 0L else 2L, scalar(db, "SELECT COUNT(*) FROM sync_operations"))
                if (sourceVersion >= 3) {
                    db.query("SELECT status, attempts, accountId FROM sync_operations WHERE operationId = 'sos-legacy'").use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals("FAILED", cursor.getString(0))
                        assertEquals(1L, cursor.getLong(1))
                        assertTrue(cursor.isNull(2))
                    }
                    db.query("SELECT status, accountId FROM sync_operations WHERE operationId = 'location-legacy'").use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals("PENDING", cursor.getString(0))
                        assertTrue(cursor.isNull(1))
                    }
                } else {
                    assertEquals(0L, scalar(db, "SELECT COUNT(*) FROM sync_operations"))
                }

                assertEquals(if (sourceVersion < 5) 2L else 3L, scalar(db, "SELECT COUNT(*) FROM alert_rules"))
                assertEquals(if (sourceVersion < 5) 0L else 1L, scalar(db, "SELECT COUNT(*) FROM alert_history"))
                assertEquals(if (sourceVersion < 5) 0L else 1L, scalar(db, "SELECT COUNT(*) FROM frequent_places"))
                val foreignKeyCount = db.query("PRAGMA foreign_key_list('location_samples')").use { it.count.toLong() }
                assertEquals(0L, foreignKeyCount)
                assertTrue("v6 must expose the nullable accountId column", hasColumn(db, "sync_operations", "accountId"))
            } finally {
                helper.close()
                context.deleteDatabase(name)
            }
        }
    }

    private fun scalar(db: SupportSQLiteDatabase, sql: String): Long =
        db.query(sql).use { cursor ->
            check(cursor.moveToFirst()) { "Query returned no rows: $sql" }
            cursor.getLong(0)
        }

    private fun hasColumn(db: SupportSQLiteDatabase, table: String, column: String): Boolean =
        db.query("PRAGMA table_info('$table')").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            var found = false
            while (cursor.moveToNext()) if (cursor.getString(nameIndex) == column) found = true
            found
        }

    private fun createFixture(db: SupportSQLiteDatabase, version: Int) {
        db.execSQL(
            "CREATE TABLE location_samples (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL," +
                "timestamp INTEGER NOT NULL," +
                "latitude REAL NOT NULL," +
                "longitude REAL NOT NULL," +
                "accuracyMeters REAL NOT NULL," +
                "speedMps REAL NOT NULL," +
                "activity TEXT NOT NULL)"
        )

        if (version >= 2) {
            db.execSQL("ALTER TABLE location_samples ADD COLUMN tripId INTEGER")
            db.execSQL(
                "CREATE TABLE trips (" +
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
            db.execSQL("INSERT INTO trips (id,startTime,endTime,distanceMeters,durationSeconds,averageSpeedMps,maxSpeedMps,startLatitude,startLongitude,endLatitude,endLongitude,status) VALUES (10,400,NULL,25.0,60,1.0,2.0,NULL,NULL,NULL,NULL,'COMPLETED')")
        }

        if (version >= 3) {
            db.execSQL(
                "CREATE TABLE sync_operations (" +
                    "operationId TEXT NOT NULL PRIMARY KEY," +
                    "type TEXT NOT NULL," +
                    "payloadJson TEXT NOT NULL," +
                    "createdAt INTEGER NOT NULL," +
                    "attempts INTEGER NOT NULL," +
                    "status TEXT NOT NULL," +
                    "lastError TEXT)"
            )
            db.execSQL("CREATE INDEX index_sync_operations_status_createdAt ON sync_operations(status, createdAt)")
            db.execSQL("INSERT INTO sync_operations (operationId,type,payloadJson,createdAt,attempts,status,lastError) VALUES ('sos-legacy','sos','{}',1,0,'PENDING',NULL)")
            db.execSQL("INSERT INTO sync_operations (operationId,type,payloadJson,createdAt,attempts,status,lastError) VALUES ('location-legacy','location','{}',2,0,'PENDING',NULL)")
        }

        if (version >= 4) {
            db.execSQL("ALTER TABLE trips ADD COLUMN clientTripId TEXT")
            db.execSQL("ALTER TABLE trips ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
            db.execSQL("CREATE INDEX index_trips_clientTripId ON trips(clientTripId)")
            db.execSQL("UPDATE trips SET clientTripId = 'client-trip-10', syncStatus = 'SYNCED' WHERE id = 10")
        }

        if (version >= 5) {
            db.execSQL("CREATE TABLE alert_rules (id INTEGER NOT NULL PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL, enabled INTEGER NOT NULL, speedKmh REAL NOT NULL, latitude REAL, longitude REAL, radiusMeters REAL NOT NULL, batteryPercent INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE alert_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, ruleId INTEGER NOT NULL, title TEXT NOT NULL, message TEXT NOT NULL, type TEXT NOT NULL, createdAt INTEGER NOT NULL, notified INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX index_alert_history_createdAt ON alert_history(createdAt)")
            db.execSQL("CREATE TABLE frequent_places (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, latitude REAL NOT NULL, longitude REAL NOT NULL, radiusMeters REAL NOT NULL, visits INTEGER NOT NULL, lastVisit INTEGER NOT NULL, userDefined INTEGER NOT NULL)")
            db.execSQL("CREATE UNIQUE INDEX index_frequent_places_latitude_longitude ON frequent_places(latitude, longitude)")
            db.execSQL("INSERT INTO alert_rules VALUES (1,'Velocidad alta','SPEED',1,90.0,NULL,NULL,150.0,20,100)")
            db.execSQL("INSERT INTO alert_rules VALUES (2,'Batería baja','LOW_BATTERY',1,90.0,NULL,NULL,150.0,20,100)")
            db.execSQL("INSERT INTO alert_rules VALUES (3,'Regla propia','SPEED',1,110.0,NULL,NULL,150.0,20,100)")
            db.execSQL("INSERT INTO alert_history (id,ruleId,title,message,type,createdAt,notified) VALUES (1,3,'Aviso','Prueba','SPEED',200,1)")
            db.execSQL("INSERT INTO frequent_places (id,name,latitude,longitude,radiusMeters,visits,lastVisit,userDefined) VALUES (1,'Casa',10.0,20.0,150.0,3,300,1)")
        }

        if (version == 1) {
            db.execSQL("INSERT INTO location_samples (id,timestamp,latitude,longitude,accuracyMeters,speedMps,activity) VALUES (1,500,10.0,20.0,5.0,0.0,'ON_FOOT')")
        } else {
            db.execSQL("INSERT INTO location_samples (id,timestamp,latitude,longitude,accuracyMeters,speedMps,activity,tripId) VALUES (1,500,10.0,20.0,5.0,0.0,'ON_FOOT',10)")
        }
    }
}
