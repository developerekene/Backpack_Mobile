package com.example.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Android 14+ compliant MediaProjection Foreground Service required to keep
 * screen sharing active when switching apps or minimizing Backpack during a live session.
 */
class ScreenShareForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val roomTitle = intent?.getStringExtra(EXTRA_ROOM_TITLE)?.ifBlank { null } ?: "Backpack Live Session"
        val notification = buildNotification(roomTitle)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(roomTitle: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Live Screen Sharing",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active while sharing your screen in a Backpack live event"
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_backpack)
            .setContentTitle("Sharing screen in $roomTitle")
            .setContentText("Tap to return to your Backpack live call.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "backpack_screen_share"
        private const val NOTIFICATION_ID = 42091
        private const val ACTION_START = "com.devekene.backpack.action.START_SCREEN_SHARE"
        private const val ACTION_STOP = "com.devekene.backpack.action.STOP_SCREEN_SHARE"
        private const val EXTRA_ROOM_TITLE = "extra_room_title"

        fun start(context: Context, roomTitle: String) {
            runCatching {
                val intent = Intent(context, ScreenShareForegroundService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_ROOM_TITLE, roomTitle)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, ScreenShareForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.stopService(intent)
            }
        }
    }
}
