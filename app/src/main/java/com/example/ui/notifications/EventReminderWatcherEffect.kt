package com.example.ui.notifications

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.AppEvent
import com.example.data.model.CourseItem
import com.example.data.model.EnrollmentRequest
import com.example.data.model.LiveClassHelpers
import com.example.data.model.OrgMember
import com.example.data.model.Organization
import com.example.data.model.ScheduleEvent
import com.example.data.model.UserProfile
import com.example.util.NotificationHelper
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.ceil

/**
 * Exact Android port of Web `src/ui/components/EventReminderWatcher.tsx`.
 * Watches upcoming approved live events and enrolled/instructed course timetable slots
 * every 30 seconds, firing 30-minute ("Starting Soon") and starting-now reminders once
 * per event/slot window via both in-app Firestore notification and Android notification tray.
 */
@Composable
fun EventReminderWatcherEffect(
    userProfile: UserProfile?,
    visibleAppEvents: List<AppEvent>,
    allScheduleEvents: List<ScheduleEvent>,
    allCourses: List<CourseItem>,
    organizations: List<Organization>,
    orgMembers: List<OrgMember>,
    enrollmentRequests: List<EnrollmentRequest>,
    onCreateReminderNotification: (title: String, message: String, courseId: String?, linkUrl: String?) -> Unit
) {
    val context = LocalContext.current
    val uid = userProfile?.userId.orEmpty()

    LaunchedEffect(
        uid,
        visibleAppEvents,
        allScheduleEvents,
        allCourses,
        organizations,
        orgMembers,
        enrollmentRequests
    ) {
        if (uid.isBlank()) return@LaunchedEffect
        val prefs = context.applicationContext.getSharedPreferences("bp_event_reminder_fired_v1", Context.MODE_PRIVATE)
        val userEmailLower = userProfile?.email?.trim()?.lowercase().orEmpty()

        val myOwnedOrgIds = organizations
            .filter { it.ownerId == uid || it.id == uid }
            .flatMap { listOf(it.id, it.ownerId, "org_${it.id}", "org_${it.ownerId}") }
            .filter { it.isNotBlank() }
            .toSet()

        while (true) {
            val nowMs = System.currentTimeMillis()

            // 1. Live Events (30-min & Starting Now reminders)
            for (evt in visibleAppEvents) {
                if (!evt.isApproved && evt.approvalStatus.isNotBlank()) continue
                if (!evt.liveEndedAt.isNullOrBlank()) continue
                val startMs = parseDateAndTimeMs(evt.date, evt.startTime ?: evt.time) ?: continue
                val diffMs = startMs - nowMs
                val kind = when {
                    diffMs in 1L..(30L * 60_000L) -> "30min"
                    diffMs in (-15L * 60_000L)..0L -> "start"
                    else -> null
                } ?: continue

                val key = "evt_${evt.id}_${kind}_$uid"
                if (prefs.getBoolean(key, false)) continue
                prefs.edit().putBoolean(key, true).apply()

                val isHost = LiveClassHelpers.isEventOrganizer(evt, userProfile, organizations)
                val minsRemaining = ceil(diffMs / 60_000.0).toInt().coerceAtLeast(1)
                val timeLabel = (evt.startTime ?: evt.time).ifBlank { "scheduled time" }
                val title = if (kind == "30min") {
                    if (isHost) "Event Opens Soon (${minsRemaining}m): ${evt.title}"
                    else "Starting Soon (${minsRemaining}m): ${evt.title}"
                } else {
                    "Event Starting Now: ${evt.title}"
                }
                val message = if (kind == "30min") {
                    if (isHost) "Your event \"${evt.title}\" ($timeLabel) starts within 30 minutes. You can open it now to begin."
                    else "\"${evt.title}\" begins at $timeLabel. Joining is now unlocked."
                } else {
                    "\"${evt.title}\" is starting now ($timeLabel). Open Events to ${if (isHost) "start or enter" else "join"}."
                }
                onCreateReminderNotification(title, message, evt.courseId, "/events/${evt.id}")
                NotificationHelper.showNotification(
                    context = context,
                    title = title,
                    body = message,
                    notificationId = key.hashCode(),
                    destination = "events"
                )
            }

            // 2. Course Timetable Reminders (30-min & Starting Now for enrolled/staff users)
            for (slot in allScheduleEvents) {
                if (slot.id.isBlank() || slot.courseId.isBlank() || slot.id.startsWith("live_") || slot.endedAt != null) {
                    continue
                }
                val course = allCourses.firstOrNull { it.id == slot.courseId }
                val isCourseStaff = course != null && (
                    course.createdBy == uid ||
                        course.instructorId == uid ||
                        uid in course.instructors ||
                        (course.orgId.isNotBlank() && course.orgId in myOwnedOrgIds) ||
                        (!userProfile?.orgId.isNullOrBlank() && course.orgId == userProfile?.orgId)
                    )
                val isEnrolled = enrollmentRequests.any { r ->
                    r.courseId == slot.courseId && r.status.equals("approved", ignoreCase = true) && r.userId == uid
                } || orgMembers.any { m ->
                    !m.status.equals("invited", ignoreCase = true) &&
                        slot.courseId in m.courseIds &&
                        (m.userId == uid || m.id == uid || (userEmailLower.isNotBlank() && m.email.trim().lowercase() == userEmailLower))
                }
                if (!isCourseStaff && !isEnrolled) continue

                val startMs = parseDateAndTimeMs(slot.date, slot.time) ?: continue
                val diffMs = startMs - nowMs
                val kind = when {
                    diffMs in 1L..(30L * 60_000L) -> "30min"
                    diffMs in (-15L * 60_000L)..0L -> "start"
                    else -> null
                } ?: continue

                val key = "slot_${slot.id}_${kind}_$uid"
                if (prefs.getBoolean(key, false)) continue
                prefs.edit().putBoolean(key, true).apply()

                val minsRemaining = ceil(diffMs / 60_000.0).toInt().coerceAtLeast(1)
                val courseTitle = course?.title?.ifBlank { null } ?: "Course"
                val timeLabel = listOfNotNull(
                    slot.time.ifBlank { null },
                    slot.endTime?.ifBlank { null }
                ).joinToString(" – ").ifBlank { "scheduled time" }
                val title = if (kind == "30min") {
                    "Class Starting in ${minsRemaining}m: ${slot.title}"
                } else {
                    "Class Starting Now: ${slot.title}"
                }
                val message = if (kind == "30min") {
                    if (isCourseStaff) "Your scheduled class \"${slot.title}\" for \"$courseTitle\" runs $timeLabel. Open the timetable when ready."
                    else "\"${slot.title}\" for \"$courseTitle\" runs $timeLabel. Get ready to join from the course timetable."
                } else {
                    "\"${slot.title}\" for \"$courseTitle\" is starting now ($timeLabel). Open the course timetable to ${if (isCourseStaff) "start the live class" else "join"}."
                }
                onCreateReminderNotification(title, message, slot.courseId, "/course/${slot.courseId}?tab=schedule")
                NotificationHelper.showNotification(
                    context = context,
                    title = title,
                    body = message,
                    notificationId = key.hashCode(),
                    destination = "courses"
                )
            }

            delay(30_000L)
        }
    }
}

private fun parseDateAndTimeMs(dateStr: String?, timeStr: String?): Long? {
    val cleanDate = dateStr?.trim()?.take(10).orEmpty()
    val cleanTime = timeStr?.trim().orEmpty()
    if (cleanDate.isBlank() || cleanTime.isBlank()) return null
    val patterns = listOf(
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd H:mm",
        "yyyy-MM-dd hh:mm a",
        "yyyy-MM-dd h:mm a",
        "yyyy-MM-dd HH:mm:ss"
    )
    val combined = "$cleanDate $cleanTime"
    for (p in patterns) {
        runCatching {
            val sdf = SimpleDateFormat(p, Locale.US)
            sdf.isLenient = false
            return sdf.parse(combined)?.time
        }
    }
    return null
}
