package com.lifetrack.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifetrack.app.BuildConfig
import com.lifetrack.app.account.LifeTrackApi
import com.lifetrack.app.account.AccessTokenClaims
import com.lifetrack.app.account.SessionStore
import com.lifetrack.app.account.isUnauthorized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Retries the server receipt acknowledgement after FCM delivery, surviving process death. */
class SosAcknowledgementWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val eventId = inputData.getLong(KEY_EVENT_ID, -1L)
        if (eventId <= 0L) return@withContext Result.failure()
        val expectedAccountId = inputData.getString(KEY_RECIPIENT_ACCOUNT_ID)
            ?: return@withContext Result.failure()
        val sessions = SessionStore(applicationContext)
        val initialSession = sessions.read() ?: return@withContext Result.success()
        if (AccessTokenClaims.userId(initialSession.first) != expectedAccountId) {
            // The user changed accounts after this FCM receipt. Do not acknowledge
            // the event under the newly active account.
            return@withContext Result.success()
        }
        var accessToken = initialSession.first
        var refreshToken = initialSession.second
        val api = LifeTrackApi(BuildConfig.API_BASE_URL) { accessToken }
        try {
            api.acknowledgeSos(eventId)
            Result.success()
        } catch (error: Exception) {
            if ((error as? com.lifetrack.app.account.ApiException)?.statusCode in listOf(403, 404)) return@withContext Result.success()
            if (error.isUnauthorized()) {
                if (refreshToken.isBlank()) return@withContext Result.success()
                try {
                    val refreshed = api.refresh(refreshToken)
                    accessToken = refreshed.getString("access_token")
                    refreshToken = refreshed.getString("refresh_token")
                    if (AccessTokenClaims.userId(accessToken) != expectedAccountId) return@withContext Result.success()
                    if (!SessionStore.matchesSession(sessions.read(), initialSession.first, initialSession.second) ||
                        !sessions.saveIfCurrent(initialSession.first, initialSession.second, accessToken, refreshToken)
                    ) return@withContext Result.success()
                    api.acknowledgeSos(eventId)
                    Result.success()
                } catch (refreshError: Exception) {
                    if ((refreshError as? com.lifetrack.app.account.ApiException)?.statusCode in listOf(403, 404)) Result.success()
                    else if (refreshError.isUnauthorized()) {
                        sessions.clearIfCurrent(accessToken, refreshToken)
                        Result.success()
                    } else Result.retry()
                }
            } else Result.retry()
        }
    }

    companion object {
        const val KEY_EVENT_ID = "sos_event_id"
        const val KEY_RECIPIENT_ACCOUNT_ID = "sos_recipient_account_id"
    }
}
