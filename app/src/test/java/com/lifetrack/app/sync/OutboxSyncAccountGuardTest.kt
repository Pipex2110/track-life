package com.lifetrack.app.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxSyncAccountGuardTest {
    @Test fun refusesMissingOrBlankAccountSubjects() {
        assertFalse(hasAuthenticatedSyncAccount(null))
        assertFalse(hasAuthenticatedSyncAccount(""))
        assertFalse(hasAuthenticatedSyncAccount("   "))
    }

    @Test fun acceptsAResolvedAccountSubject() {
        assertTrue(hasAuthenticatedSyncAccount("42"))
    }

    @Test fun delayedOneShotWorkCannotSwitchToAnotherSignedInAccount() {
        assertTrue(isScheduledSyncAccountCurrent("A", "A"))
        assertFalse(isScheduledSyncAccountCurrent("A", "B"))
        assertFalse(isScheduledSyncAccountCurrent("", "B"))
        assertFalse(isScheduledSyncAccountCurrent(null, "B")) // missing identity must fail closed
        assertFalse(isScheduledSyncAccountCurrent(" ", "B"))
    }
}
