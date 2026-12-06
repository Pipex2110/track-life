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
import com.lifetrack.app.location.ActivityCache
import com.google.android.gms.location.DetectedActivity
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
        val guestDatabase = AccountDatabaseProvider.guest(context)

        assertTrue("Each account must have a distinct Room instance", databaseA !== databaseB)
        assertTrue("Account stores must never reuse the unowned legacy database", databaseA !== legacyDatabase && databaseB !== legacyDatabase)
        assertTrue("Guest data must never reuse the quarantined legacy database", guestDatabase !== legacyDatabase)
        assertTrue("Guest data must never reuse an authenticated account database", guestDatabase !== databaseA && guestDatabase !== databaseB)
        assertTrue("Database filenames must not expose the raw account identity",
            !AccountDatabaseProvider.accountDatabaseName(accountA).contains(accountA))
        // Room opens lazily; force each database file to exist before checking the catalogue.
        databaseA.locationDao().latestSampleTimestamp()
        databaseB.locationDao().latestSampleTimestamp()
        legacyDatabase.locationDao().latestSampleTimestamp()
        guestDatabase.locationDao().latestSampleTimestamp()
        val existingStores = AccountDatabaseProvider.existingDatabases(context)
        assertTrue("Retention catalogue must include account A", existingStores.contains(databaseA))
        assertTrue("Retention catalogue must include account B", existingStores.contains(databaseB))
        assertTrue("Retention catalogue must include legacy", existingStores.contains(legacyDatabase))
        assertTrue("Retention catalogue must include guest", existingStores.contains(guestDatabase))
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

        assertEquals("A must retain its own latest GPS sample", 1_000L, databaseA.locationDao().latestSampleTimestamp() ?: -1L)
        assertEquals("B must retain its own latest GPS sample", 2_000L, databaseB.locationDao().latestSampleTimestamp() ?: -1L)
        assertEquals("A must not read B coordinates", 10.0, databaseA.locationDao().latestSample()!!.latitude, 0.0)
        assertEquals("B must not read A coordinates", -10.0, databaseB.locationDao().latestSample()!!.latitude, 0.0)
        assertEquals("Account A must retain its own active trip", 10L, databaseA.tripDao().activeTrip()!!.startTime)
        assertEquals("Account B must see only its own active trip", 20L, databaseB.tripDao().activeTrip()!!.startTime)
        assertEquals("A must retain its own alert rule", 1, databaseA.alertDao().enabledRules().size)
        assertEquals("B must not see A's alert rule", 0, databaseB.alertDao().enabledRules().size)
        assertEquals("A must retain its own frequent place", "A home", databaseA.frequentPlaceDao().findNear(10.0, 20.0)!!.name)
        assertEquals("B must not see A's frequent place", null, databaseB.frequentPlaceDao().findNear(10.0, 20.0))
        assertEquals("A outbox must contain only A operations", listOf("A-operation"), databaseA.syncOperationDao().pending(accountA).map { it.operationId })
        assertEquals("B outbox must contain only B operations", listOf("B-operation"), databaseB.syncOperationDao().pending(accountB).map { it.operationId })

        // Switching A -> B -> A must reopen the same account store and retain A's history.
        assertSame(databaseA, AccountDatabaseProvider.forAccount(context, accountA))
        assertEquals("A→B→A must preserve A history", 1_000L, AccountDatabaseProvider.forAccount(context, accountA).locationDao().latestSampleTimestamp() ?: -1L)
    }

    @Test fun activityAndTrackingStateAreNamespacedByAccount() = runBlocking {
        val stateA = ActivityStateStore(context, accountA)
        val stateB = ActivityStateStore(context, accountB)
        val guestState = ActivityStateStore(context, AccountDatabaseProvider.GUEST_SCOPE_ID)

        stateA.save(ActivityState.IN_VEHICLE)
        stateA.setTracking(true)
        stateA.saveActiveTripId(77L)
        stateB.save(ActivityState.ON_FOOT)
        guestState.save(ActivityState.IN_VEHICLE)
        guestState.setTracking(true)
        guestState.saveActiveTripId(88L)

        assertEquals(ActivityState.IN_VEHICLE, stateA.load())
        assertTrue(stateA.isTracking())
        assertEquals(77L, stateA.activeTripId() ?: -1L)

        assertEquals(ActivityState.ON_FOOT, stateB.load())
        assertEquals(false, stateB.isTracking())
        assertEquals(null, stateB.activeTripId())
        assertEquals(ActivityState.IN_VEHICLE, guestState.load())
        assertTrue(guestState.isTracking())
        assertEquals(88L, guestState.activeTripId() ?: -1L)
    }
    @Test fun activityRecognitionCacheCannotCrossAccountScopes() {
        ActivityCache.update(accountA, listOf(DetectedActivity(DetectedActivity.IN_VEHICLE, 100)))
        assertEquals(1, ActivityCache.forScope(accountA).size)
        assertTrue("Account B must not inherit A's delayed activity hint", ActivityCache.forScope(accountB).isEmpty())
        ActivityCache.update(accountB, listOf(DetectedActivity(DetectedActivity.WALKING, 90)))
        assertEquals(DetectedActivity.IN_VEHICLE, ActivityCache.forScope(accountA).single().type)
        assertEquals(DetectedActivity.WALKING, ActivityCache.forScope(accountB).single().type)
        ActivityCache.clear(accountA)
        assertTrue(ActivityCache.forScope(accountA).isEmpty())
        assertEquals(DetectedActivity.WALKING, ActivityCache.forScope(accountB).single().type)
        ActivityCache.clear(accountB)
    }

}
