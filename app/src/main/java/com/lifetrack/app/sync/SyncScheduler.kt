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
    // Retained only to cancel work created by releases that used a global identity.
    private const val LEGACY_PERIODIC_WORK = "lifetrack_periodic_outbox_sync"
    private const val PERIODIC_WORK_PREFIX = "lifetrack_periodic_outbox_sync"
    private const val IMMEDIATE_WORK_PREFIX = "lifetrack_immediate_outbox_sync"

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    private fun accountWorkSuffix(accountId: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(accountId.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }

    fun schedulePeriodic(context: Context) {
        val appContext = context.applicationContext
        val workManager = WorkManager.getInstance(appContext)

        // Remove the old global worker. It has no immutable account identity and must
        // never be allowed to select whichever account happens to be signed in later.
        workManager.cancelUniqueWork(LEGACY_PERIODIC_WORK)

        val session = SessionStore(appContext).read()
        val accountId = session?.first
            ?.let { AccessTokenClaims.userId(it) }
            ?.takeIf { it.isNotBlank() }

        if (accountId != null) {
            val request = PeriodicWorkRequestBuilder<OutboxSyncWorker>(15, TimeUnit.MINUTES)
                .setInputData(workDataOf(OUTBOX_INPUT_ACCOUNT_ID to accountId))
                .addTag(PERIODIC_WORK_PREFIX)
                .setConstraints(constraints())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            workManager.enqueueUniquePeriodicWork(
                "${PERIODIC_WORK_PREFIX}_${accountWorkSuffix(accountId)}",
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        // Local GPS retention is maintenance, not account synchronization. It must
        // remain available while signed out and inspect only already-existing stores.
        val retentionRequest = PeriodicWorkRequestBuilder<LocalRetentionWorker>(24, TimeUnit.HOURS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            "lifetrack_local_retention",
            ExistingPeriodicWorkPolicy.KEEP,
            retentionRequest
        )
    }

    fun enqueueNow(context: Context) {
        val appContext = context.applicationContext
        val session = SessionStore(appContext).read() ?: return
        val accountId = AccessTokenClaims.userId(session.first)?.takeIf { it.isNotBlank() } ?: return
        val accountHash = accountWorkSuffix(accountId)
        val request = OneTimeWorkRequestBuilder<OutboxSyncWorker>()
            .setInputData(workDataOf(OUTBOX_INPUT_ACCOUNT_ID to accountId))
            .setConstraints(constraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "${IMMEDIATE_WORK_PREFIX}_$accountHash", ExistingWorkPolicy.APPEND_OR_REPLACE, request
        )
    }
}
