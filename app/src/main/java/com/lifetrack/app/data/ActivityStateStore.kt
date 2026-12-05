package com.lifetrack.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifetrack.app.domain.ActivityState
import kotlinx.coroutines.flow.first
import java.security.MessageDigest

private val Context.dataStore by preferencesDataStore("lifetrack_state")

/**
 * Activity/active-trip state is namespaced by account. Null accountId deliberately addresses
 * only the old legacy keys so unowned state is preserved but never read by signed-in users.
 */
class ActivityStateStore(private val context: Context, accountId: String? = null) {
    private val prefix = accountId?.let { "account_${namespaceHash(it)}_" }.orEmpty()
    private fun key(name: String) = prefix + name

    private val activityKey = stringPreferencesKey(key("last_activity"))
    private val trackingKey = booleanPreferencesKey(key("tracking_enabled"))
    private val activeTripKey = longPreferencesKey(key("active_trip_id"))

    suspend fun save(state: ActivityState) { context.dataStore.edit { it[activityKey] = state.name } }

    suspend fun load(): ActivityState = runCatching {
        ActivityState.valueOf(context.dataStore.data.first()[activityKey] ?: ActivityState.ON_FOOT.name)
    }.getOrDefault(ActivityState.ON_FOOT)

    suspend fun setTracking(enabled: Boolean) { context.dataStore.edit { it[trackingKey] = enabled } }

    suspend fun isTracking(): Boolean = context.dataStore.data.first()[trackingKey] ?: false

    suspend fun saveActiveTripId(id: Long) { context.dataStore.edit { it[activeTripKey] = id } }

    suspend fun activeTripId(): Long? = context.dataStore.data.first()[activeTripKey]

    suspend fun clearActiveTripId() { context.dataStore.edit { it.remove(activeTripKey) } }

    private fun namespaceHash(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
}
