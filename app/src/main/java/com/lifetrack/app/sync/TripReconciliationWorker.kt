package com.lifetrack.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifetrack.app.BuildConfig
import com.lifetrack.app.account.LifeTrackApi
import com.lifetrack.app.account.SessionStore
import com.lifetrack.app.account.isUnauthorized
import com.lifetrack.app.data.LifeTrackDatabase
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
            androidx.work.WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "lifetrack_trip_reconciliation",
                androidx.work.ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val sessions = SessionStore(applicationContext)
        val session = sessions.read() ?: return@withContext Result.success()
        val db = LifeTrackDatabase.create(applicationContext)
        try {
            val api = LifeTrackApi(BuildConfig.API_BASE_URL) { sessions.read()?.first }
            TripSyncRepository(db, api).reconcile()
            Result.success()
        } catch (e: Exception) {
            if (e.isUnauthorized()) Result.success() else Result.retry()
        } finally {
            db.close()
        }
    }
}
