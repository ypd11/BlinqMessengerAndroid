package com.ei.blinqmessenger

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/**
 * Keeps the LAN presence process eligible to run while Blinq is in the background.
 * The partial wake lock is intentional: the UDP heartbeat must continue while the
 * display is off. Android may still restrict networking in some power-saving modes.
 */
class BlinqPresenceService : Service() {
    private var presenceWakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        presenceWakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "BlinqMessenger:LanPresence"
        ).apply {
            setReferenceCounted(false)
            acquire()
        }

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Blinq Messenger is active")
            .setContentText("Keeping your LAN presence available")
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        onTaskRemovedCallback?.invoke()
        super.onTaskRemoved(rootIntent)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        presenceWakeLock?.let { lock ->
            if (lock.isHeld) lock.release()
        }
        presenceWakeLock = null
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "LAN presence",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Blinq Messenger reachable on your local network"
                setShowBadge(false)
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    companion object {
        @Volatile
        var onTaskRemovedCallback: (() -> Unit)? = null

        private const val CHANNEL_ID = "blinq_lan_presence"
        private const val NOTIFICATION_ID = 45454
    }
}
