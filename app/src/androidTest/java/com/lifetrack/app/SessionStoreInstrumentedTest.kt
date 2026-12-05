package com.lifetrack.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import com.lifetrack.app.account.SessionStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies encrypted session compare-and-set against the real Android Keystore runtime. */
@RunWith(AndroidJUnit4::class)
class SessionStoreInstrumentedTest {
    private lateinit var store: SessionStore

    @Before fun setUp() {
        store = SessionStore(ApplicationProvider.getApplicationContext<Context>())
        store.clear()
    }

    @After fun tearDown() {
        store.clear()
    }

    @Test fun staleRefreshCannotOverwriteANewerAccountLogin() {
        store.save("access-A", "refresh-A")
        store.save("access-B", "refresh-B")

        assertFalse(store.saveIfCurrent("access-A", "refresh-A", "access-A2", "refresh-A2"))
        assertEquals("access-B" to "refresh-B", store.read())
    }

    @Test fun staleLogoutCannotClearANewerAccountLogin() {
        store.save("access-A", "refresh-A")
        store.save("access-B", "refresh-B")

        assertFalse(store.clearIfCurrent("access-A", "refresh-A"))
        assertEquals("access-B" to "refresh-B", store.read())
    }

    @Test fun matchingRefreshSnapshotCanRotateCredentials() {
        store.save("access-A", "refresh-A")

        assertTrue(store.saveIfCurrent("access-A", "refresh-A", "access-A2", "refresh-A2"))
        assertEquals("access-A2" to "refresh-A2", store.read())
        assertFalse(store.saveIfCurrent("access-A", "refresh-A", "access-A3", "refresh-A3"))
    }

    @Test fun matchingLogoutSnapshotClearsOnlyItsOwnSession() {
        store.save("access-A", "refresh-A")

        assertTrue(store.clearIfCurrent("access-A", "refresh-A"))
        assertNull(store.read())
    }
}
