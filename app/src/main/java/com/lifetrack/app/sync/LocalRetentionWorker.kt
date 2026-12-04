package com.lifetrack.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lifetrack.app.data.LifeTrackDatabase
import com.lifetrack.app.data.LocalRetentionMaintenance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic privacy maintenance. It intentionally requires no login or location permission,
 * and therefore runs while tracking is stopped and when the user is signed out.
 */
class LocalRetentionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val db = LifeTrackDatabase.create(applicationContext)
        try {
            LocalRetentionMaintenance.run(db)
            db.alertDao().deleteHistoryBefore(
                System.currentTimeMillis() - 90L * LocalRetentionMaintenance.DAY_MS
            )
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        } finally {
            db.close()
        }
    }
}
