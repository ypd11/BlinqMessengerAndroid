package com.ei.blinqmessenger

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class BlinqFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        getSharedPreferences(BlinqAppState.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(BlinqAppState.KEY_PUSH_TOKEN, token)
            .putBoolean(BlinqAppState.KEY_PUSH_TOKEN_DIRTY, true)
            .apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val prefs = getSharedPreferences(BlinqAppState.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(BlinqAppState.KEY_SHOW_NOTIFICATIONS, true)) return
        if (!prefs.getBoolean(BlinqAppState.KEY_DIRECT_MESSAGE_NOTIFICATIONS, true)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannel()
        val data = message.data
        val peerId = data["peerId"].orEmpty()
        val title = data["title"]
            ?: data["senderName"]
            ?: message.notification?.title
            ?: "Blinq Messenger"
        val body = data["body"]
            ?: message.notification?.body
            ?: "New message"

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (peerId.isNotBlank()) putExtra(MainActivity.EXTRA_OPEN_PEER_ID, peerId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            peerId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, BlinqAppState.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(this).notify((peerId + body).hashCode(), notification)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            BlinqAppState.NOTIFICATION_CHANNEL_ID,
            "Blinq Messenger",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Messages and whistles"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
