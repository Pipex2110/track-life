package com.lifetrack.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifetrack.app.data.AccountDatabaseProvider
import com.lifetrack.app.data.ActivityStateStore
import com.lifetrack.app.data.LocationSample
import com.lifetrack.app.data.TripEntity
import com.lifetrack.app.data.AlertRuleEntity
import com.lifetrack.app.data.FrequentPlaceEntity
import com.lifetrack.app.data.SyncOperationEntity
import com.lifetrack.app.domain.ActivityState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Proves account A/B isolation against real on-device SQLite and DataStore implementations. */
@RunWith(AndroidJUnit4::class)
class AccountDataIsolationInstrumentedTest {
    private lateinit var context: Context
    private lateinit var accountA: String
    private lateinit var accountB: String

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val suffix = UUID.randomUUID().toString()
        accountA = "instrumented-A-$suffix"
        accountB = "instrumented-B-$suffix"
    }

    @After fun tearDown() {
        AccountDatabaseProvider.deleteForTest(context, accountA)
        AccountDatabaseProvider.deleteForTest(context, accountB)
    }

    @Test fun accountDatabasesAreDistinctAndNeverExposeOtherProfilesGps() = runBlocking {
        val databaseA = AccountDatabaseProvider.forAccount(context, accountA)
        val databaseB = AccountDatabaseProvider.forAccount(context, accountB)
        val legacyDatabase = AccountDatabaseProvider.legacy(context)

        assertTrue("Each account must have a distinct Room instance", databaseA !== databaseB)
        assertTrue("Account stores must never reuse the unowned legacy database", databaseA !== legacyDatabase && databaseB !== legacyDatabase)
        assertTrue("Database filenames must not expose the raw account identity",
            !AccountDatabaseProvider.accountDatabaseName(accountA).contains(accountA))
        val existingStores = AccountDatabaseProvider.existingDatabases(context)
        assertTrue(existingStores.contains(databaseA))
        assertTrue(existingStores.contains(databaseB))
        assertTrue(existingStores.contains(legacyDatabase))
        assertSame(databaseA, AccountDatabaseProvider.forAccount(context, accountA))

        databaseA.locationDao().insert(
            LocationSample(
                timestamp = 1_000L,
                latitude = 10.0,
                longitude = 20.0,
                accuracyMeters = 5f,
                speedMps = 0f,
                activity = "A"
            )
        )
        databaseB.locationDao().insert(
            LocationSample(
                timestamp = 2_000L,
                latitude = -10.0,
                longitude = -20.0,
                accuracyMeters = 7f,
                speedMps = 1f,
                activity = "B"
            )
        )
        databaseA.tripDao().insert(TripEntity(startTime = 10L))
        databaseB.tripDao().insert(TripEntity(startTime = 20L))
        databaseA.alertDao().saveRule(AlertRuleEntity(id = 101L, name = "A only", type = "SPEED"))
        databaseA.frequentPlaceDao().save(
            FrequentPlaceEntity(name = "A home", latitude = 10.0, longitude = 20.0)
        )
        databaseA.syncOperationDao().enqueue(
            SyncOperationEntity("A-operation", "location", "{}", 1L, accountId = accountA)
        )
        databaseB.syncOperationDao().enqueue(
            SyncOperationEntity("B-operation", "location", "{}", 2L, accountId = accountB)
        )

        assertEquals(1_000L, databaseA.locationDao().latestSampleTimestamp())
        assertEquals(2_000L, databaseB.locationDao().latestSampleTimestamp())
        assertEquals(10.0, databaseA.locationDao().latestSample()!!.latitude, 0.0)
        assertEquals(-10.0, databaseB.locationDao().latestSample()!!.latitude, 0.0)
        assertEquals(null, databaseA.tripDao().activeTrip())
        assertEquals(20L, databaseB.tripDao().activeTrip()!!.startTime)
        assertEquals(1, databaseA.alertDao().enabledRules().size)
        assertEquals(0, databaseB.alertDao().enabledRules().size)
        assertEquals("A home", databaseA.frequentPlaceDao().findNear(10.0, 20.0)!!.name)
        assertEquals(null, databaseB.frequentPlaceDao().findNear(10.0, 20.0))
        assertEquals(listOf("A-operation"), databaseA.syncOperationDao().pending(accountA).map { it.operationId })
        assertEquals(listOf("B-operation"), databaseB.syncOperationDao().pending(accountB).map { it.operationId })

        // Switching A -> B -> A must reopen the same account store and retain A's history.
        assertSame(databaseA, AccountDatabaseProvider.forAccount(context, accountA))
        assertEquals(1_000L, AccountDatabaseProvider.forAccount(context, accountA).locationDao().latestSampleTimestamp())
    }

    @Test fun activityAndTrackingStateAreNamespacedByAccount() = runBlocking {
        val stateA = ActivityStateStore(context, accountA)
        val stateB = ActivityStateStore(context, accountB)

        stateA.save(ActivityState.IN_VEHICLE)
        stateA.setTracking(true)
        stateA.saveActiveTripId(77L)
        stateB.save(ActivityState.ON_FOOT)

        assertEquals(ActivityState.IN_VEHICLE, stateA.load())
        assertTrue(stateA.isTracking())
        assertEquals(77L, stateA.activeTripId() ?: -1L)

        assertEquals(ActivityState.ON_FOOT, stateB.load())
        assertEquals(false, stateB.isTracking())
        assertEquals(null, stateB.activeTripId())
    }
}
