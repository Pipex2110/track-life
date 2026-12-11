package com.lifetrack.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.pm.PackageManager
import android.os.Build
import android.os.BatteryManager
import android.os.PowerManager
import android.os.IBinder
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.room.withTransaction
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityRecognitionClient
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.lifetrack.app.MainActivity
import com.lifetrack.app.BuildConfig
import com.lifetrack.app.account.AccessTokenClaims
import com.lifetrack.app.account.LifeTrackApi
import com.lifetrack.app.account.SessionStore
import com.lifetrack.app.account.isUnauthorized
import com.lifetrack.app.account.sharingPreferenceKey
import com.lifetrack.app.data.AccountDatabaseProvider
import com.lifetrack.app.data.ActivityStateStore
import com.lifetrack.app.data.LifeTrackDatabase
import com.lifetrack.app.data.LocationSample
import com.lifetrack.app.data.AlertHistoryEntity
import com.lifetrack.app.data.AlertRuleEntity
import com.lifetrack.app.domain.AlertRule
import com.lifetrack.app.domain.AlertEvaluator
import com.lifetrack.app.data.TripEntity
import com.lifetrack.app.data.LocalRetentionMaintenance
import com.lifetrack.app.domain.ActivityClassifier
import com.lifetrack.app.domain.AdaptiveLocationPolicy
import com.lifetrack.app.domain.ActivityState
import com.lifetrack.app.domain.TripRecorder
import com.lifetrack.app.data.SyncOperationFactory
import com.lifetrack.app.sync.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var locationClient: FusedLocationProviderClient
    private lateinit var activityClient: ActivityRecognitionClient
    private lateinit var db: LifeTrackDatabase
    private lateinit var stateStore: ActivityStateStore
    private lateinit var sessionStore: SessionStore
    private lateinit var api: LifeTrackApi
    private var databaseAccountId: String? = null
    @Volatile private var activeAccountId: String? = null
    @Volatile private var trackingScopeId: String? = null
    @Volatile private var activeAccessToken: String? = null
    private var lastServerPublishAt = 0L
    private val classifier = ActivityClassifier()
    private val tripRecorder = TripRecorder()
    private val locationPolicy = AdaptiveLocationPolicy()
    private val persistMutex = Mutex()
    private var lastPersistedLocationTime = 0L
    private var lastCleanupAt = 0L
    private var lastAlertSample: LocationSample? = null
    private var lastSavedActivityState: ActivityState? = null
    private var lastNotificationState: ActivityState? = null
    private var cachedAlertRules: List<AlertRuleEntity> = emptyList()
    private var lastAlertRulesRefreshAt = 0L
    private val lastAlertTriggeredAt = mutableMapOf<Long, Long>()
    private var cachedBatteryPercent: Int? = null
    private var lastBatteryReadAt = 0L
    private var appliedLocationProfile: AdaptiveLocationPolicy.Profile? = null
    @Volatile private var transitionApiAvailable = false
    private var initialActivitySampleReceived = false
    private var latestActivities: List<DetectedActivity> = emptyList()
    private val powerStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (started && intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                requestLocationProfile(locationPolicy.profile(isPowerSaveEnabled()))
            }
        }
    }
    private val activityHintReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (intent?.action == ACTION_ACTIVITY_HINT && started) {
                if (!intent.getBooleanExtra(EXTRA_ACTIVITY_TRANSITION, false)) {
                    initialActivitySampleReceived = true
                    if (transitionApiAvailable) {
                        // One initial sampling result seeds the current mode; afterwards the
                        // edge-triggered Transition API owns activity detection.
                        removeActivityUpdatesSafely()
                    }
                }
                applyActivityProfile()
            }
        }
    }
    private var started = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val locations = result.locations.ifEmpty { listOfNotNull(result.lastLocation) }
            if (locations.isEmpty()) return
            latestActivities = trackingScopeId?.let(ActivityCache::forScope).orEmpty()
            scope.launch {
                persistMutex.withLock {
                    // A long-running foreground service must never continue recording or
                    // publishing after logout or an account switch on this device.
                    if (!isCurrentAccount()) {
                        stopTracking()
                        return@launch
                    }
                    for (location in locations.sortedBy { it.time }) {
                        if (!isUsableLocation(location)) continue
                        if (location.time <= lastPersistedLocationTime) continue
                        val state = classifier.classify(latestActivities, location)
                        // GPS speed is a secondary motion signal when Activity Recognition is
                        // unavailable or delayed. Never infer stationary from a single slow fix.
                        if (latestActivities.none { it.confidence >= 60 && it.type in setOf(DetectedActivity.STILL, DetectedActivity.ON_FOOT, DetectedActivity.WALKING, DetectedActivity.RUNNING, DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE) } && location.hasSpeed()) {
                            val speed = location.speed
                            val hint = when {
                                speed >= 3.5f -> AdaptiveLocationPolicy.Hint.VEHICLE
                                speed >= 0.8f -> AdaptiveLocationPolicy.Hint.WALKING
                                else -> AdaptiveLocationPolicy.Hint.UNKNOWN
                            }
                            if (locationPolicy.observe(hint, 80)) {
                                requestLocationProfile(locationPolicy.profile(isPowerSaveEnabled()))
                            }
                        }
                        persistLocation(location, state)
                        lastPersistedLocationTime = location.time
                        if (lastNotificationState != state) {
                            updateNotification(state)
                            lastNotificationState = state
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationClient = LocationServices.getFusedLocationProviderClient(this)
        activityClient = ActivityRecognition.getClient(this)
        sessionStore = SessionStore(this)
        val initialSession = sessionStore.read()
        val initialAccountId = initialSession?.first?.let { AccessTokenClaims.userId(it) }
            ?.takeIf { it.isNotBlank() }
        databaseAccountId = initialAccountId
        if (initialAccountId != null) {
            db = AccountDatabaseProvider.forAccount(this, initialAccountId)
        }
        val localScopeId = when {
            initialSession == null -> AccountDatabaseProvider.GUEST_SCOPE_ID
            initialAccountId != null -> initialAccountId
            else -> "unidentified-session"
        }
        trackingScopeId = localScopeId
        latestActivities = ActivityCache.forScope(localScopeId)
        stateStore = ActivityStateStore(this, localScopeId)
        api = LifeTrackApi(BuildConfig.API_BASE_URL) { activeAccessToken }
        createChannel()
        ContextCompat.registerReceiver(this, activityHintReceiver, IntentFilter(ACTION_ACTIVITY_HINT), ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, powerStateReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val alerts = NotificationChannel(ALERT_CHANNEL_ID, "Alertas de conducción", NotificationManager.IMPORTANCE_HIGH)
            getSystemService(NotificationManager::class.java).createNotificationChannel(alerts)
        }
        scope.launch {
            if (::db.isInitialized && db.alertDao().enabledRules().isEmpty()) {
                db.alertDao().saveRule(AlertRuleEntity(1, "Velocidad alta", "SPEED", speedKmh = 90.0))
                db.alertDao().saveRule(AlertRuleEntity(2, "Batería baja", "LOW_BATTERY", batteryPercent = 20))
            }
        }
        SyncScheduler.schedulePeriodic(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            scope.launch { stopTracking() }
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(ActivityState.ON_FOOT))
        scope.launch {
            startTracking()
        }
        return START_STICKY
    }

    private suspend fun startTracking() {
        if (started) return
        val session = sessionStore.read()
        val accountId = session?.let { AccessTokenClaims.userId(it.first) }
        if (session == null || accountId.isNullOrBlank() || accountId != databaseAccountId || !::db.isInitialized) {
            stateStore.setTracking(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        activeAccountId = accountId
        activeAccessToken = session.first
        if (!hasLocationPermission()) {
            // START_STICKY may restart the service after Android revokes a permission.
            // Do not leave a foreground notification claiming tracking is active.
            stateStore.setTracking(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val restoredActivity = stateStore.load()
        classifier.restore(restoredActivity)
        lastSavedActivityState = restoredActivity
        lastNotificationState = restoredActivity
        tripRecorder.restore(db.tripDao().activeTrip())
        lastPersistedLocationTime = db.locationDao().latestSampleTimestamp() ?: 0L
        lastAlertSample = db.locationDao().latestSample()
        stateStore.setTracking(true)

        try {
            requestLocationProfile(locationPolicy.profile(isPowerSaveEnabled()))
        } catch (_: SecurityException) {
            stateStore.setTracking(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        requestActivitySignals()
        started = true
        applyActivityProfile()
    }

    private fun requestActivitySignals() {
        if (Build.VERSION.SDK_INT >= 29 && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED) return
        val transitions = listOf(
            DetectedActivity.STILL,
            DetectedActivity.ON_FOOT,
            DetectedActivity.IN_VEHICLE,
            DetectedActivity.ON_BICYCLE
        ).flatMap { type ->
            listOf(
                ActivityTransition.Builder().setActivityType(type)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER).build(),
                ActivityTransition.Builder().setActivityType(type)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT).build()
            )
        }
        runCatching {
            activityClient.requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), pendingIntent())
                .addOnSuccessListener {
                    transitionApiAvailable = true
                    if (initialActivitySampleReceived) removeActivityUpdatesSafely()
                }
                .addOnFailureListener {
                    transitionApiAvailable = false
                }
            // A single low-frequency sample seeds the initial mode (for example, app starts
            // while already driving). It is removed after the first sample if transitions work.
            activityClient.requestActivityUpdates(60_000L, pendingIntent())
        }
    }

    private fun applyActivityProfile() {
        val top = trackingScopeId?.let(ActivityCache::forScope)?.firstOrNull() ?: return
        val hint = when (top.type) {
            DetectedActivity.STILL -> AdaptiveLocationPolicy.Hint.STILL
            DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE -> AdaptiveLocationPolicy.Hint.VEHICLE
            DetectedActivity.ON_FOOT, DetectedActivity.WALKING, DetectedActivity.RUNNING -> AdaptiveLocationPolicy.Hint.WALKING
            else -> AdaptiveLocationPolicy.Hint.UNKNOWN
        }
        val changed = locationPolicy.observe(hint, top.confidence)
        if (changed) requestLocationProfile(locationPolicy.profile(isPowerSaveEnabled()))
    }

    private fun requestLocationProfile(profile: AdaptiveLocationPolicy.Profile) {
        if (appliedLocationProfile == profile) return
        val priority = when (profile.priority) {
            AdaptiveLocationPolicy.Priority.LOW_POWER -> Priority.PRIORITY_LOW_POWER
            AdaptiveLocationPolicy.Priority.BALANCED -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
            AdaptiveLocationPolicy.Priority.HIGH_ACCURACY -> Priority.PRIORITY_HIGH_ACCURACY
        }
        val builder = LocationRequest.Builder(priority, profile.intervalMs)
            .setMinUpdateIntervalMillis(profile.minIntervalMs)
            .setMinUpdateDistanceMeters(profile.minDistanceMeters)
            .setWaitForAccurateLocation(false)
        if (profile.maxDelayMs > 0L) builder.setMaxUpdateDelayMillis(profile.maxDelayMs)
        val request = builder.build()
        try {
            locationClient.removeLocationUpdates(locationCallback)
            appliedLocationProfile = profile
            locationClient.requestLocationUpdates(request, locationCallback, mainLooper)
                .addOnSuccessListener { appliedLocationProfile = profile }
                .addOnFailureListener {
                    // Keep tracking alive with a moderate profile if a vendor/provider rejects
                    // any adaptive profile. Never fall back to permanent high-accuracy polling.
                    appliedLocationProfile = null
                    val fallback = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 120_000L)
                        .setMinUpdateIntervalMillis(60_000L)
                        .setMinUpdateDistanceMeters(50f)
                        .build()
                    runCatching {
                        locationClient.requestLocationUpdates(fallback, locationCallback, mainLooper)
                            .addOnSuccessListener { appliedLocationProfile = AdaptiveLocationPolicy.Profile(AdaptiveLocationPolicy.Mode.WALKING, 120_000L, 60_000L, 50f, 0L, AdaptiveLocationPolicy.Priority.BALANCED) }
                            .addOnFailureListener { scope.launch { stopTracking() } }
                    }.onFailure { scope.launch { stopTracking() } }
                }
        } catch (error: SecurityException) {
            appliedLocationProfile = null
            if (started) scope.launch { stopTracking() } else throw error
        }
    }

    /** Updates the request token only while the service remains bound to its original account. */
    private fun isCurrentAccount(): Boolean {
        val expectedAccountId = activeAccountId ?: return false
        val current = sessionStore.read() ?: return false
        if (AccessTokenClaims.userId(current.first) != expectedAccountId) return false
        activeAccessToken = current.first
        return true
    }

    private fun isPowerSaveEnabled(): Boolean =
        (getSystemService(POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true

    private fun isUsableLocation(location: android.location.Location): Boolean {
        if (!location.latitude.isFinite() || !location.longitude.isFinite()) return false
        if (location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0) return false
        val ageMs = System.currentTimeMillis() - location.time
        if (location.time <= 0L || ageMs !in -2 * 60_000L..10 * 60_000L) return false
        return !location.hasAccuracy() || location.accuracy <= 150f
    }

    private suspend fun persistLocation(location: android.location.Location, state: ActivityState) {
        if (!isCurrentAccount()) {
            stopTracking()
            return
        }
        val decision = tripRecorder.process(location, state)
        when (decision) {
            TripRecorder.Decision.None -> insertSample(location, state, null)
            is TripRecorder.Decision.Start -> {
                val id = db.tripDao().insert(decision.trip)
                tripRecorder.assignActiveTripId(id)
                stateStore.saveActiveTripId(id)
                insertSample(location, state, id)
            }
            is TripRecorder.Decision.Update -> {
                db.tripDao().update(decision.trip)
                insertSample(location, state, decision.trip.id)
            }
            is TripRecorder.Decision.Finish -> {
                val accountId = activeAccountId
                val completedTrip = decision.trip.copy(
                    clientTripId = decision.trip.clientTripId ?: "android-trip-${decision.trip.id}",
                    syncStatus = if (accountId == null) TripEntity.SYNC_LOCAL_ONLY else TripEntity.SYNC_PENDING
                )
                // Commit trip + its outbox item atomically when an authenticated owner exists.
                // Without a session, keep the trip local instead of creating an unowned upload.
                db.withTransaction {
                    db.tripDao().update(completedTrip)
                    if (accountId != null) {
                        db.syncOperationDao().enqueue(
                            SyncOperationFactory.completedTrip(completedTrip, accountId = accountId)
                        )
                    }
                }
                SyncScheduler.enqueueNow(this)
                insertSample(location, state, decision.trip.id)
                enqueueRouteBatches(decision.trip.copy(
                    clientTripId = decision.trip.clientTripId ?: "android-trip-${decision.trip.id}",
                    syncStatus = TripEntity.SYNC_PENDING
                ))
                stateStore.clearActiveTripId()
            }
        }
        if (lastSavedActivityState != state) {
            stateStore.save(state)
            lastSavedActivityState = state
        }
        evaluateAndNotifyAlerts(location)
        publishLocationIfEnabled(location, state)
        val now = System.currentTimeMillis()
        if (now - lastCleanupAt >= CLEANUP_INTERVAL_MS) {
            cleanupOldData()
            lastCleanupAt = now
        }
    }

    private suspend fun enqueueRouteBatches(trip: TripEntity) {
        val accountId = activeAccountId
            ?: return // Keep route points local until an explicit account-bound sync can be created.
        val samples = db.locationDao().samplesForTrip(trip.id)
        if (samples.isEmpty()) return
        // Todos los lotes en una sola transacción: o se encolan completos o ninguno.
        db.withTransaction {
            SyncOperationFactory.routeBatches(trip, samples, accountId = accountId).forEach { db.syncOperationDao().enqueue(it) }
        }
        SyncScheduler.enqueueNow(this)
    }

    private suspend fun publishLocationIfEnabled(location: android.location.Location, state: ActivityState) {
        if (!isCurrentAccount()) {
            stopTracking()
            return
        }
        val accountId = activeAccountId ?: return
        val sharingEnabled = getSharedPreferences("lifetrack_sharing", MODE_PRIVATE)
            .getBoolean(sharingPreferenceKey(accountId), false)
        if (!sharingEnabled || System.currentTimeMillis() - lastServerPublishAt < 30_000L) return
        val batteryPct = currentBatteryPercent()
        val speedKmh = if (location.hasSpeed()) location.speed * 3.6 else 0.0
        val publish = suspend {
            api.publishLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracy = location.accuracy,
                speedKmh = speedKmh,
                activity = state.label,
                battery = batteryPct
            )
        }
        try {
            publish()
            lastServerPublishAt = System.currentTimeMillis()
        } catch (firstError: Exception) {
            var delivered = false
            // Rotate only the refresh token from this service's original account.
            // A concurrent login must never be overwritten by this late response.
            if (firstError.isUnauthorized() && isCurrentAccount()) {
                val current = sessionStore.read()
                if (current != null && current.second.isNotBlank()) {
                    try {
                        val refreshed = api.refresh(current.second)
                        val nextAccess = refreshed.getString("access_token")
                        val nextRefresh = refreshed.getString("refresh_token")
                        if (AccessTokenClaims.userId(nextAccess) == activeAccountId &&
                            sessionStore.saveIfCurrent(current.first, current.second, nextAccess, nextRefresh)
                        ) {
                            activeAccessToken = nextAccess
                            if (isCurrentAccount()) {
                                publish()
                                lastServerPublishAt = System.currentTimeMillis()
                                delivered = true
                            }
                        }
                    } catch (refreshError: Exception) {
                        if (refreshError.isUnauthorized()) {
                            sessionStore.clearIfCurrent(current.first, current.second)
                        }
                    }
                }
            }
            if (!delivered && isCurrentAccount()) {
                // Persist only under the account that started this foreground service.
                val accountId = activeAccountId
                if (!accountId.isNullOrBlank()) {
                    db.syncOperationDao().enqueue(
                        SyncOperationFactory.locationSample(
                            latitude = location.latitude,
                            longitude = location.longitude,
                            accuracyMeters = location.accuracy,
                            speedKmh = speedKmh,
                            activity = state.label,
                            batteryPct = batteryPct,
                            recordedAtMs = location.time,
                            accountId = accountId
                        )
                    )
                    SyncScheduler.enqueueNow(this)
                }
            }
        }
    }

    private fun currentBatteryPercent(): Int? {
        val now = System.currentTimeMillis()
        if (now - lastBatteryReadAt < BATTERY_CACHE_MS) return cachedBatteryPercent
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        cachedBatteryPercent = if (level >= 0 && scale > 0) (level * 100 / scale) else null
        lastBatteryReadAt = now
        return cachedBatteryPercent
    }

    private suspend fun evaluateAndNotifyAlerts(location: android.location.Location) {
        val batteryPercent = currentBatteryPercent()
        val current = LocationSample(
            timestamp = location.time, latitude = location.latitude, longitude = location.longitude,
            accuracyMeters = location.accuracy, speedMps = if (location.hasSpeed()) location.speed else 0f,
            activity = "TRACKING"
        )
        val previous = lastAlertSample
        val now = System.currentTimeMillis()
        if (now - lastAlertRulesRefreshAt >= ALERT_RULE_CACHE_MS) {
            cachedAlertRules = db.alertDao().enabledRules()
            lastAlertRulesRefreshAt = now
        }
        for (stored in cachedAlertRules) {
            val type = runCatching { AlertRule.Type.valueOf(stored.type) }.getOrNull() ?: continue
            val rule = AlertRule(stored.id, stored.name, stored.enabled, type, stored.latitude, stored.longitude,
                stored.radiusMeters, stored.speedKmh)
            val triggered = if (type == AlertRule.Type.LOW_BATTERY) {
                if (batteryPercent != null && batteryPercent <= stored.batteryPercent)
                    com.lifetrack.app.domain.TriggeredAlert(stored.id, stored.name, type, location.time, "Batería baja: $batteryPercent%") else null
            } else AlertEvaluator.evaluate(rule, previous, current, batteryPercent)
            if (triggered != null) {
                val cooldownStart = location.time - ALERT_COOLDOWN_MS
                val lastTriggered = lastAlertTriggeredAt[stored.id] ?: run {
                    db.alertDao().latestForRule(stored.id, cooldownStart)?.createdAt ?: 0L
                }
                lastAlertTriggeredAt[stored.id] = lastTriggered
                if (lastTriggered >= cooldownStart) continue
                val historyId = db.alertDao().insertHistory(AlertHistoryEntity(
                    ruleId = stored.id, title = stored.name, message = triggered.message,
                    type = stored.type, createdAt = location.time
                ))
                val notified = showAlertNotification(historyId.toInt(), triggered.message)
                db.alertDao().setNotified(historyId, notified)
                lastAlertTriggeredAt[stored.id] = location.time
            }
        }
        lastAlertSample = current
    }

    private fun showAlertNotification(id: Int, message: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Life Track · Alerta")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        return runCatching { NotificationManagerCompat.from(this).notify(id, notification); true }.getOrDefault(false)
    }

    private suspend fun insertSample(location: android.location.Location, state: ActivityState, tripId: Long?) {
        db.locationDao().insert(
            LocationSample(
                timestamp = location.time,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = location.accuracy,
                speedMps = if (location.hasSpeed()) location.speed else 0f,
                activity = state.name,
                tripId = tripId
            )
        )
    }

    private suspend fun cleanupOldData() {
        // Same policy is also scheduled by WorkManager, so cleanup does not depend on tracking.
        LocalRetentionMaintenance.run(db)
        db.alertDao().deleteHistoryBefore(
            System.currentTimeMillis() - 90L * LocalRetentionMaintenance.DAY_MS
        )
    }

    private fun hasLocationPermission(): Boolean =
        ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun hasActivityRecognitionPermission(): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /** Permission may be revoked while the foreground service is alive. */
    @SuppressLint("MissingPermission") // Guarded by hasActivityRecognitionPermission(); permission can still be revoked between check and Play Services call.
    private fun removeActivityUpdatesSafely() {
        if (!hasActivityRecognitionPermission() || !::activityClient.isInitialized) return
        runCatching { activityClient.removeActivityUpdates(pendingIntent()) }
    }

    /**
     * Removes transition callbacks only while the runtime permission is available.
     *
     * Android may revoke Activity Recognition permission while this foreground
     * service is running, so the Play Services call is also guarded against the
     * resulting SecurityException.
     */
    @SuppressLint("MissingPermission")
    private fun removeActivityTransitionUpdatesSafely() {
        if (!::activityClient.isInitialized || !hasActivityRecognitionPermission()) return
        try {
            activityClient.removeActivityTransitionUpdates(pendingIntent())
        } catch (_: SecurityException) {
            // Permission can be revoked between the check and the asynchronous API call.
            transitionApiAvailable = false
        }
    }

    private suspend fun stopTracking() {
        locationClient.removeLocationUpdates(locationCallback)
        removeActivityUpdatesSafely()
        removeActivityTransitionUpdatesSafely()
        transitionApiAvailable = false
        initialActivitySampleReceived = false
        started = false
        activeAccountId = null
        activeAccessToken = null
        appliedLocationProfile = null
        trackingScopeId?.let(ActivityCache::clear)
        stateStore.setTracking(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(state: ActivityState): Notification = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_menu_mylocation)
        .setContentTitle("Life Track")
        .setContentText("Seguimiento activo · ${state.emoji} ${state.label}")
        .setOngoing(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setContentIntent(PendingIntent.getActivity(this, 100, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Detener", PendingIntent.getService(this, 101, Intent(this, TrackingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        .build()

    private fun updateNotification(state: ActivityState) {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, notification(state))
    }

    private fun createChannel() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Life Track · Seguimiento", NotificationManager.IMPORTANCE_LOW))
    }

    private fun pendingIntent(): PendingIntent {
        val intent = Intent(this, ActivityRecognitionReceiver::class.java)
        return PendingIntent.getBroadcast(this, 9001, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        locationClient.removeLocationUpdates(locationCallback)
        if (::activityClient.isInitialized) {
            removeActivityUpdatesSafely()
            removeActivityTransitionUpdatesSafely()
            transitionApiAvailable = false
            initialActivitySampleReceived = false
        }
        runCatching { unregisterReceiver(activityHintReceiver) }
        runCatching { unregisterReceiver(powerStateReceiver) }
        started = false
        activeAccountId = null
        activeAccessToken = null
        // Explicit stop and startup-failure paths persist tracking=false before stopSelf().
        // onDestroy is a non-suspending lifecycle callback and must not invoke DataStore directly.
        trackingScopeId?.let(ActivityCache::clear)
        trackingScopeId = null
        scope.cancel()
        // AccountDatabaseProvider owns Room instances for the process lifetime; closing here
        // could invalidate an Activity or worker still using this account's database.
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.lifetrack.app.STOP"
        const val ACTION_ACTIVITY_HINT = "com.lifetrack.app.ACTIVITY_HINT"
        const val EXTRA_ACTIVITY_TRANSITION = "activity_transition"
        private const val CHANNEL_ID = "lifetrack_tracking"
        private const val ALERT_CHANNEL_ID = "lifetrack_alerts"
        private const val NOTIFICATION_ID = 410
        private const val CLEANUP_INTERVAL_MS = 6L * 60L * 60L * 1000L
        private const val ALERT_RULE_CACHE_MS = 60_000L
        private const val ALERT_COOLDOWN_MS = 15L * 60L * 1000L
        private const val BATTERY_CACHE_MS = 60_000L
    }
}
