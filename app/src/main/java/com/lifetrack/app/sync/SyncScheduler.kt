package com.lifetrack.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.lifetrack.app.account.AccessTokenClaims
import com.lifetrack.app.account.SessionStore
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private const val PERIODIC_WORK = "lifetrack_periodic_outbox_sync"
    private const val IMMEDIATE_WORK = "lifetrack_immediate_outbox_sync"

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<OutboxSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP, request
        )

        // Keep local GPS retention independent from tracking and authentication state.
        val retentionRequest = PeriodicWorkRequestBuilder<LocalRetentionWorker>(24, TimeUnit.HOURS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            "lifetrack_local_retention",
            ExistingPeriodicWorkPolicy.KEEP,
            retentionRequest
        )
    }

    fun enqueueNow(context: Context) {
        val appContext = context.applicationContext
        val session = SessionStore(appContext).read() ?: return
        val accountId = AccessTokenClaims.userId(session.first)?.takeIf { it.isNotBlank() } ?: return
        val accountHash = MessageDigest.getInstance("SHA-256")
            .digest(accountId.toByteArray())
            .take(8)
            .joinToString("") { "%02x".format(it) }
        val request = OneTimeWorkRequestBuilder<OutboxSyncWorker>()
            .setInputData(workDataOf(OUTBOX_INPUT_ACCOUNT_ID to accountId))
            .setConstraints(constraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "${IMMEDIATE_WORK}_$accountHash", ExistingWorkPolicy.APPEND_OR_REPLACE, request
        )
    }
}
