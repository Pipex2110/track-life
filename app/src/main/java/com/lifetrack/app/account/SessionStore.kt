package com.lifetrack.app.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the short-lived access token and rotating refresh token encrypted with
 * an Android Keystore AES-GCM key. Never log token values.
 *
 * All instances share one process lock because workers and repositories create
 * separate SessionStore objects over the same SharedPreferences file.
 */
class SessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "lifetrack_secure_session",
        Context.MODE_PRIVATE
    )
    private val alias = "lifetrack_session_aes_gcm"

    fun save(accessToken: String, refreshToken: String) = synchronized(PROCESS_LOCK) {
        saveLocked(accessToken, refreshToken)
    }

    fun read(): Pair<String, String>? = synchronized(PROCESS_LOCK) {
        readLocked()
    }

    fun clear() = synchronized(PROCESS_LOCK) {
        prefs.edit().clear().commit()
    }

    /**
     * Atomically rotates credentials only if the session is still the one that
     * initiated the network request. Prevents stale refresh responses from
     * overwriting a newer login or account switch.
     */
    fun saveIfCurrent(
        expectedAccessToken: String,
        expectedRefreshToken: String,
        newAccessToken: String,
        newRefreshToken: String
    ): Boolean = synchronized(PROCESS_LOCK) {
        val current = readLocked()
        if (!matchesSession(current, expectedAccessToken, expectedRefreshToken)) {
            false
        } else {
            saveLocked(newAccessToken, newRefreshToken)
            true
        }
    }

    /** Clears credentials only if they still belong to the operation's snapshot. */
    fun clearIfCurrent(expectedAccessToken: String, expectedRefreshToken: String): Boolean =
        synchronized(PROCESS_LOCK) {
            val current = readLocked()
            if (!matchesSession(current, expectedAccessToken, expectedRefreshToken)) {
                false
            } else {
                prefs.edit().clear().commit()
            }
        }

    private fun readLocked(): Pair<String, String>? {
        val iv = prefs.getString("iv", null) ?: return null
        val data = prefs.getString("data", null) ?: return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            val json = JSONObject(String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), Charsets.UTF_8))
            val access = json.getString("access")
            val refresh = json.getString("refresh")
            access to refresh
        } catch (_: Exception) {
            prefs.edit().clear().commit()
            null
        }
    }

    private fun saveLocked(accessToken: String, refreshToken: String) {
        val plain = JSONObject()
            .put("access", accessToken)
            .put("refresh", refreshToken)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plain)
        check(
            prefs.edit()
                .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .commit()
        ) { "Unable to persist the encrypted Life Track session" }
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private val PROCESS_LOCK = Any()

        internal fun matchesSession(
            current: Pair<String, String>?,
            expectedAccessToken: String,
            expectedRefreshToken: String
        ): Boolean = current != null && current.first == expectedAccessToken && current.second == expectedRefreshToken
    }
}
