package com.lifetrack.app.account

import org.json.JSONObject
import java.util.Base64

/** Reads the non-secret JWT subject locally; never logs or persists the token itself. */
object AccessTokenClaims {
    fun userId(accessToken: String): String? = runCatching {
        val parts = accessToken.split('.')
        require(parts.size == 3)
        val payload = String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
        JSONObject(payload).optString("sub").takeIf { it.isNotBlank() }
    }.getOrNull()
}
