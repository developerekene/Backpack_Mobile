package com.example.core.sharing

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import com.example.core.reminders.StudyReminderScheduler
import com.example.data.model.AppEvent
import com.example.data.model.JournalPost
import com.example.data.model.LiveClassHelpers
import com.example.data.model.ScheduleEvent

/**
 * Zero-permission Calendar insertion (ACTION_INSERT) and clean Android Share sheets
 * for Backpack Live Events, Timetable Classes, and Journal Articles.
 */
object CalendarAndShareHelper {

    fun addEventToCalendar(
        context: Context,
        title: String,
        description: String,
        dateStr: String?,
        timeStr: String?,
        durationMins: Int = 60,
        location: String = "Backpack App (https://backpack-edu.com)"
    ): Boolean {
        val startMs = StudyReminderScheduler.parseDateTimeMillis(dateStr, timeStr)
            ?: (System.currentTimeMillis() + 60 * 60 * 1000L)
        val endMs = startMs + (durationMins.coerceAtLeast(15) * 60 * 1000L)

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.Events.EVENT_LOCATION, location)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun addAppEventToCalendar(context: Context, event: AppEvent): Boolean {
        val desc = buildString {
            event.description?.ifBlank { null }?.let { append("$it\n\n") }
            append("Join on Backpack: https://backpack-edu.com/events/${event.id}")
        }
        return addEventToCalendar(
            context = context,
            title = event.title,
            description = desc,
            dateStr = event.date,
            timeStr = event.startTime?.ifBlank { null } ?: event.time,
            durationMins = 60,
            location = event.orgName?.ifBlank { null } ?: "Backpack Live Event"
        )
    }

    fun addScheduleClassToCalendar(context: Context, schedule: ScheduleEvent, courseTitle: String?): Boolean {
        val title = if (!courseTitle.isNullOrBlank()) "${schedule.title} ($courseTitle)" else schedule.title
        val desc = buildString {
            append("Backpack Live Class\n")
            schedule.meetingUrl?.ifBlank { null }?.let { append("Link: $it\n") }
            append("Open in Backpack: https://backpack-edu.com/course/${schedule.courseId}")
        }
        return addEventToCalendar(
            context = context,
            title = title,
            description = desc,
            dateStr = schedule.date,
            timeStr = schedule.time,
            durationMins = schedule.durationMins.coerceAtLeast(30),
            location = "Backpack Live Class"
        )
    }

    fun shareAppEvent(context: Context, event: AppEvent) {
        val whenLine = listOfNotNull(
            event.date.ifBlank { null },
            (event.startTime?.ifBlank { null } ?: event.time.ifBlank { null })?.let { "at $it" }
        ).joinToString(" ")
        val shareText = buildString {
            append("${event.title}\n")
            if (whenLine.isNotBlank()) append("$whenLine\n")
            event.orgName?.ifBlank { null }?.let { append("Hosted by $it\n") }
            append("\nJoin on Backpack:\nhttps://backpack-edu.com/events/${event.id}")
        }
        launchShareSheet(context, event.title, shareText, "Share Backpack Event")
    }

    fun shareJournalPost(context: Context, post: JournalPost) {
        val cleanBody = LiveClassHelpers.stripHtmlToPlainText(post.content)
        val title = post.title?.ifBlank { null } ?: "Backpack Journal"
        val shareText = buildString {
            append("$title\n\n")
            if (cleanBody.isNotBlank()) {
                append(cleanBody.take(180))
                if (cleanBody.length > 180) append("...")
                append("\n\n")
            }
            append("Read on Backpack:\nhttps://backpack-edu.com/blog/${post.id}")
        }
        launchShareSheet(context, title, shareText, "Share Backpack Journal")
    }

    fun shareScheduleClass(context: Context, schedule: ScheduleEvent, courseTitle: String?) {
        val title = if (!courseTitle.isNullOrBlank()) "${schedule.title} — $courseTitle" else schedule.title
        val shareText = "$title\n${schedule.date} • ${schedule.time} (${schedule.durationMins}m)\nhttps://backpack-edu.com/course/${schedule.courseId}"
        launchShareSheet(context, title, shareText, "Share Class Schedule")
    }

    private fun launchShareSheet(context: Context, subject: String, text: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, chooserTitle))
        }
    }
}
