package com.lifetrack.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifetrack.app.data.LifeTrackDatabase
import com.lifetrack.app.data.SyncOperationEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the real SQLite/Room query used by OutboxSyncWorker on an Android runtime. */
@RunWith(AndroidJUnit4::class)
class SyncOperationDaoInstrumentedTest {
    private lateinit var database: LifeTrackDatabase

    @Before fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, LifeTrackDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After fun closeDatabase() {
        database.close()
    }

    @Test fun pendingBatchAlwaysPlacesSosBeforeRoutineTrackingOperations() = runBlocking {
        val dao = database.syncOperationDao()
        dao.enqueue(SyncOperationEntity("location-0001", "location", "{}", 1L, accountId = "42"))
        dao.enqueue(SyncOperationEntity("route-00001", "route_points", "{}", 2L, accountId = "42"))
        dao.enqueue(SyncOperationEntity("trip-000001", "trip_summary", "{}", 3L, accountId = "42"))
        dao.enqueue(SyncOperationEntity("sos-0000001", "sos", "{}", 99L, accountId = "42"))

        assertEquals(
            listOf("sos", "trip_summary", "route_points", "location"),
            dao.pending("42", 50).map { it.type }
        )
    }

    @Test fun sosIsIncludedInFirstBoundedBatchEvenWhenManyLocationsAreQueued() = runBlocking {
        val dao = database.syncOperationDao()
        repeat(60) { index ->
            dao.enqueue(SyncOperationEntity("location-${index.toString().padStart(4, '0')}", "location", "{}", index.toLong(), accountId = "42"))
        }
        dao.enqueue(SyncOperationEntity("sos-0000002", "sos", "{}", 10_000L, accountId = "42"))

        val firstBatch = dao.pending("42", 50)
        assertEquals(50, firstBatch.size)
        assertEquals("sos", firstBatch.first().type)
        assertEquals(49, firstBatch.count { it.type == "location" })
    }

    @Test fun sosQueuedForAnotherAccountIsNeverIncludedInThisUsersBatch() = runBlocking {
        val dao = database.syncOperationDao()
        dao.enqueue(SyncOperationEntity("sos-other-0001", "sos", "{}", 1L, accountId = "user-A"))
        dao.enqueue(SyncOperationEntity("sos-current-01", "sos", "{}", 2L, accountId = "user-B"))
        dao.enqueue(SyncOperationEntity("location-other-01", "location", "{}", 3L, accountId = "user-A"))
        dao.enqueue(SyncOperationEntity("location-current", "location", "{}", 4L, accountId = "user-B"))

        assertEquals(listOf("sos-current-01", "location-current"), dao.pending("user-B", 50).map { it.operationId })
        // Both the SOS event and the location event belong to user-B and remain pending.
        assertEquals(2, dao.pendingCount("user-B"))
    }

    @Test fun failedSosRowsAreVisibleAndDeletableOnlyByTheirOwningAccount() = runBlocking {
        val dao = database.syncOperationDao()
        dao.enqueue(SyncOperationEntity("failed-sos-A", "sos", "{}", 1L, status = "FAILED", accountId = "A"))
        dao.enqueue(SyncOperationEntity("failed-sos-B", "sos", "{}", 2L, status = "FAILED", accountId = "B"))
        dao.enqueue(SyncOperationEntity("failed-sos-legacy", "sos", "{}", 3L, status = "FAILED", accountId = null))

        assertEquals(listOf("failed-sos-A"), dao.failed("A", 50).map { it.operationId })
        assertEquals(1, dao.failedCount("A"))
        dao.deleteFailed("A")
        assertEquals(listOf("failed-sos-B"), dao.failed("B", 50).map { it.operationId })
        assertEquals(1, dao.failedCount("B"))
    }
}
