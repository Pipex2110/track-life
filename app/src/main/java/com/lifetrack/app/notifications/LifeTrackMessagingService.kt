package com.lifetrack.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.lifetrack.app.MainActivity
import com.lifetrack.app.BuildConfig
import com.lifetrack.app.account.AccountRepository
import com.lifetrack.app.account.AccessTokenClaims
import com.lifetrack.app.account.SessionStore
import com.lifetrack.app.R
import com.lifetrack.app.sync.SosAcknowledgementScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LifeTrackMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (!FirebaseBootstrap.initialize(this)) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { AccountRepository(applicationContext, BuildConfig.API_BASE_URL).registerFcmToken(token) }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.data["title"] ?: message.notification?.title ?: "Alerta Life Track"
        val body = message.data["body"] ?: message.notification?.body ?: "Tienes una nueva alerta familiar."
        val eventId = message.data["event_id"]?.toLongOrNull()
        val displayed = showNotification(title, body, eventId?.toString() ?: System.currentTimeMillis().toString())
        // ACK only when NotificationManager accepted the display request; this is not a read receipt.
        if (displayed && eventId != null) {
            // Bind the receipt to the account that owned the device session when
            // FCM arrived; a later account switch must never ACK as another user.
            val accountId = SessionStore(applicationContext).read()?.first?.let(AccessTokenClaims::userId)
            if (!accountId.isNullOrBlank()) {
                SosAcknowledgementScheduler.enqueue(applicationContext, eventId, accountId)
            }
        }
    }

    private fun showNotification(title: String, body: String, key: String): Boolean {
        val channelId = "lifetrack_sos"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(NotificationChannel(channelId, "Emergencias y seguridad", NotificationManager.IMPORTANCE_HIGH))
        }
        // Do not report an SOS as received if Android is not allowed to display it.
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(channelId)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        return runCatching {
            NotificationManagerCompat.from(this).notify(key.hashCode(), notification)
            true
        }.getOrDefault(false)
    }
}
