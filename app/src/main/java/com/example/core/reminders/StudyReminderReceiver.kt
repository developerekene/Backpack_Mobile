package com.example.core.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.core.preferences.AppPreferencesStore
import com.example.util.NotificationHelper

/**
 * Receives locally scheduled study and live-event reminders and displays a Backpack notification.
 */
class StudyReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Upcoming Backpack Session" }
        val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
            .ifBlank { "Your scheduled Backpack session starts in 15 minutes." }
        val destination = intent.getStringExtra(EXTRA_DESTINATION).orEmpty().ifBlank { "events" }

        if (reminderId.isNotBlank()) {
            AppPreferencesStore.getInstance(context).markReminderSaved(reminderId, false)
        }

        NotificationHelper.createNotificationChannel(context)
        NotificationHelper.showNotification(
            context = context,
            title = title,
            body = body,
            notificationId = reminderId.hashCode(),
            destination = destination
        )
    }

    companion object {
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_TITLE = "extra_reminder_title"
        const val EXTRA_BODY = "extra_reminder_body"
        const val EXTRA_DESTINATION = "extra_reminder_destination"
    }
}
