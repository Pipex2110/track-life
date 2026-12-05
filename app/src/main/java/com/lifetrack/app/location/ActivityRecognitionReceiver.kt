package com.lifetrack.app.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity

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
        ActivityCache.activities = activities

        // Explicit in-process signal to the already-running foreground service; this avoids
        // attempting to start a background service from a broadcast receiver.
        context.sendBroadcast(
            Intent(TrackingService.ACTION_ACTIVITY_HINT)
                .setPackage(context.packageName)
                .putExtra(TrackingService.EXTRA_ACTIVITY_TRANSITION, hasTransitionResult)
        )
    }
}

object ActivityCache { @Volatile var activities: List<DetectedActivity> = emptyList() }
