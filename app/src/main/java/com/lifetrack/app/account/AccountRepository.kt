package com.lifetrack.app.account

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import com.lifetrack.app.data.LifeTrackDatabase
import com.lifetrack.app.data.SyncOperationEntity
import com.lifetrack.app.sync.SyncScheduler

/**
 * Network operations are always moved off the main thread.
 * The caller supplies the configured HTTPS API base URL.
 */
class AccountRepository(context: Context, private val baseUrl: String) {
    private val appContext = context.applicationContext
    private val sessions = SessionStore(appContext)
    private val prefsContext = appContext
    private val api = LifeTrackApi(baseUrl) { sessions.read()?.first }

    suspend fun register(email: String, displayName: String, password: String): JSONObject =
        withContext(Dispatchers.IO) {
            api.register(email, displayName, password).also { persistTokens(it); runCatching { api.requestEmailVerification(email) } }
        }

    suspend fun login(email: String, password: String): JSONObject =
        withContext(Dispatchers.IO) {
            api.login(email, password).also(::persistTokens)
        }

    suspend fun requestEmailVerification(email: String): JSONObject = withContext(Dispatchers.IO) { api.requestEmailVerification(email) }
    suspend fun confirmEmailVerification(email: String, code: String): JSONObject = withContext(Dispatchers.IO) { api.confirmEmailVerification(email, code) }
    suspend fun requestPasswordReset(email: String): JSONObject = withContext(Dispatchers.IO) { api.requestPasswordReset(email) }
    suspend fun confirmPasswordReset(email: String, code: String, newPassword: String): JSONObject = withContext(Dispatchers.IO) { api.confirmPasswordReset(email, code, newPassword) }
    suspend fun registerFcmToken(token: String) = withContext(Dispatchers.IO) { api.registerFcmToken(token) }
    suspend fun unregisterFcmToken(token: String) = withContext(Dispatchers.IO) { api.unregisterFcmToken(token) }
    suspend fun acknowledgeSos(eventId: Long) = withContext(Dispatchers.IO) { api.acknowledgeSos(eventId) }

    /** Registers the current Firebase token after login; no-op until Firebase local config is supplied. */
    fun registerCurrentFcmToken() {
        val session = sessions.read() ?: return
        if (!com.lifetrack.app.notifications.FirebaseBootstrap.initialize(appContext)) return
        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    // Token retrieval may finish after logout/account switch. Never register it
                    // under a session different from the one that requested registration.
                    if (!SessionStore.matchesSession(sessions.read(), session.first, session.second)) return@launch
                    val accountApi = LifeTrackApi(baseUrl) { session.first }
                    val registered = runCatching { accountApi.registerFcmToken(token) }.isSuccess
                    if (registered && !SessionStore.matchesSession(sessions.read(), session.first, session.second)) {
                        // The device switched accounts while Firebase was resolving the token.
                        // Undo the stale association using the original account credentials.
                        runCatching { accountApi.unregisterFcmToken(token) }
                    }
                }
            }
    }

    suspend fun refreshSession(): Boolean = withContext(Dispatchers.IO) {
        val current = sessions.read() ?: return@withContext false
        try {
            val result = LifeTrackApi(baseUrl) { current.first }.refresh(current.second)
            val nextAccess = result.getString("access_token")
            val nextRefresh = result.getString("refresh_token")
            // Do not let a late refresh response resurrect or overwrite another account.
            sessions.saveIfCurrent(current.first, current.second, nextAccess, nextRefresh)
        } catch (error: Exception) {
            // Network/server failures are not proof that credentials are revoked.
            // Only discard the exact snapshot on an authentication rejection.
            if (error.isUnauthorized()) sessions.clearIfCurrent(current.first, current.second)
            false
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val current = sessions.read()
        if (current != null) {
            val accountApi = LifeTrackApi(baseUrl) { current.first }
            runCatching { accountApi.logout(current.second) }
            if (com.lifetrack.app.notifications.FirebaseBootstrap.initialize(appContext)) {
                runCatching {
                    val token = com.google.android.gms.tasks.Tasks.await(com.google.firebase.messaging.FirebaseMessaging.getInstance().token)
                    accountApi.unregisterFcmToken(token)
                }
            }
            // A concurrent login may have installed a different account while logout
            // was waiting on the network. Clear only the session that was logged out.
            if (sessions.clearIfCurrent(current.first, current.second)) {
                contextPrefs().edit().putBoolean("sharing_enabled_any", false).apply()
            }
        } else {
            contextPrefs().edit().putBoolean("sharing_enabled_any", false).apply()
        }
    }

    suspend fun currentUser(): JSONObject = withContext(Dispatchers.IO) { api.currentUser() }
    suspend fun updateProfile(displayName: String): JSONObject = withContext(Dispatchers.IO) { api.updateProfile(displayName) }
    suspend fun changePassword(currentPassword: String, newPassword: String) = withContext(Dispatchers.IO) {
        val current = sessions.read() ?: throw IllegalStateException("No hay una sesión activa")
        LifeTrackApi(baseUrl) { current.first }.changePassword(currentPassword, newPassword)
        // The backend revokes sessions and device tokens after a password change.
        sessions.clearIfCurrent(current.first, current.second)
    }

    /** `true` si hay una sesión guardada en este dispositivo (no comprueba que el servidor la acepte). */
    suspend fun hasSession(): Boolean = withContext(Dispatchers.IO) { sessions.read() != null }

    /** Datos personales almacenados en el servidor (derecho de acceso). */
    suspend fun exportMyData(): JSONObject = withContext(Dispatchers.IO) { api.exportMyData() }

    /**
     * Borra la cuenta en el servidor. Si tiene éxito descarta también la sesión y la cola de
     * sincronización local, porque esas operaciones pertenecían a una cuenta que ya no existe.
     * Los viajes ya guardados en este teléfono no se tocan.
     */
    suspend fun deleteAccount(password: String) = withContext(Dispatchers.IO) {
        val current = sessions.read() ?: throw IllegalStateException("No hay una sesión activa")
        val accountId = AccessTokenClaims.userId(current.first)
            ?: throw IllegalStateException("No se pudo identificar la cuenta")
        LifeTrackApi(baseUrl) { current.first }.deleteAccount(password)
        val cleared = sessions.clearIfCurrent(current.first, current.second)
        if (cleared) contextPrefs().edit().putBoolean("sharing_enabled_any", false).apply()
        // Keep any other account's queued operations and cached state intact if a concurrent sign-in occurred.
        withDb { it.syncOperationDao().deleteAccountOperations(accountId) }
    }

    suspend fun deleteCircle(circleId: Long) = withContext(Dispatchers.IO) { api.deleteCircle(circleId) }

    // --- Cola de sincronización local (outbox) ---
    /** (pendientes, fallidas) */
    suspend fun syncQueueSummary(): Pair<Int, Int> = withDb { db ->
        val dao = db.syncOperationDao()
        val accountId = AccessTokenClaims.userId(sessions.read()?.first.orEmpty())
        dao.pendingCount(accountId) to dao.failedCount(accountId)
    }
    suspend fun failedOperations(): List<SyncOperationEntity> {
        val accountId = AccessTokenClaims.userId(sessions.read()?.first.orEmpty())
        return withDb { it.syncOperationDao().failed(accountId, 50) }
    }
    suspend fun retryFailedOperations() {
        val accountId = AccessTokenClaims.userId(sessions.read()?.first.orEmpty())
        withDb { it.syncOperationDao().retryAllFailed(accountId) }
        SyncScheduler.enqueueNow(appContext)
    }
    suspend fun discardFailedOperations() {
        val accountId = AccessTokenClaims.userId(sessions.read()?.first.orEmpty())
        withDb { it.syncOperationDao().deleteFailed(accountId) }
    }
    /** Borra toda la cola solo en acciones explícitas de eliminación de datos/cuenta; logout conserva la cola. */
    suspend fun discardPendingSync() = withDb { it.syncOperationDao().deleteAll() }

    private suspend fun <T> withDb(block: suspend (LifeTrackDatabase) -> T): T = withContext(Dispatchers.IO) {
        val db = LifeTrackDatabase.create(appContext)
        try { block(db) } finally { db.close() }
    }

    suspend fun createCircle(name: String): JSONObject = withContext(Dispatchers.IO) { api.createCircle(name) }
    suspend fun createSocketTicket(circleId: Long): JSONObject = withContext(Dispatchers.IO) {
        api.createSocketTicket(circleId)
    }
    fun circleWebSocketUrl(circleId: Long, ticket: String): String =
        api.circleWebSocketUrl(circleId, ticket)
    suspend fun memberLocations(circleId: Long): org.json.JSONArray = withContext(Dispatchers.IO) {
        api.memberLocations(circleId)
    }

    suspend fun circles(): org.json.JSONArray = withContext(Dispatchers.IO) {
        api.listCircles().also(::cacheSharingConsent)
    }
    suspend fun createInvite(circleId: Long): JSONObject = withContext(Dispatchers.IO) { api.createInvite(circleId) }
    suspend fun listMembers(circleId: Long): org.json.JSONArray = withContext(Dispatchers.IO) { api.listMembers(circleId) }
    suspend fun removeMember(circleId: Long, memberUserId: Long) = withContext(Dispatchers.IO) { api.removeMember(circleId, memberUserId) }
    suspend fun leaveCircle(circleId: Long) = withContext(Dispatchers.IO) { api.leaveCircle(circleId) }
    suspend fun setSharing(circleId: Long, enabled: Boolean): JSONObject = withContext(Dispatchers.IO) {
        api.setSharing(circleId, enabled).also { cacheSharingConsent(api.listCircles()) }
    }
    suspend fun joinCircle(code: String): JSONObject = withContext(Dispatchers.IO) { api.joinCircle(code) }
    suspend fun publishLocation(lat: Double, lon: Double, accuracy: Float?, speed: Double?, activity: String, battery: Int?) =
        withContext(Dispatchers.IO) { api.publishLocation(lat, lon, accuracy, speed, activity, battery) }
    suspend fun sendSos(circleId: Long?, lat: Double?, lon: Double?, message: String): JSONObject =
        withContext(Dispatchers.IO) {
            // Generate the id before the first request. The exact same operation_id is retained
            // if the response is lost, preventing duplicate emergency events on retry.
            val accountId = AccessTokenClaims.userId(sessions.read()?.first.orEmpty())
                ?: throw IllegalStateException("No se pudo identificar la cuenta para guardar la alerta SOS")
            val operation = com.lifetrack.app.data.SyncOperationFactory.sos(circleId, lat, lon, message, accountId)
            val envelope = JSONObject()
                .put("operation_id", operation.operationId)
                .put("type", operation.type)
                .put("payload", JSONObject(operation.payloadJson))
            try {
                val response = api.sync(org.json.JSONArray().put(envelope))
                val accepted = response.optJSONArray("accepted") ?: org.json.JSONArray()
                val confirmed = (0 until accepted.length()).any { index ->
                    accepted.optJSONObject(index)?.optString("operation_id") == operation.operationId
                }
                if (confirmed) JSONObject().put("id", operation.operationId).put("pending_delivery", false)
                else {
                    val rejected = response.optJSONArray("rejected") ?: org.json.JSONArray()
                    val item = (0 until rejected.length()).mapNotNull { rejected.optJSONObject(it) }
                        .firstOrNull { it.optString("operation_id") == operation.operationId }
                    if (item?.optBoolean("retryable", false) == true) {
                        withDb { it.syncOperationDao().enqueue(operation) }
                        SyncScheduler.enqueueNow(appContext)
                        JSONObject().put("pending_delivery", true)
                    } else throw IllegalStateException(item?.optString("reason") ?: "El servidor no confirmó la alerta SOS")
                }
            } catch (error: Exception) {
                val status = (error as? ApiException)?.statusCode
                val retryable = error is java.io.IOException || status in setOf(401, 408, 425, 429, 500, 502, 503, 504)
                if (!retryable || sessions.read() == null) throw error
                withDb { it.syncOperationDao().enqueue(operation) }
                SyncScheduler.enqueueNow(appContext)
                JSONObject().put("pending_delivery", true)
            }
        }
    suspend fun listSos(circleId: Long): org.json.JSONArray = withContext(Dispatchers.IO) { api.listSos(circleId) }
    suspend fun resolveSos(eventId: Long, status: String): JSONObject = withContext(Dispatchers.IO) { api.resolveSos(eventId, status) }
    suspend fun listTrips(): org.json.JSONArray = withContext(Dispatchers.IO) { api.listTrips() }
    suspend fun tripRoute(clientTripId: String): org.json.JSONArray = withContext(Dispatchers.IO) { api.tripRoute(clientTripId) }

    private fun cacheSharingConsent(circles: org.json.JSONArray) {
        val anyEnabled = (0 until circles.length()).any { index ->
            circles.optJSONObject(index)?.optBoolean("sharing_enabled", false) == true
        }
        contextPrefs().edit().putBoolean("sharing_enabled_any", anyEnabled).apply()
    }

    private fun contextPrefs() = prefsContext.getSharedPreferences("lifetrack_sharing", Context.MODE_PRIVATE)

    private fun persistTokens(result: JSONObject) {
        val access = result.getString("access_token")
        val refresh = result.getString("refresh_token")
        sessions.save(access, refresh)
        SyncScheduler.enqueueNow(appContext)
    }
}
