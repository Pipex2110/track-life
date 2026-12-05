package com.lifetrack.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AlertDao {
    @Query("SELECT * FROM alert_rules ORDER BY id") fun observeRules(): Flow<List<AlertRuleEntity>>
    @Query("SELECT * FROM alert_rules WHERE enabled = 1") suspend fun enabledRules(): List<AlertRuleEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveRule(rule: AlertRuleEntity)
    @Query("UPDATE alert_rules SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id") suspend fun setEnabled(id: Long, enabled: Boolean, updatedAt: Long)
    @Query("UPDATE alert_rules SET speedKmh = :value, updatedAt = :updatedAt WHERE id = :id") suspend fun setSpeedThreshold(id: Long, value: Double, updatedAt: Long)
    @Query("UPDATE alert_rules SET batteryPercent = :value, updatedAt = :updatedAt WHERE id = :id") suspend fun setBatteryThreshold(id: Long, value: Int, updatedAt: Long)
    @Query("DELETE FROM alert_rules WHERE id = :id") suspend fun deleteRule(id: Long)
    @Insert suspend fun insertHistory(alert: AlertHistoryEntity): Long
    @Query("SELECT * FROM alert_history ORDER BY createdAt DESC LIMIT 100") fun observeHistory(): Flow<List<AlertHistoryEntity>>
    @Query("SELECT * FROM alert_history WHERE ruleId = :ruleId AND createdAt >= :since ORDER BY createdAt DESC LIMIT 1") suspend fun latestForRule(ruleId: Long, since: Long): AlertHistoryEntity?
    @Query("UPDATE alert_history SET notified = :notified WHERE id = :id") suspend fun setNotified(id: Long, notified: Boolean)
    @Query("DELETE FROM alert_history WHERE createdAt < :before") suspend fun deleteHistoryBefore(before: Long)
}
