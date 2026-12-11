package com.lifetrack.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index

/** Durable local outbox. Rows survive process death and device restarts. */
@Entity(tableName = "sync_operations", indices = [Index(value = ["status", "createdAt"])])
data class SyncOperationEntity(
    @PrimaryKey val operationId: String,
    val type: String,
    val payloadJson: String,
    val createdAt: Long,
    val attempts: Int = 0,
    val status: String = STATUS_PENDING,
    val lastError: String? = null,
    /** User ID from the authenticated JWT; SOS must never sync under another account. */
    val accountId: String? = null
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_FAILED = "FAILED"
    }
}
