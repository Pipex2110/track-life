package com.lifetrack.app.account

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStoreConcurrencyTest {
    @Test
    fun compareAndSetAcceptsOnlyTheExactSessionSnapshot() {
        val current = "access-A" to "refresh-A"

        assertTrue(SessionStore.matchesSession(current, "access-A", "refresh-A"))
        assertFalse(SessionStore.matchesSession(current, "access-B", "refresh-B"))
        assertFalse(SessionStore.matchesSession(current, "access-A", "refresh-old"))
        assertFalse(SessionStore.matchesSession(null, "access-A", "refresh-A"))
    }

    @Test
    fun accountSwitchCannotBeMistakenForTheOriginalSession() {
        val switchedAccount = "access-B" to "refresh-B"

        assertFalse(SessionStore.matchesSession(switchedAccount, "access-A", "refresh-A"))
    }

    @Test
    fun rotatedCredentialsInvalidateTheOldSnapshot() {
        val rotated = "access-A2" to "refresh-A2"

        assertFalse(SessionStore.matchesSession(rotated, "access-A", "refresh-A"))
        assertTrue(SessionStore.matchesSession(rotated, "access-A2", "refresh-A2"))
    }
}
