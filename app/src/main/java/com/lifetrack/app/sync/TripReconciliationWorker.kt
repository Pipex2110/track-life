package com.lifetrack.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifetrack.app.BuildConfig
import com.lifetrack.app.account.LifeTrackApi
import com.lifetrack.app.account.SessionStore
import com.lifetrack.app.account.isUnauthorized
import com.lifetrack.app.data.AccountDatabaseProvider
import com.lifetrack.app.data.TripSyncRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pulls the authoritative trip summaries after outbox sync, preserving local pending trips. */
class TripReconciliationWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    companion object {
        fun runNow(context: Context) {
            val request = androidx.work.OneTimeWorkRequestBuilder<TripReconciliationWorker>()
                .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val accountId = SessionStore(context.applicationContext).read()?.first
                ?.let { com.lifetrack.app.account.AccessTokenClaims.userId(it) }
                ?: return
            val workName = "lifetrack_trip_reconciliation_" +
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(accountId.toByteArray())
                    .take(8).joinToString("") { "%02x".format(it) }
            androidx.work.WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                workName,
                androidx.work.ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val sessions = SessionStore(applicationContext)
        val session = sessions.read() ?: return@withContext Result.success()
        val accountId = com.lifetrack.app.account.AccessTokenClaims.userId(session.first)
            ?: return@withContext Result.success()
        val db = AccountDatabaseProvider.forAccount(applicationContext, accountId)
        try {
            // Keep the server request bound to the account snapshot that started this worker.
            val api = LifeTrackApi(BuildConfig.API_BASE_URL) { session.first }
            TripSyncRepository(db, api) {
                SessionStore.matchesSession(sessions.read(), session.first, session.second) &&
                    com.lifetrack.app.account.AccessTokenClaims.userId(session.first) == accountId
            }.reconcile()
            Result.success()
        } catch (e: Exception) {
            if (e.isUnauthorized()) {
                sessions.clearIfCurrent(session.first, session.second)
                Result.success()
            } else Result.retry()
        }
    }
}
