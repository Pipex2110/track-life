package com.lifetrack.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface SyncOperationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(operation: SyncOperationEntity): Long

    @Query("SELECT * FROM sync_operations WHERE status = 'PENDING' AND accountId = :accountId ORDER BY CASE type WHEN 'sos' THEN 0 WHEN 'trip_summary' THEN 1 WHEN 'route_points' THEN 2 ELSE 3 END ASC, createdAt ASC LIMIT :limit")
    suspend fun pending(accountId: String?, limit: Int = 50): List<SyncOperationEntity>

    @Query("DELETE FROM sync_operations WHERE operationId IN (:operationIds)")
    suspend fun deleteAccepted(operationIds: List<String>)

    /** All GPS-bearing outbox rows, including FAILED rows, for privacy cleanup. */
    @Query("SELECT * FROM sync_operations WHERE type IN ('location', 'route_points', 'trip_summary')")
    suspend fun gpsOperations(): List<SyncOperationEntity>

    @Query("UPDATE sync_operations SET payloadJson = :payloadJson WHERE operationId = :operationId")
    suspend fun updatePayload(operationId: String, payloadJson: String)

    @Query("DELETE FROM sync_operations WHERE operationId IN (:operationIds)")
    suspend fun deleteOperations(operationIds: List<String>)

    @Query("UPDATE sync_operations SET attempts = attempts + 1, lastError = :error WHERE operationId = :operationId")
    suspend fun recordFailure(operationId: String, error: String)

    @Query("UPDATE sync_operations SET status = 'FAILED', attempts = attempts + 1, lastError = :error WHERE operationId = :operationId")
    suspend fun markFailed(operationId: String, error: String)

    @Query("SELECT COUNT(*) FROM sync_operations WHERE status = 'PENDING' AND accountId = :accountId")
    suspend fun pendingCount(accountId: String?): Int

    @Query("SELECT * FROM sync_operations WHERE status = 'FAILED' AND accountId = :accountId ORDER BY createdAt ASC LIMIT :limit")
    suspend fun failed(accountId: String?, limit: Int = 50): List<SyncOperationEntity>

    @Query("UPDATE sync_operations SET status = 'PENDING', attempts = 0, lastError = NULL WHERE operationId = :operationId AND accountId = :accountId")
    suspend fun retryFailed(operationId: String, accountId: String?)

    @Query("UPDATE sync_operations SET status = 'PENDING', attempts = 0, lastError = NULL WHERE status = 'FAILED' AND accountId = :accountId")
    suspend fun retryAllFailed(accountId: String?)

    @Query("SELECT COUNT(*) FROM sync_operations WHERE status = 'FAILED' AND accountId = :accountId")
    suspend fun failedCount(accountId: String?): Int

    /** Descarta solo las operaciones que el servidor rechazó definitivamente. */
    @Query("DELETE FROM sync_operations WHERE status = 'FAILED' AND accountId = :accountId")
    suspend fun deleteFailed(accountId: String?)

    /** Deletes only one account's operations after that account is successfully deleted. */
    @Query("DELETE FROM sync_operations WHERE accountId = :accountId")
    suspend fun deleteAccountOperations(accountId: String)

    /** Explicit full-queue cleanup for privacy maintenance and destructive local reset flows. */
    @Query("DELETE FROM sync_operations")
    suspend fun deleteAll()
}
