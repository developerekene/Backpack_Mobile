package com.example.data.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class EventAvailability(
    val scheduleType: String, // "fixed" | "continuous_anytime" | "continuous_weekly"
    val status: String, // "active" | "upcoming_locked" | "expired"
    val canJoinOrStart: Boolean,
    val isExpired: Boolean,
    val isUpcomingLocked: Boolean,
    val isWithinPreStartWindow: Boolean,
    val startAtMs: Long?,
    val endCutoffAtMs: Long?,
    val unlocksAtMs: Long?,
    val statusLabel: String,
    val lockReason: String
)

data class EventRegistrationWindow(
    val supported: Boolean,
    val isOpen: Boolean,
    val hasStarted: Boolean,
    val isExpired: Boolean,
    val statusLabel: String,
    val closedReason: String
)

/**
 * Exact 1:1 port of Web `src/lib/eventSchedule.ts` and `src/lib/approval.ts` scheduling
 * and course-management rules so Android enforces identical timing and access restrictions.
 */
object EventScheduleHelpers {

    const val JOIN_WINDOW_BEFORE_START_MS = 30L * 60L * 1000L // 30 minutes before scheduled start

    val WEEKDAY_OPTIONS = listOf(
        0 to "Sun",
        1 to "Mon",
        2 to "Tue",
        3 to "Wed",
        4 to "Thu",
        5 to "Fri",
        6 to "Sat"
    )

    private val REGISTRABLE_CATEGORIES = setOf("webinar", "conference", "summit", "workshop", "seminar")

    fun normaliseScheduleType(event: AppEvent): String = when (event.scheduleType) {
        "fixed", "continuous_anytime", "continuous_weekly" -> event.scheduleType
        else -> "fixed"
    }

    private fun parseLocalDateYmd(ymd: String?): Calendar? {
        if (ymd.isNullOrBlank()) return null
        val match = Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(ymd.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = (match.groupValues[2].toIntOrNull() ?: return null) - 1
        val day = match.groupValues[3].toIntOrNull() ?: return null
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    private fun parseTimeToHoursMinutes(timeStr: String?): Pair<Int, Int>? {
        if (timeStr.isNullOrBlank()) return null
        val match = Regex("^(\\d{1,2}):(\\d{2})(?:\\s*(AM|PM))?$", RegexOption.IGNORE_CASE).find(timeStr.trim())
            ?: return null
        var hours = match.groupValues[1].toIntOrNull() ?: return null
        val minutes = match.groupValues[2].toIntOrNull() ?: return null
        if (minutes !in 0..59) return null
        val suffix = match.groupValues[3].uppercase(Locale.US)
        if (suffix == "PM" && hours < 12) hours += 12
        if (suffix == "AM" && hours == 12) hours = 0
        if (hours !in 0..23) return null
        return hours to minutes
    }

    private fun combineDateAndTime(dayCal: Calendar, timeStr: String?, fallbackH: Int = 0, fallbackM: Int = 0): Long {
        val parsed = parseTimeToHoursMinutes(timeStr)
        val cal = (dayCal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, parsed?.first ?: fallbackH)
            set(Calendar.MINUTE, parsed?.second ?: fallbackM)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun endOfDayMs(dayCal: Calendar): Long {
        return (dayCal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    private fun resolveOccurrenceEndAt(
        startAtMs: Long,
        endDayCal: Calendar,
        event: AppEvent,
        hasStartTime: Boolean
    ): Pair<Long, Boolean> {
        val endTimeParsed = parseTimeToHoursMinutes(event.endTime)
        if (endTimeParsed != null) {
            var endMs = combineDateAndTime(endDayCal, event.endTime)
            if (endMs <= startAtMs) {
                endMs += 24L * 60L * 60L * 1000L
            }
            return endMs to true
        }
        val duration = event.durationMinutes
        if (hasStartTime && duration != null && duration > 0) {
            return (startAtMs + duration * 60L * 1000L) to true
        }
        return endOfDayMs(endDayCal) to false
    }

    fun formatDateTimeCompact(ms: Long): String {
        return SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(ms))
    }

    private fun calDayOfWeekToJsDay(calDayOfWeek: Int): Int {
        // Calendar.SUNDAY = 1 -> JS 0, ..., Calendar.SATURDAY = 7 -> JS 6
        return (calDayOfWeek - Calendar.SUNDAY).coerceIn(0, 6)
    }

    fun evaluateEventAvailability(event: AppEvent, nowMs: Long = System.currentTimeMillis()): EventAvailability {
        val scheduleType = normaliseScheduleType(event)
        val effectiveStartTime = event.startTime?.ifBlank { null } ?: event.time.ifBlank { null }
        val hasStartTime = parseTimeToHoursMinutes(effectiveStartTime) != null

        if (scheduleType == "continuous_anytime") {
            return EventAvailability(
                scheduleType = scheduleType,
                status = "active",
                canJoinOrStart = true,
                isExpired = false,
                isUpcomingLocked = false,
                isWithinPreStartWindow = true,
                startAtMs = null,
                endCutoffAtMs = null,
                unlocksAtMs = null,
                statusLabel = "Open Anytime",
                lockReason = ""
            )
        }

        if (scheduleType == "continuous_weekly") {
            val allowedDays = event.recurringDays.filter { it in 0..6 }.distinct()
            if (allowedDays.isEmpty()) {
                return EventAvailability(
                    scheduleType = scheduleType,
                    status = "active",
                    canJoinOrStart = true,
                    isExpired = false,
                    isUpcomingLocked = false,
                    isWithinPreStartWindow = true,
                    startAtMs = null,
                    endCutoffAtMs = null,
                    unlocksAtMs = null,
                    statusLabel = "Weekly Schedule",
                    lockReason = ""
                )
            }

            val todayCal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            // Check yesterday overnight occurrence
            val yesterdayCal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
            if (calDayOfWeekToJsDay(yesterdayCal.get(Calendar.DAY_OF_WEEK)) in allowedDays && hasStartTime) {
                val startYesterday = combineDateAndTime(yesterdayCal, effectiveStartTime)
                val (endYesterday, _) = resolveOccurrenceEndAt(startYesterday, yesterdayCal, event, true)
                if (nowMs in startYesterday until endYesterday) {
                    return EventAvailability(
                        scheduleType = scheduleType,
                        status = "active",
                        canJoinOrStart = true,
                        isExpired = false,
                        isUpcomingLocked = false,
                        isWithinPreStartWindow = false,
                        startAtMs = startYesterday,
                        endCutoffAtMs = endYesterday,
                        unlocksAtMs = startYesterday - JOIN_WINDOW_BEFORE_START_MS,
                        statusLabel = "Open / Active",
                        lockReason = ""
                    )
                }
            }

            // Check today's occurrence
            if (calDayOfWeekToJsDay(todayCal.get(Calendar.DAY_OF_WEEK)) in allowedDays) {
                val startToday = combineDateAndTime(todayCal, effectiveStartTime)
                val (endToday, _) = resolveOccurrenceEndAt(startToday, todayCal, event, hasStartTime)
                val unlocksToday = if (hasStartTime) startToday - JOIN_WINDOW_BEFORE_START_MS else todayCal.timeInMillis
                if (nowMs in unlocksToday until endToday) {
                    val preWindow = hasStartTime && nowMs < startToday
                    return EventAvailability(
                        scheduleType = scheduleType,
                        status = "active",
                        canJoinOrStart = true,
                        isExpired = false,
                        isUpcomingLocked = false,
                        isWithinPreStartWindow = preWindow,
                        startAtMs = startToday,
                        endCutoffAtMs = endToday,
                        unlocksAtMs = unlocksToday,
                        statusLabel = if (preWindow) "Opens Now (Starting Soon)" else "Open / Active",
                        lockReason = ""
                    )
                }
            }

            // Find next weekly occurrence
            var nextCal: Calendar? = null
            for (offset in 0..7) {
                val candidate = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }
                if (calDayOfWeekToJsDay(candidate.get(Calendar.DAY_OF_WEEK)) !in allowedDays) continue
                val startCand = combineDateAndTime(candidate, effectiveStartTime)
                val unlocksCand = if (hasStartTime) startCand - JOIN_WINDOW_BEFORE_START_MS else candidate.timeInMillis
                if (offset == 0 && nowMs >= unlocksCand) continue
                nextCal = candidate
                break
            }

            val nextStart = nextCal?.let { combineDateAndTime(it, effectiveStartTime) }
            val nextEnd = if (nextCal != null && nextStart != null) {
                resolveOccurrenceEndAt(nextStart, nextCal, event, hasStartTime).first
            } else null
            val nextUnlock = nextStart?.let { if (hasStartTime) it - JOIN_WINDOW_BEFORE_START_MS else it }
            val daysLabel = allowedDays.sorted().mapNotNull { d -> WEEKDAY_OPTIONS.firstOrNull { it.first == d }?.second }.joinToString(", ")

            return EventAvailability(
                scheduleType = scheduleType,
                status = "upcoming_locked",
                canJoinOrStart = false,
                isExpired = false,
                isUpcomingLocked = true,
                isWithinPreStartWindow = false,
                startAtMs = nextStart,
                endCutoffAtMs = nextEnd,
                unlocksAtMs = nextUnlock,
                statusLabel = nextUnlock?.let { "Next: ${formatDateTimeCompact(it)}" } ?: "Runs $daysLabel",
                lockReason = "Scheduled weekly ($daysLabel). Access opens 30 minutes before the next session" +
                    (nextUnlock?.let { " (${formatDateTimeCompact(it)})." } ?: ".")
            )
        }

        // Fixed schedule
        val startDay = parseLocalDateYmd(event.date)
        val endDay = parseLocalDateYmd(event.endDate?.ifBlank { null } ?: event.date) ?: startDay
        if (startDay == null || endDay == null) {
            return EventAvailability(
                scheduleType = "fixed",
                status = "active",
                canJoinOrStart = true,
                isExpired = false,
                isUpcomingLocked = false,
                isWithinPreStartWindow = false,
                startAtMs = null,
                endCutoffAtMs = null,
                unlocksAtMs = null,
                statusLabel = "Scheduled",
                lockReason = ""
            )
        }

        val startAtMs = combineDateAndTime(startDay, effectiveStartTime)
        val (endCutoffAtMs, hasExplicitEnd) = resolveOccurrenceEndAt(startAtMs, endDay, event, hasStartTime)
        val unlocksAtMs = if (hasStartTime) startAtMs - JOIN_WINDOW_BEFORE_START_MS else startDay.timeInMillis

        if (nowMs >= endCutoffAtMs) {
            return EventAvailability(
                scheduleType = "fixed",
                status = "expired",
                canJoinOrStart = false,
                isExpired = true,
                isUpcomingLocked = false,
                isWithinPreStartWindow = false,
                startAtMs = startAtMs,
                endCutoffAtMs = endCutoffAtMs,
                unlocksAtMs = unlocksAtMs,
                statusLabel = "Ended",
                lockReason = if (hasExplicitEnd) {
                    "This event ended on ${formatDateTimeCompact(endCutoffAtMs)} and live call access has expired."
                } else {
                    "This event has passed and has been disabled."
                }
            )
        }

        if (nowMs < unlocksAtMs) {
            return EventAvailability(
                scheduleType = "fixed",
                status = "upcoming_locked",
                canJoinOrStart = false,
                isExpired = false,
                isUpcomingLocked = true,
                isWithinPreStartWindow = false,
                startAtMs = startAtMs,
                endCutoffAtMs = endCutoffAtMs,
                unlocksAtMs = unlocksAtMs,
                statusLabel = "Opens ${formatDateTimeCompact(unlocksAtMs)}",
                lockReason = "This event can only be joined or started 30 minutes before its scheduled time (${formatDateTimeCompact(unlocksAtMs)})."
            )
        }

        val withinPreWindow = hasStartTime && nowMs < startAtMs
        return EventAvailability(
            scheduleType = "fixed",
            status = "active",
            canJoinOrStart = true,
            isExpired = false,
            isUpcomingLocked = false,
            isWithinPreStartWindow = withinPreWindow,
            startAtMs = startAtMs,
            endCutoffAtMs = endCutoffAtMs,
            unlocksAtMs = unlocksAtMs,
            statusLabel = if (withinPreWindow) "Opens Now (Starting Soon)" else "Open / Active",
            lockReason = ""
        )
    }

    fun evaluateEventRegistrationWindow(event: AppEvent, nowMs: Long = System.currentTimeMillis()): EventRegistrationWindow {
        val cat = event.category.ifBlank { "webinar" }
        if (cat !in REGISTRABLE_CATEGORIES) {
            return EventRegistrationWindow(
                supported = false,
                isOpen = false,
                hasStarted = false,
                isExpired = false,
                statusLabel = "Registration Not Applicable",
                closedReason = "Pre-event registration is available for webinars, conferences, summits, workshops, and seminars."
            )
        }

        val scheduleType = normaliseScheduleType(event)
        val availability = evaluateEventAvailability(event, nowMs)

        if (availability.isExpired) {
            return EventRegistrationWindow(
                supported = true,
                isOpen = false,
                hasStarted = true,
                isExpired = true,
                statusLabel = "Event Ended",
                closedReason = "Registration is closed because this event has already ended."
            )
        }

        if (scheduleType == "continuous_anytime") {
            return EventRegistrationWindow(
                supported = true,
                isOpen = true,
                hasStarted = false,
                isExpired = false,
                statusLabel = "Registration Open",
                closedReason = ""
            )
        }

        if (scheduleType == "continuous_weekly") {
            val nextStart = availability.startAtMs
            return if (nextStart != null && nowMs < nextStart) {
                EventRegistrationWindow(
                    supported = true,
                    isOpen = true,
                    hasStarted = false,
                    isExpired = false,
                    statusLabel = "Open until ${formatDateTimeCompact(nextStart)}",
                    closedReason = ""
                )
            } else {
                EventRegistrationWindow(
                    supported = true,
                    isOpen = false,
                    hasStarted = true,
                    isExpired = false,
                    statusLabel = "Registration Closed (In Session)",
                    closedReason = "Registration for the current session closed at its scheduled start time."
                )
            }
        }

        // Fixed schedule: registration stays open strictly before scheduled start date & time
        val startAtMs = availability.startAtMs
        if (startAtMs == null) {
            return EventRegistrationWindow(
                supported = true,
                isOpen = true,
                hasStarted = false,
                isExpired = false,
                statusLabel = "Registration Open",
                closedReason = ""
            )
        }

        return if (nowMs < startAtMs) {
            EventRegistrationWindow(
                supported = true,
                isOpen = true,
                hasStarted = false,
                isExpired = false,
                statusLabel = "Open until ${formatDateTimeCompact(startAtMs)}",
                closedReason = ""
            )
        } else {
            EventRegistrationWindow(
                supported = true,
                isOpen = false,
                hasStarted = true,
                isExpired = false,
                statusLabel = "Registration Closed",
                closedReason = "Registration closed when the event started (${formatDateTimeCompact(startAtMs)})."
            )
        }
    }

    /**
     * Role-based access control for Student, Instructor, and Organization accounts across
     * Course Classroom entry, Timetable scheduling/live classes, Certificate design editing,
     * and Organization-only Admission/Ownership controls.
     */
    fun evaluateCourseAccess(
        course: CourseItem,
        profile: UserProfile?,
        organizations: List<Organization>,
        orgMembers: List<OrgMember>,
        enrollmentRequests: List<EnrollmentRequest> = emptyList()
    ): CourseAccessEvaluation {
        if (profile == null || profile.userId.isBlank()) {
            return CourseAccessEvaluation()
        }
        val uid = profile.userId
        val email = profile.email.trim().lowercase()
        val isOrganizationAccount = profile.userRole == UserRole.ORGANISATION
        val isInstructorAccount = profile.userRole == UserRole.INSTRUCTOR
        val isStudentAccount = !isOrganizationAccount && !isInstructorAccount

        val myOrg = organizations.firstOrNull { o ->
            o.ownerId == uid || o.id == uid || o.id == "org_$uid"
        }
        val courseOrg = organizations.firstOrNull { o ->
            o.id == course.orgId || o.ownerId == course.orgId || "org_${o.ownerId}" == course.orgId
        } ?: myOrg

        val myOrgMemberRecords = orgMembers.filter { m ->
            (email.isNotBlank() && m.email.trim().lowercase() == email) ||
                m.userId == uid ||
                m.id == uid
        }

        // Strict Organization Ownership Access
        val hasOrgAccess = isOrganizationAccount && (
            course.orgId == uid ||
                course.orgId == "org_$uid" ||
                course.createdBy == uid ||
                (myOrg != null && (
                    course.orgId == myOrg.id ||
                        course.orgId == myOrg.ownerId ||
                        course.orgId == "org_${myOrg.id}"
                    ))
            )

        val isCourseOwner = isOrganizationAccount && (
            hasOrgAccess ||
                (uid.isNotBlank() && course.orgId.contains(uid))
            )

        // Strict Instructor Access — ONLY instructor accounts, excluding removed/ended/completed/graduated staff
        val excludedStaffStatuses = setOf("removed", "ended", "completed", "graduated")
        val hasInstructorAccess = isInstructorAccount && (
            myOrgMemberRecords.any { m ->
                m.role == "instructor" &&
                    m.status.lowercase() !in excludedStaffStatuses &&
                    (course.id in m.courseIds ||
                        m.orgId == course.orgId ||
                        "org_${m.orgId}" == course.orgId ||
                        m.orgId == "org_${course.orgId}")
            } ||
                course.instructorId == uid ||
                uid in course.instructors ||
                course.createdBy == uid ||
                (!course.instructorName.isNullOrBlank() && profile.name.isNotBlank() &&
                    course.instructorName.trim().equals(profile.name.trim(), ignoreCase = true))
            )

        // Strict Student Access — ONLY approved courses + active student membership OR approved & paid/free/waived enrollment
        val myEnrollment = enrollmentRequests.firstOrNull { r ->
            r.userId == uid &&
                r.courseId == course.id &&
                r.status != "cancelled" &&
                r.status != "rejected"
        }
        val myStudentMember = myOrgMemberRecords.firstOrNull { m ->
            m.role == "student" && course.id in m.courseIds
        }
        val isActiveStudentMember = myStudentMember?.status.equals("active", ignoreCase = true)
        val isVocationalDonationFunded = courseOrg?.orgType == "vocational" &&
            course.fundingModel == "donations_sponsorships"
        val isMyTuitionWaived = (myEnrollment?.feeWaived == true) ||
            (isActiveStudentMember && myStudentMember?.requiresPayment == false && myEnrollment?.paidViaBackpack != true)
        val isStudentApproved = isStudentAccount && myEnrollment?.status == "approved"
        val isStudentPaidOrFree = course.price <= 0.0 ||
            isVocationalDonationFunded ||
            course.fundingModel == "donations_sponsorships" ||
            myEnrollment?.paymentStatus == "paid" ||
            myEnrollment?.isSponsored == true ||
            isMyTuitionWaived

        val hasStudentAccess = isStudentAccount && course.isApproved && (
            isActiveStudentMember || (isStudentApproved && isStudentPaidOrFree)
            )

        val relationship = when {
            hasOrgAccess -> CourseRelationship.MANAGING
            hasInstructorAccess -> CourseRelationship.TEACHING
            hasStudentAccess -> CourseRelationship.ENROLLED
            isStudentAccount && course.isApproved && isStudentApproved && !isStudentPaidOrFree -> CourseRelationship.PAYMENT_DUE
            isStudentAccount && course.isApproved && myEnrollment?.status == "pending" -> CourseRelationship.PENDING_APPROVAL
            isStudentAccount && course.isApproved && myOrgMemberRecords.any { m ->
                m.role == "student" && m.status.equals("invited", ignoreCase = true) &&
                    (course.id in m.courseIds || m.orgId == course.orgId || "org_${m.orgId}" == course.orgId)
            } -> CourseRelationship.INVITED
            else -> CourseRelationship.NONE
        }

        val hasClassroomAccess = hasOrgAccess || hasInstructorAccess || hasStudentAccess
        val isClassroomStudent = isStudentAccount || (!hasOrgAccess && !hasInstructorAccess)
        val canManage = !isClassroomStudent && !isStudentAccount && (hasOrgAccess || hasInstructorAccess)
        val canManageAdmissions = !isStudentAccount && hasOrgAccess

        return CourseAccessEvaluation(
            isStudentAccount = isStudentAccount,
            isInstructorAccount = isInstructorAccount,
            isOrganizationAccount = isOrganizationAccount,
            hasStudentAccess = hasStudentAccess,
            hasInstructorAccess = hasInstructorAccess,
            hasOrgAccess = hasOrgAccess,
            hasClassroomAccess = hasClassroomAccess,
            isClassroomStudent = isClassroomStudent,
            canManageTimetable = canManage,
            canEditCertificate = canManage,
            canManageAdmissions = canManageAdmissions,
            canDeleteCourse = isCourseOwner && !isStudentAccount,
            isCourseOwner = isCourseOwner,
            relationship = relationship
        )
    }

    /**
     * Exact port of Web `canManageOrPreviewCourse` from `src/lib/approval.ts` and `CourseDetails.tsx`.
     * Strictly prevents student accounts from ever receiving management privileges.
     */
    fun canManageCourse(
        course: CourseItem,
        profile: UserProfile?,
        organizations: List<Organization>,
        orgMembers: List<OrgMember>
    ): Boolean {
        return evaluateCourseAccess(
            course = course,
            profile = profile,
            organizations = organizations,
            orgMembers = orgMembers
        ).canManageTimetable
    }

    // =========================================================================
    // COURSE TIMETABLE SLOT EVALUATION (Exact 1:1 port of Web `src/lib/liveClass.ts`)
    // =========================================================================

    const val SCHEDULE_EARLY_OPEN_MINS = 10

    fun getScheduleStartMs(event: ScheduleEvent): Long? {
        val dayCal = parseLocalDateYmd(event.date) ?: return null
        val parsed = parseTimeToHoursMinutes(event.time) ?: return null
        return combineDateAndTime(dayCal, event.time, parsed.first, parsed.second)
    }

    fun getScheduleEndMs(event: ScheduleEvent): Long? {
        val startMs = getScheduleStartMs(event) ?: return null
        val durationMins = resolveScheduleDurationMins(event)
        return startMs + durationMins * 60L * 1000L
    }

    fun resolveScheduleDurationMins(event: ScheduleEvent): Int {
        if (!event.endTime.isNullOrBlank()) {
            val diff = computeMinutesBetween(event.time, event.endTime)
            if (diff >= 5) return diff
        }
        return event.durationMins.coerceAtLeast(5)
    }

    fun addMinutesToTime(startTime: String, durationMins: Int): String {
        val parsed = parseTimeToHoursMinutes(startTime) ?: return startTime
        val total = (parsed.first * 60 + parsed.second + durationMins.coerceAtLeast(1)) % (24 * 60)
        val hh = (total / 60).toString().padStart(2, '0')
        val mm = (total % 60).toString().padStart(2, '0')
        return "$hh:$mm"
    }

    fun computeMinutesBetween(startTime: String, endTime: String): Int {
        val start = parseTimeToHoursMinutes(startTime) ?: return 0
        val end = parseTimeToHoursMinutes(endTime) ?: return 0
        val startTotal = start.first * 60 + start.second
        val endTotal = end.first * 60 + end.second
        var diff = endTotal - startTotal
        if (diff <= 0) diff += 24 * 60
        return diff
    }

    fun computeScheduleEventEndTime(event: ScheduleEvent): String {
        if (!event.endTime.isNullOrBlank() && parseTimeToHoursMinutes(event.endTime) != null) {
            return event.endTime.trim()
        }
        return addMinutesToTime(event.time, event.durationMins.coerceAtLeast(5))
    }

    fun splitDurationHoursMinutes(totalMinutes: Int?): Pair<Int, Int> {
        val safe = (totalMinutes ?: 0).coerceAtLeast(0)
        return (safe / 60) to (safe % 60)
    }

    fun formatDurationHoursMinutes(totalMinutes: Int?): String {
        val (hours, minutes) = splitDurationHoursMinutes(totalMinutes)
        return when {
            hours == 0 && minutes == 0 -> ""
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            else -> "${minutes}m"
        }
    }

    fun computeEndTime24FromDuration(startTimeStr: String?, durationMinutes: Int?): Pair<String, Int>? {
        val parsedStart = parseTimeToHoursMinutes(startTimeStr) ?: return null
        val safeDuration = (durationMinutes ?: 0).coerceAtLeast(0)
        if (safeDuration <= 0) return null
        val totalMins = parsedStart.first * 60 + parsedStart.second + safeDuration
        val dayOffset = totalMins / (24 * 60)
        val rem = totalMins % (24 * 60)
        val hh = (rem / 60).toString().padStart(2, '0')
        val mm = (rem % 60).toString().padStart(2, '0')
        return "$hh:$mm" to dayOffset
    }

    fun resolveEventDurationMinutes(event: AppEvent): Int? {
        val explicit = event.durationMinutes
        if (explicit != null && explicit > 0) return explicit
        val start = event.startTime?.ifBlank { null } ?: event.time.ifBlank { null } ?: return null
        val end = event.endTime?.ifBlank { null } ?: return null
        val diff = computeMinutesBetween(start, end)
        return diff.takeIf { it > 0 }
    }

    fun formatScheduleDuration(durationMins: Int): String {
        val mins = durationMins.coerceAtLeast(1)
        val h = mins / 60
        val m = mins % 60
        return when {
            h == 0 -> "${m}m"
            m == 0 -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }

    fun formatScheduleDateShort(dateStr: String): String {
        val cal = parseLocalDateYmd(dateStr) ?: return dateStr
        return SimpleDateFormat("MMM d", Locale.getDefault()).format(cal.time)
    }

    fun formatScheduleMonthYear(dateStr: String): String {
        val cal = parseLocalDateYmd(dateStr) ?: return dateStr
        return SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(cal.time)
    }

    fun evaluateScheduleSlotWindow(
        event: ScheduleEvent,
        nowMs: Long = System.currentTimeMillis()
    ): ScheduleSlotWindow {
        if (event.id.startsWith("live_")) {
            return ScheduleSlotWindow(
                canStart = false,
                status = "invalid",
                message = "Instant live classes are disabled. Select a scheduled timetable slot."
            )
        }
        if (event.endedAt != null && !event.isActive) {
            return ScheduleSlotWindow(
                canStart = false,
                status = "ended",
                message = "This scheduled session has already been completed."
            )
        }
        val startMs = getScheduleStartMs(event)
        val endMs = getScheduleEndMs(event)
        if (startMs == null || endMs == null) {
            return ScheduleSlotWindow(
                canStart = false,
                status = "invalid",
                message = "This scheduled session does not have a valid date and time."
            )
        }
        val openAtMs = startMs - SCHEDULE_EARLY_OPEN_MINS * 60L * 1000L
        if (nowMs >= endMs) {
            return ScheduleSlotWindow(
                canStart = false,
                status = "ended",
                message = "Scheduled window ended (${formatDateTimeCompact(endMs)}).",
                startMs = startMs,
                endMs = endMs,
                openAtMs = openAtMs
            )
        }
        if (LiveClassHelpers.isScheduleEventLiveActive(event)) {
            return ScheduleSlotWindow(
                canStart = true,
                status = "live",
                message = "Live session is currently active.",
                startMs = startMs,
                endMs = endMs,
                openAtMs = openAtMs
            )
        }
        if (nowMs < openAtMs) {
            val minsUntilOpen = ((openAtMs - nowMs + 59_999L) / 60_000L).coerceAtLeast(1L)
            val countdown = when {
                minsUntilOpen >= 1440L -> "Opens ${formatDateTimeCompact(openAtMs)}"
                minsUntilOpen >= 60L -> "Opens in ${minsUntilOpen / 60}h ${minsUntilOpen % 60}m"
                else -> "Opens in ${minsUntilOpen}m"
            }
            return ScheduleSlotWindow(
                canStart = false,
                status = "upcoming",
                message = "$countdown (10 mins before start)",
                startMs = startMs,
                endMs = endMs,
                openAtMs = openAtMs
            )
        }
        return ScheduleSlotWindow(
            canStart = true,
            status = "open",
            message = "Scheduled window open until ${formatDateTimeCompact(endMs)}.",
            startMs = startMs,
            endMs = endMs,
            openAtMs = openAtMs
        )
    }
}

data class ScheduleSlotWindow(
    val canStart: Boolean,
    val status: String, // "live" | "open" | "upcoming" | "ended" | "invalid"
    val message: String,
    val startMs: Long? = null,
    val endMs: Long? = null,
    val openAtMs: Long? = null
)

enum class CourseRelationship {
    ENROLLED,
    TEACHING,
    MANAGING,
    PENDING_APPROVAL,
    PAYMENT_DUE,
    INVITED,
    NONE
}

data class AssociatedCourseItem(
    val course: CourseItem,
    val relationship: CourseRelationship,
    val enrollment: EnrollmentRequest? = null,
    val invite: OrgMember? = null,
    val isWaived: Boolean = false
)

data class CourseAccessEvaluation(
    val isStudentAccount: Boolean = true,
    val isInstructorAccount: Boolean = false,
    val isOrganizationAccount: Boolean = false,
    val hasStudentAccess: Boolean = false,
    val hasInstructorAccess: Boolean = false,
    val hasOrgAccess: Boolean = false,
    val hasClassroomAccess: Boolean = false,
    val isClassroomStudent: Boolean = true,
    val canManageTimetable: Boolean = false,
    val canEditCertificate: Boolean = false,
    val canManageAdmissions: Boolean = false,
    val canDeleteCourse: Boolean = false,
    val isCourseOwner: Boolean = false,
    val relationship: CourseRelationship = CourseRelationship.NONE
)
