package com.lifetrack.app.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.lifetrack.app.account.AccessTokenClaims
import com.lifetrack.app.account.SessionStore
import com.lifetrack.app.data.AccountDatabaseProvider

class ActivityRecognitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hasTransitionResult = ActivityTransitionResult.hasResult(intent)
        val transitionEvents = if (hasTransitionResult) {
            ActivityTransitionResult.extractResult(intent)?.transitionEvents.orEmpty()
        } else emptyList()
        val enterEvent = transitionEvents.lastOrNull {
            it.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER
        }
        val transitionHint = enterEvent?.let {
            val type = when (it.activityType) {
                DetectedActivity.STILL -> DetectedActivity.STILL
                DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE -> DetectedActivity.IN_VEHICLE
                DetectedActivity.ON_FOOT, DetectedActivity.WALKING, DetectedActivity.RUNNING -> DetectedActivity.WALKING
                else -> DetectedActivity.UNKNOWN
            }
            if (type == DetectedActivity.UNKNOWN) null else DetectedActivity(type, 100)
        }
        // An EXIT without a matching ENTER invalidates the old activity hint. Keeping a stale
        // IN_VEHICLE cache would prevent GPS fallback from ever recognizing that the trip ended.
        val activities = if (hasTransitionResult) {
            listOf(transitionHint ?: DetectedActivity(DetectedActivity.UNKNOWN, 0))
        } else {
            if (!ActivityRecognitionResult.hasResult(intent)) return
            val result = ActivityRecognitionResult.extractResult(intent) ?: return
            result.probableActivities.sortedByDescending { it.confidence }
        }
        val session = SessionStore(context).read()
        val scopeId = when {
            session == null -> AccountDatabaseProvider.GUEST_SCOPE_ID
            else -> AccessTokenClaims.userId(session.first)?.takeIf { it.isNotBlank() } ?: return
        }
        ActivityCache.update(scopeId, activities)

        // Explicit in-process signal to the already-running foreground service; this avoids
        // attempting to start a background service from a broadcast receiver.
        context.sendBroadcast(
            Intent(TrackingService.ACTION_ACTIVITY_HINT)
                .setPackage(context.packageName)
                .putExtra(TrackingService.EXTRA_ACTIVITY_TRANSITION, hasTransitionResult)
        )
    }
}

object ActivityCache {
    private data class Snapshot(val scopeId: String, val activities: List<DetectedActivity>)

    @Volatile private var snapshot: Snapshot? = null

    fun update(scopeId: String, activities: List<DetectedActivity>) {
        if (scopeId.isBlank()) return
        snapshot = Snapshot(scopeId, activities.toList())
    }

    fun forScope(scopeId: String): List<DetectedActivity> =
        snapshot?.takeIf { it.scopeId == scopeId }?.activities.orEmpty()

    fun clear(scopeId: String) {
        if (snapshot?.scopeId == scopeId) snapshot = null
    }
}
