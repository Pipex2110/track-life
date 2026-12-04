package com.lifetrack.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object SosAcknowledgementScheduler {
    fun enqueue(context: Context, eventId: Long, recipientAccountId: String) {
        val request = OneTimeWorkRequestBuilder<SosAcknowledgementWorker>()
            .setInputData(workDataOf(
                SosAcknowledgementWorker.KEY_EVENT_ID to eventId,
                SosAcknowledgementWorker.KEY_RECIPIENT_ACCOUNT_ID to recipientAccountId
            ))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "lifetrack_sos_ack_$eventId", ExistingWorkPolicy.KEEP, request
        )
    }
}
