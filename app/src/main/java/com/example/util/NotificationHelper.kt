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
        IncomingCallNotificationManager.createCallNotificationChannel(context)
    }

    /**
     * Detects whether a Firestore push notification represents an active incoming call
     * (live class started, live event started, or direct call-in) rather than a passive reminder.
     */
    fun isIncomingCallPushNotification(item: NotificationItem): Boolean {
        val typeLower = item.type.trim().lowercase()
        val combined = "${item.title} ${item.message}".lowercase()

        // Never treat pre-event reminders or ended/cancelled notices as active ringing calls
        val isPassiveOrEnded = combined.contains("starting in") ||
            combined.contains("in 30 min") ||
            combined.contains("reminder") ||
            combined.contains("ended") ||
            combined.contains("cancelled") ||
            combined.contains("canceled") ||
            combined.contains("missed") ||
            combined.contains("declined") ||
            combined.contains("scheduled for") ||
            combined.contains("recording")
        if (isPassiveOrEnded) return false

        if (typeLower == "call_in" || typeLower == "incoming_call" || typeLower == "live_call") {
            return true
        }
        if (typeLower == "live_class" || typeLower == "live_event") {
            return combined.contains("live") ||
                combined.contains("started") ||
                combined.contains("calling") ||
                combined.contains("join now") ||
                combined.contains("in progress")
        }
        return combined.contains("is calling you") ||
            combined.contains("calling you into") ||
            combined.contains("live class has started") ||
            combined.contains("live class started") ||
            combined.contains("live event has started") ||
            combined.contains("live event started") ||
            combined.contains("live session has started") ||
            combined.contains("live session started") ||
            combined.contains("incoming call")
    }

    private fun buildIncomingCallFromNotification(item: NotificationItem): com.example.data.model.IncomingCallInfo {
        val rawLink = item.linkUrl?.trim().orEmpty()
        val parsedUri = runCatching {
            if (rawLink.isBlank()) null
            else if (rawLink.startsWith("http://") || rawLink.startsWith("https://")) android.net.Uri.parse(rawLink)
            else android.net.Uri.parse("https://backpack-edu.com/${rawLink.trimStart('/')}")
        }.getOrNull()

        val queryCourseId = parsedUri?.getQueryParameter("courseId")?.ifBlank { null }
        val queryEventId = parsedUri?.getQueryParameter("eventId")?.ifBlank { null }
        val queryScheduleId = parsedUri?.getQueryParameter("scheduleEventId")?.ifBlank { null }
            ?: parsedUri?.getQueryParameter("sessionId")?.ifBlank { null }
        val queryCallInId = parsedUri?.getQueryParameter("callInId")?.ifBlank { null }
        val queryRoom = parsedUri?.getQueryParameter("room")?.ifBlank { null }

        val segments = parsedUri?.pathSegments.orEmpty()
        val pathCourseId = segments.indexOf("courses").takeIf { it >= 0 && it + 1 < segments.size }
            ?.let { segments[it + 1] }?.ifBlank { null }
        val pathEventId = segments.indexOf("events").takeIf { it >= 0 && it + 1 < segments.size }
            ?.let { segments[it + 1] }?.ifBlank { null }

        val resolvedCourseId = item.courseId?.ifBlank { null } ?: queryCourseId ?: pathCourseId
        val resolvedEventId = queryEventId ?: pathEventId
        val isEventCall = !resolvedEventId.isNullOrBlank() ||
            item.type.equals("live_event", ignoreCase = true) ||
            ("${item.title} ${item.message}".lowercase().contains("live event") && resolvedCourseId.isNullOrBlank())

        val roomName = queryRoom
            ?: resolvedEventId?.let { "event-$it" }
            ?: resolvedCourseId?.let { "class-$it" }
            ?: "backpack-live-${item.id.take(12)}"

        val cleanTitle = item.title
            .replace(Regex("^(Live Class Started|Live Event Started|Incoming Call|Direct Call-In)\\s*[:\\-–]?\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { item.title.ifBlank { if (isEventCall) "Live Event" else "Live Class" } }

        val callerName = Regex("^([A-Za-z0-9 .'_-]{2,40})\\s+(is calling you|started a live)", RegexOption.IGNORE_CASE)
            .find(item.message.trim())
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.ifBlank { null }
            ?: if (isEventCall) "Backpack Live Event" else "Backpack Live Class"

        return com.example.data.model.IncomingCallInfo(
            callKey = "notif_call_${item.id}",
            title = cleanTitle,
            hostName = callerName,
            orgName = item.message.trim().take(90).ifBlank { null },
            isEventCall = isEventCall,
            courseId = resolvedCourseId,
            eventId = resolvedEventId,
            scheduleEventId = queryScheduleId,
            roomName = roomName,
            callInId = queryCallInId,
            expiresAtMs = System.currentTimeMillis() + 55_000L,
            joinUrl = rawLink.ifBlank { null }
        )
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

        // Route active live call / direct call-in push notifications through full-screen
        // CallStyle incoming call notifications (Teams / Google Meet style).
        if (isIncomingCallPushNotification(item)) {
            val callInfo = buildIncomingCallFromNotification(item)
            if (!IncomingCallNotificationManager.isCallDismissed(callInfo.callKey)) {
                IncomingCallNotificationManager.showIncomingCallNotification(context, callInfo)
            }
            return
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
