package com.lifetrack.app.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccessTokenClaimsTest {
    private fun token(payload: String): String = "header.${Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())}.signature"

    @Test fun readsNumericSubjectWithoutPersistingTheToken() {
        assertEquals("42", AccessTokenClaims.userId(token("{\"sub\":\"42\"}")))
    }

    @Test fun rejectsMalformedOrMissingSubject() {
        assertNull(AccessTokenClaims.userId("not-a-jwt"))
        assertNull(AccessTokenClaims.userId(token("{}")))
    }
}
