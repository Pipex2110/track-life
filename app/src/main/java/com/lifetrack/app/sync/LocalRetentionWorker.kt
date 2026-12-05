package com.lifetrack.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifetrack.app.data.AccountDatabaseProvider
import com.lifetrack.app.data.LocalRetentionMaintenance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs privacy maintenance for every existing store, including signed-out legacy data and
 * inactive accounts. No database is created merely because a user is signed out.
 */
class LocalRetentionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val cutoff = System.currentTimeMillis() - 90L * LocalRetentionMaintenance.DAY_MS
            AccountDatabaseProvider.existingDatabases(applicationContext).forEach { db ->
                LocalRetentionMaintenance.run(db)
                db.alertDao().deleteHistoryBefore(cutoff)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
