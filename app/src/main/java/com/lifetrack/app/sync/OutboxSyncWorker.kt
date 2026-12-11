package com.lifetrack.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifetrack.app.BuildConfig
import com.lifetrack.app.account.LifeTrackApi
import com.lifetrack.app.account.SessionStore
import com.lifetrack.app.account.isUnauthorized
import com.lifetrack.app.data.AccountDatabaseProvider
import com.lifetrack.app.data.LocalRetentionMaintenance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_RETRYABLE_ATTEMPTS = 10
internal const val OUTBOX_INPUT_ACCOUNT_ID = "account_id"

/** Never upload legacy/unowned outbox rows without a verified local account subject. */
internal fun hasAuthenticatedSyncAccount(accountId: String?): Boolean = !accountId.isNullOrBlank()

/** Every scheduled sync, periodic or one-shot, must carry its immutable account subject. */
internal fun isScheduledSyncAccountCurrent(expectedAccountId: String?, activeAccountId: String): Boolean =
    !expectedAccountId.isNullOrBlank() && expectedAccountId == activeAccountId

/** Sends durable outbox operations in bounded batches; accepted rows are deleted only after server ACK. */
class OutboxSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val sessions = SessionStore(applicationContext)
        val session = sessions.read() ?: return@withContext Result.success()
        val accountId = com.lifetrack.app.account.AccessTokenClaims.userId(session.first)
        // A null subject would select accountId IS NULL rows in Room. Fail closed instead:
        // preserve the queue and wait for a valid account session rather than risk cross-account upload.
        if (!hasAuthenticatedSyncAccount(accountId)) return@withContext Result.success()
        val authenticatedAccountId = accountId ?: return@withContext Result.success()
        val scheduledAccountId = inputData.getString(OUTBOX_INPUT_ACCOUNT_ID)
        if (!isScheduledSyncAccountCurrent(scheduledAccountId, authenticatedAccountId)) {
            // A delayed one-shot from account A must never be reinterpreted as account B work.
            return@withContext Result.success()
        }
        val db = AccountDatabaseProvider.forAccount(applicationContext, authenticatedAccountId)

        try {
            // Re-apply retention immediately before upload; stale GPS must never leave the device.
            LocalRetentionMaintenance.run(db)
            val dao = db.syncOperationDao()
            val batch = dao.pending(authenticatedAccountId, 50)
            if (batch.isEmpty()) {
                try {
                    TripReconciliationWorker.runNow(applicationContext, authenticatedAccountId)
                } catch (_: Exception) {
                    // Reconciliation is best-effort; the outbox remains healthy.
                }
                return@withContext Result.success()
            }

            var activeAccessToken = session.first
            var activeRefreshToken = session.second
            // Bind this work attempt to its initial account snapshot. A later login must
            // not change the Authorization header of an already-running worker.
            val api = LifeTrackApi(BuildConfig.API_BASE_URL) { activeAccessToken }
            val payload = JSONArray()
            batch.forEach { operation ->
                payload.put(
                    JSONObject()
                        .put("operation_id", operation.operationId)
                        .put("type", operation.type)
                        .put("payload", JSONObject(operation.payloadJson))
                )
            }

            val response = try {
                api.sync(payload)
            } catch (firstError: Exception) {
                if (firstError.isUnauthorized()) {
                    if (!SessionStore.matchesSession(sessions.read(), activeAccessToken, activeRefreshToken)) {
                        // Another login/logout owns the current session. Leave this account's
                        // queue untouched; a future login for that account can resume it.
                        return@withContext Result.success()
                    }
                    if (activeRefreshToken.isNotBlank()) {
                        try {
                            val refreshed = api.refresh(activeRefreshToken)
                            val nextAccess = refreshed.getString("access_token")
                            val nextRefresh = refreshed.getString("refresh_token")
                            if (com.lifetrack.app.account.AccessTokenClaims.userId(nextAccess) != accountId ||
                                !sessions.saveIfCurrent(activeAccessToken, activeRefreshToken, nextAccess, nextRefresh)
                            ) {
                                return@withContext Result.success()
                            }
                            activeAccessToken = nextAccess
                            activeRefreshToken = nextRefresh
                            api.sync(payload)
                        } catch (refreshError: Exception) {
                            if (refreshError.isUnauthorized()) {
                                // Clear only the credentials used by this failed refresh.
                                sessions.clearIfCurrent(activeAccessToken, activeRefreshToken)
                                return@withContext Result.success()
                            }
                            // Transient refresh failure: keep rows and retry with backoff.
                            return@withContext Result.retry()
                        }
                    } else {
                        sessions.clearIfCurrent(activeAccessToken, activeRefreshToken)
                        return@withContext Result.success()
                    }
                } else {
                    return@withContext Result.retry()
                }
            }

            // A response from an old account snapshot must not mutate even that account's
            // pending queue after the user has switched identity.
            if (!SessionStore.matchesSession(sessions.read(), activeAccessToken, activeRefreshToken)) {
                return@withContext Result.success()
            }

            val accepted = response.optJSONArray("accepted") ?: JSONArray()
            val acceptedIds = buildList {
                for (index in 0 until accepted.length()) {
                    accepted.optJSONObject(index)?.optString("operation_id")
                        ?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
            if (acceptedIds.isNotEmpty()) dao.deleteAccepted(acceptedIds)

            val rejected = response.optJSONArray("rejected") ?: JSONArray()
            for (index in 0 until rejected.length()) {
                val item = rejected.optJSONObject(index) ?: continue
                val id = item.optString("operation_id")
                if (id.isBlank()) continue
                val reason = item.optString("reason", "El servidor rechazó la operación").take(300)
                val attempts = batch.firstOrNull { it.operationId == id }?.attempts ?: 0
                if (item.optBoolean("retryable", false) && attempts + 1 < MAX_RETRYABLE_ATTEMPTS) {
                    // Dependencia temporal (p. ej. la ruta llegó antes que el resumen del viaje): sigue PENDING.
                    dao.recordFailure(id, reason)
                } else {
                    // Rejected payloads are retained for diagnosis but excluded from automatic retries.
                    dao.markFailed(id, reason)
                }
            }

            val acceptedSet = acceptedIds.toSet()
            val rejectedSet = buildSet {
                for (index in 0 until rejected.length()) {
                    rejected.optJSONObject(index)?.optString("operation_id")
                        ?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
            val accountedFor = acceptedSet + rejectedSet
            val unaccounted = batch.filterNot { it.operationId in accountedFor }
            unaccounted.forEach { dao.recordFailure(it.operationId, "El servidor no confirmó esta operación") }

            if (unaccounted.isNotEmpty() || dao.pendingCount(authenticatedAccountId) > 0) {
                Result.retry()
            } else {
                try {
                    TripReconciliationWorker.runNow(applicationContext, authenticatedAccountId)
                } catch (_: Exception) {
                    // Trip reconciliation can be retried independently.
                }
                Result.success()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
