package com.example.core.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.core.preferences.AppPreferencesStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Schedules on-device reminders 15 minutes before a class or live event using inexact AlarmManager
 * alarms (requires zero restricted SCHEDULE_EXACT_ALARM permissions and zero backend changes).
 */
object StudyReminderScheduler {

    private const val LEAD_TIME_MS = 15 * 60 * 1000L

    fun toggleReminder(
        context: Context,
        reminderId: String,
        title: String,
        dateStr: String,
        timeStr: String?,
        destination: String
    ): Pair<Boolean, String> {
        val store = AppPreferencesStore.getInstance(context)
        val alreadySet = reminderId in store.preferences.value.reminderIds
        if (alreadySet) {
            cancelReminder(context, reminderId)
            store.markReminderSaved(reminderId, false)
            return false to "Reminder cancelled for \"$title\""
        }

        val startMillis = parseDateTimeMillis(dateStr, timeStr)
        val now = System.currentTimeMillis()
        val triggerAt = when {
            startMillis == null -> now + 60 * 60 * 1000L // fallback: 1 hour from now
            startMillis - LEAD_TIME_MS > now + 15_000L -> startMillis - LEAD_TIME_MS
            startMillis > now + 15_000L -> now + 15_000L
            else -> return false to "This session has already started."
        }

        val pendingIntent = buildPendingIntent(
            context = context,
            reminderId = reminderId,
            title = "Starting soon: $title",
            body = "Tap to open Backpack before your session begins.",
            destination = destination
        )

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        runCatching {
            if (alarmManager != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                } else {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                }
            }
        }

        store.markReminderSaved(reminderId, true)
        val label = if (startMillis != null) {
            "Reminder set for 15 min before \"$title\""
        } else {
            "Reminder scheduled for \"$title\""
        }
        return true to label
    }

    fun cancelReminder(context: Context, reminderId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildPendingIntent(context, reminderId, "", "", "dashboard")
        runCatching { alarmManager.cancel(pendingIntent) }
    }

    private fun buildPendingIntent(
        context: Context,
        reminderId: String,
        title: String,
        body: String,
        destination: String
    ): PendingIntent {
        val intent = Intent(context, StudyReminderReceiver::class.java).apply {
            putExtra(StudyReminderReceiver.EXTRA_REMINDER_ID, reminderId)
            putExtra(StudyReminderReceiver.EXTRA_TITLE, title)
            putExtra(StudyReminderReceiver.EXTRA_BODY, body)
            putExtra(StudyReminderReceiver.EXTRA_DESTINATION, destination)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun parseDateTimeMillis(dateStr: String?, timeStr: String?): Long? {
        val cleanDate = dateStr?.trim().orEmpty()
        if (cleanDate.isBlank()) return null
        val cleanTime = timeStr?.trim().orEmpty().ifBlank { "09:00" }
        val combined = "$cleanDate $cleanTime"

        val formats = listOf(
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd H:mm",
            "yyyy-MM-dd hh:mm a",
            "yyyy-MM-dd h:mm a",
            "MMM d, yyyy hh:mm a",
            "MMM d, yyyy HH:mm",
            "yyyy-MM-dd"
        )

        for (pattern in formats) {
            val parsed = runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply { isLenient = true }
                sdf.parse(if (pattern == "yyyy-MM-dd") cleanDate else combined)
            }.getOrNull()
            if (parsed != null) {
                val cal = Calendar.getInstance().apply { time = parsed }
                if (pattern == "yyyy-MM-dd") {
                    cal.set(Calendar.HOUR_OF_DAY, 9)
                    cal.set(Calendar.MINUTE, 0)
                }
                return cal.timeInMillis
            }
        }
        return null
    }
}
