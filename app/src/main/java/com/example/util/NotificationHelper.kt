package com.example.util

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
import com.example.MainActivity
import com.example.R
import com.example.data.model.NotificationItem

object NotificationHelper {
    private const val CHANNEL_ID = "backpack_push_alerts"
    private const val CHANNEL_NAME = "Backpack Push Alerts"
    private const val CHANNEL_DESC = "Push notifications for Backpack courses, grades, and reminders"
    const val EXTRA_OPEN_DESTINATION = "open_destination"
    const val DESTINATION_NOTIFICATIONS = "notifications"

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val importance = NotificationManager.IMPORTANCE_HIGH
                val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, importance).apply {
                    description = CHANNEL_DESC
                    enableVibration(true)
                }
                val notificationManager =
                    context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                notificationManager?.createNotificationChannel(channel)
            }
        }
    }

    private fun shouldDeliverNotification(context: Context, categoryHint: String): Boolean {
        val prefs = runCatching {
            com.example.core.preferences.AppPreferencesStore.getInstance(context).preferences.value
        }.getOrNull() ?: return true

        if (prefs.isCurrentlyInQuietHours()) return false

        val hint = categoryHint.lowercase()
        return when {
            hint.contains("poll") -> prefs.notifyPolls
            hint.contains("journal") || hint.contains("blog") || hint.contains("post") -> prefs.notifyJournal
            hint.contains("event") || hint.contains("live") -> prefs.notifyLiveEvents
            hint.contains("course") || hint.contains("grade") || hint.contains("class") || hint.contains("deadline") || hint.contains("assignment") -> prefs.notifyCourseDeadlines
            else -> true
        }
    }

    fun showPushNotification(context: Context, item: NotificationItem) {
        if (!shouldDeliverNotification(context, "${item.type} ${item.title} ${item.message}")) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) return
        }

        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DESTINATION, DESTINATION_NOTIFICATIONS)
        }
        val pendingIntent: PendingIntent = PendingIntent.getActivity(
            context,
            item.id.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_backpack)
            .setContentTitle(item.title.ifBlank { "Backpack Alert" })
            .setContentText(item.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        try {
            with(NotificationManagerCompat.from(context)) {
                notify(item.id.hashCode(), builder.build())
            }
        } catch (_: Throwable) {
            // Permission not granted or notification suppressed by OEM/OS
        }
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        notificationId: Int,
        destination: String = DESTINATION_NOTIFICATIONS
    ) {
        if (!shouldDeliverNotification(context, "$destination $title $body")) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) return
        }

        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DESTINATION, destination)
        }
        val pendingIntent: PendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_backpack)
            .setContentTitle(title.ifBlank { "Backpack Reminder" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        try {
            with(NotificationManagerCompat.from(context)) {
                notify(notificationId, builder.build())
            }
        } catch (_: Throwable) {
            // Permission not granted or notification suppressed by OEM/OS
        }
    }

    fun clearAllNotifications(context: Context) {
        try {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            notificationManager?.cancelAll()
        } catch (_: Throwable) {
            // Suppress exception on cancel
        }
    }
}
