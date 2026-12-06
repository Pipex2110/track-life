package com.lifetrack.app.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SharingPreferenceKeyTest {
    @Test fun sameAccountResolvesToStablePreferenceKey() {
        assertEquals(sharingPreferenceKey("account-A"), sharingPreferenceKey("account-A"))
    }

    @Test fun differentAccountsNeverShareConsentPreferenceKey() {
        assertNotEquals(sharingPreferenceKey("account-A"), sharingPreferenceKey("account-B"))
    }

    @Test fun missingAccountUsesOnlyLegacyPreferenceKey() {
        assertEquals("sharing_enabled_legacy", sharingPreferenceKey(null))
        assertEquals("sharing_enabled_legacy", sharingPreferenceKey(""))
    }
}
