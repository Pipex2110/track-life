package com.lifetrack.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "alert_rules")
data class AlertRuleEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val type: String,
    val enabled: Boolean = true,
    val speedKmh: Double = 90.0,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Double = 150.0,
    val batteryPercent: Int = 20,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "alert_history", indices = [Index("createdAt")])
data class AlertHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ruleId: Long,
    val title: String,
    val message: String,
    val type: String,
    val createdAt: Long,
    val notified: Boolean = false
)

@Entity(tableName = "frequent_places", indices = [Index(value = ["latitude", "longitude"], unique = true)])
data class FrequentPlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double = 150.0,
    val visits: Int = 0,
    val lastVisit: Long = 0L,
    val userDefined: Boolean = false
)
