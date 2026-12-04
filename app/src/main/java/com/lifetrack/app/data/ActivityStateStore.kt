package com.lifetrack.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifetrack.app.domain.ActivityState
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore("lifetrack_state")

class ActivityStateStore(private val context: Context) {
    private val activityKey = stringPreferencesKey("last_activity")
    private val trackingKey = booleanPreferencesKey("tracking_enabled")
    private val activeTripKey = longPreferencesKey("active_trip_id")

    suspend fun save(state: ActivityState) { context.dataStore.edit { it[activityKey] = state.name } }

    suspend fun load(): ActivityState = runCatching {
        ActivityState.valueOf(context.dataStore.data.first()[activityKey] ?: ActivityState.ON_FOOT.name)
    }.getOrDefault(ActivityState.ON_FOOT)

    suspend fun setTracking(enabled: Boolean) { context.dataStore.edit { it[trackingKey] = enabled } }

    suspend fun isTracking(): Boolean = context.dataStore.data.first()[trackingKey] ?: false

    suspend fun saveActiveTripId(id: Long) { context.dataStore.edit { it[activeTripKey] = id } }

    suspend fun activeTripId(): Long? = context.dataStore.data.first()[activeTripKey]

    suspend fun clearActiveTripId() { context.dataStore.edit { it.remove(activeTripKey) } }
}
