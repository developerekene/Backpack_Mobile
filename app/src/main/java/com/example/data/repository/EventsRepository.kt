package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.*
import com.example.util.FirebaseInitHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Handles all Firestore persistence for Platform Events (`backpack/{uid}.user.course.events`)
 * and Course Live Classes (`backpack/{uid}.user.course.scheduleEvents`), matching Web parity.
 */
class EventsRepository(context: Context) {

    private val appContext = context.applicationContext ?: context

    private val db: FirebaseFirestore by lazy {
        FirebaseInitHelper.ensureInitialized(appContext)
        val dbId = runCatching {
            appContext.getString(R.string.firestore_database_id).trim()
        }.getOrDefault("(default)")
        if (dbId.isBlank() || dbId == "(default)") {
            FirebaseFirestore.getInstance()
        } else {
            FirebaseFirestore.getInstance(dbId)
        }
    }

    private val auth: FirebaseAuth by lazy {
        FirebaseInitHelper.ensureInitialized(appContext)
        Firebase.auth
    }

    private fun currentIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun todayYmd(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun currentHm(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())

    private fun currentUid(): String = runCatching { auth.currentUser?.uid }.getOrNull().orEmpty()

    private suspend fun updateCourseArray(
        docId: String,
        arrayKey: String, // "events" | "scheduleEvents"
        transform: (MutableList<MutableMap<String, Any?>>) -> List<Map<String, Any?>>
    ): Boolean {
        if (docId.isBlank()) return false
        val docRef = db.collection("backpack").document(docId)
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) return false
            val data = snap.data ?: return false
            val userRaw = data["user"]
            val isArray = userRaw is List<*>
            val userMap = if (isArray) {
                (userRaw.firstOrNull() as? Map<*, *>)?.mapKeys { it.key.toString() } ?: emptyMap()
            } else {
                (userRaw as? Map<*, *>)?.mapKeys { it.key.toString() } ?: emptyMap()
            }
            val courseMap = (userMap["course"] as? Map<*, *>)?.mapKeys { it.key.toString() } ?: emptyMap()
            val currentList = (courseMap[arrayKey] as? List<*>)
                ?.mapNotNull { item ->
                    (item as? Map<*, *>)?.entries
                        ?.associate { it.key.toString() to it.value }
                        ?.toMutableMap()
                }
                ?.toMutableList() ?: mutableListOf()

            val updatedList = transform(currentList)

            if (isArray) {
                val userList = userRaw.mapNotNull {
                    (it as? Map<*, *>)?.mapKeys { e -> e.key.toString() }
                }.toMutableList()
                val newUserMap = userList.firstOrNull()?.toMutableMap() ?: mutableMapOf()
                val newCourseMap = (newUserMap["course"] as? Map<*, *>)
                    ?.mapKeys { it.key.toString() }
                    ?.toMutableMap() ?: mutableMapOf()
                newCourseMap[arrayKey] = updatedList
                newUserMap["course"] = newCourseMap
                if (userList.isNotEmpty()) userList[0] = newUserMap else userList.add(newUserMap)
                docRef.update("user", userList).await()
            } else {
                docRef.update("user.course.$arrayKey", updatedList).await()
            }
            true
        } catch (e: Exception) {
            Log.e("EventsRepository", "updateCourseArray($docId, $arrayKey) failed", e)
            false
        }
    }

    private suspend fun resolveDocId(preferredId: String?, fallbackId: String): String {
        val candidates = listOfNotNull(
            preferredId?.ifBlank { null },
            preferredId?.removePrefix("org_")?.ifBlank { null },
            fallbackId.ifBlank { null }
        ).distinct()
        for (cid in candidates) {
            val exists = runCatching { db.collection("backpack").document(cid).get().await().exists() }.getOrDefault(false)
            if (exists) return cid
        }
        return fallbackId
    }

    private fun appEventToMap(evt: AppEvent): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "id" to evt.id,
            "title" to evt.title,
            "subject" to evt.subject,
            "date" to evt.date,
            "time" to evt.time,
            "scheduleType" to evt.scheduleType,
            "location" to evt.location,
            "roomName" to (evt.roomName ?: LiveClassHelpers.getEventRoomName(evt)),
            "liveSessionActive" to evt.liveSessionActive,
            "eventType" to evt.eventType,
            "category" to evt.category,
            "mode" to "online",
            "createdBy" to mapOf(
                "id" to evt.createdBy.id,
                "name" to evt.createdBy.name,
                "email" to evt.createdBy.email,
                "role" to evt.createdBy.role
            ).filterValues { it != null },
            "attendees" to evt.attendees.map { a ->
                mapOf(
                    "userId" to a.userId,
                    "name" to a.name,
                    "email" to a.email,
                    "role" to a.role,
                    "isGuestSpeaker" to a.isGuestSpeaker,
                    "sessionId" to a.sessionId,
                    "status" to a.status,
                    "courseId" to a.courseId,
                    "courseTitle" to a.courseTitle,
                    "joinedAt" to a.joinedAt
                ).filterValues { it != null }
            },
            "waitingRoom" to evt.waitingRoom.map { w ->
                mapOf(
                    "userId" to w.userId,
                    "name" to w.name,
                    "email" to w.email,
                    "role" to w.role,
                    "isGuestSpeaker" to w.isGuestSpeaker,
                    "sessionId" to w.sessionId,
                    "requestedAt" to w.requestedAt,
                    "status" to w.status,
                    "admittedAt" to w.admittedAt
                ).filterValues { it != null }
            },
            "registrations" to evt.registrations.map { r ->
                mapOf(
                    "userId" to r.userId,
                    "name" to r.name,
                    "email" to r.email,
                    "role" to r.role,
                    "registeredAt" to r.registeredAt
                ).filterValues { it != null }
            },
            "facilitators" to evt.facilitators.map { f ->
                mapOf(
                    "id" to f.id,
                    "name" to f.name,
                    "email" to f.email,
                    "role" to f.role
                ).filterValues { it != null }
            },
            "approvalStatus" to evt.approvalStatus,
            "createdAt" to evt.createdAt
        )
        evt.description?.ifBlank { null }?.let { map["description"] = it }
        evt.endDate?.ifBlank { null }?.let { map["endDate"] = it }
        evt.startTime?.ifBlank { null }?.let { map["startTime"] = it }
        evt.endTime?.ifBlank { null }?.let { map["endTime"] = it }
        evt.durationMinutes?.let { map["durationMinutes"] = it }
        if (evt.recurringDays.isNotEmpty()) map["recurringDays"] = evt.recurringDays
        evt.bannerUrl?.ifBlank { null }?.let { map["bannerUrl"] = it }
        evt.link?.ifBlank { null }?.let { map["link"] = it }
        evt.liveSessionId?.ifBlank { null }?.let { map["liveSessionId"] = it }
        evt.liveStartedAt?.ifBlank { null }?.let { map["liveStartedAt"] = it }
        evt.liveEndedAt?.ifBlank { null }?.let { map["liveEndedAt"] = it }
        evt.orgId?.ifBlank { null }?.let { map["orgId"] = it }
        evt.orgName?.ifBlank { null }?.let { map["orgName"] = it }
        evt.storageUid?.ifBlank { null }?.let { map["storageUid"] = it }
        evt.courseId?.ifBlank { null }?.let { map["courseId"] = it }
        evt.courseTitle?.ifBlank { null }?.let { map["courseTitle"] = it }
        evt.courseType?.ifBlank { null }?.let { map["courseType"] = it }
        evt.privateAudience?.ifBlank { null }?.let { map["privateAudience"] = it }
        evt.facilitatorId?.ifBlank { null }?.let { map["facilitatorId"] = it }
        evt.facilitatorName?.ifBlank { null }?.let { map["facilitatorName"] = it }
        evt.facilitatorEmail?.ifBlank { null }?.let { map["facilitatorEmail"] = it }
        evt.submittedAt?.ifBlank { null }?.let { map["submittedAt"] = it }
        evt.approvedAt?.ifBlank { null }?.let { map["approvedAt"] = it }
        evt.approvedBy?.ifBlank { null }?.let { map["approvedBy"] = it }
        evt.rejectedAt?.ifBlank { null }?.let { map["rejectedAt"] = it }
        evt.rejectionReason?.ifBlank { null }?.let { map["rejectionReason"] = it }
        evt.updatedAt?.ifBlank { null }?.let { map["updatedAt"] = it }
        return map
    }

    suspend fun createEvent(
        draft: AppEvent,
        profile: UserProfile
    ): Result<AppEvent> {
        val uid = currentUid().ifBlank { profile.userId }
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in to create an event."))
        val now = currentIso()
        val id = "evt_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val slugBase = LiveClassHelpers.sanitizeRoomName(draft.title).take(28)
        val roomName = "evt-$slugBase-${id.takeLast(6)}"
        val targetDocId = resolveDocId(draft.orgId ?: draft.storageUid, uid)

        val event = draft.copy(
            id = id,
            roomName = roomName,
            storageUid = targetDocId,
            orgId = draft.orgId?.ifBlank { null } ?: targetDocId,
            createdBy = EventCreator(
                id = uid,
                name = profile.name.ifBlank { profile.displayName.ifBlank { "Organizer" } },
                email = profile.email.ifBlank { null },
                role = profile.userRole.technicalRole
            ),
            approvalStatus = "pending",
            submittedAt = now,
            approvedAt = null,
            approvedBy = null,
            createdAt = now,
            updatedAt = now
        )
        val map = appEventToMap(event)
        val saved = updateCourseArray(targetDocId, "events") { list ->
            listOf(map) + list.filter { it["id"]?.toString() != id }
        }
        return if (saved) Result.success(event)
        else Result.failure(IllegalStateException("Could not save event to Firestore."))
    }

    suspend fun updateEvent(updated: AppEvent): Result<AppEvent> {
        val uid = currentUid()
        val targetDocId = resolveDocId(updated.storageUid ?: updated.orgId ?: updated.createdBy.id, uid)
        val stamped = updated.copy(updatedAt = currentIso())
        val map = appEventToMap(stamped)
        val saved = updateCourseArray(targetDocId, "events") { list ->
            val exists = list.any { it["id"]?.toString() == stamped.id }
            if (exists) list.map { if (it["id"]?.toString() == stamped.id) map else it }
            else listOf(map) + list
        }
        return if (saved) Result.success(stamped)
        else Result.failure(IllegalStateException("Could not update event."))
    }

    suspend fun deleteEvent(event: AppEvent): Result<Unit> {
        val uid = currentUid()
        val targets = listOfNotNull(
            event.storageUid,
            event.orgId,
            event.orgId?.removePrefix("org_"),
            event.createdBy.id,
            uid
        ).filter { it.isNotBlank() }.distinct()

        var deleted = false
        for (docId in targets) {
            val ok = updateCourseArray(docId, "events") { list ->
                list.filter { it["id"]?.toString() != event.id }
            }
            if (ok) deleted = true
        }
        return if (deleted) Result.success(Unit)
        else Result.failure(IllegalStateException("Could not delete event."))
    }

    suspend fun toggleRegistration(event: AppEvent, profile: UserProfile): Result<String> {
        val uid = currentUid().ifBlank { profile.userId }
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        if (!event.isApproved) {
            return Result.failure(IllegalStateException("Registration opens once this event is approved."))
        }
        val already = event.registrations.any { it.userId == uid }
        if (!already) {
            val regWindow = EventScheduleHelpers.evaluateEventRegistrationWindow(event)
            if (!regWindow.supported || !regWindow.isOpen) {
                return Result.failure(
                    IllegalStateException(regWindow.closedReason.ifBlank { "Registration is currently closed." })
                )
            }
        }
        val nextRegs = if (already) {
            event.registrations.filter { it.userId != uid }
        } else {
            event.registrations + EventRegistration(
                userId = uid,
                name = profile.name.ifBlank { profile.displayName.ifBlank { "Participant" } },
                email = profile.email.ifBlank { null },
                role = profile.userRole.technicalRole,
                registeredAt = currentIso()
            )
        }
        return updateEvent(event.copy(registrations = nextRegs)).map {
            if (already) "Registration cancelled." else "Registered for ${event.title}!"
        }
    }

    suspend fun startEventLiveSession(event: AppEvent): Result<AppEvent> {
        val now = currentIso()
        val sessionId = if (event.liveSessionActive && !event.liveSessionId.isNullOrBlank()) {
            event.liveSessionId
        } else {
            "sess_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        }
        return updateEvent(
            event.copy(
                liveSessionActive = true,
                liveSessionId = sessionId,
                liveStartedAt = now,
                liveEndedAt = null
            )
        )
    }

    suspend fun endEventLiveSession(event: AppEvent): Result<AppEvent> {
        val now = currentIso()
        val roomName = LiveClassHelpers.getEventRoomName(event)
        LiveKitTokenClient.endRoomOnServer(roomName, event.courseId)
        return updateEvent(
            event.copy(
                liveSessionActive = false,
                liveEndedAt = now
            )
        )
    }

    suspend fun requestJoinWaitingRoom(event: AppEvent, profile: UserProfile): Result<AppEvent> {
        val uid = currentUid().ifBlank { profile.userId }
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        if (!event.isGoLive) {
            return Result.failure(IllegalStateException("Admittance is only available through the host's invite link."))
        }
        val availability = EventScheduleHelpers.evaluateEventAvailability(event)
        if (!availability.canJoinOrStart) {
            return Result.failure(IllegalStateException(availability.lockReason.ifBlank { "This event is not open yet." }))
        }
        if (!event.liveSessionActive) {
            return Result.failure(IllegalStateException("Waiting for the host to start the live session."))
        }
        val existing = event.waitingRoom.firstOrNull { it.userId == uid }
        if (existing?.status == "admitted") return Result.success(event)
        val displayName = profile.name.ifBlank { profile.displayName.ifBlank { "Participant" } }
        val entry = EventWaitingParticipant(
            userId = uid,
            name = displayName,
            email = profile.email.ifBlank { null },
            role = profile.userRole.technicalRole,
            sessionId = event.liveSessionId,
            requestedAt = currentIso(),
            status = "waiting"
        )
        val nextQueue = event.waitingRoom.filter { it.userId != uid } + entry
        val res = updateEvent(event.copy(waitingRoom = nextQueue))
        if (res.isSuccess) {
            val roomName = LiveClassHelpers.getEventRoomName(event)
            WaitingRoomWatcher.recordPendingWaitingRoom(
                context = appContext,
                room = roomName,
                title = event.title,
                courseId = event.courseId,
                eventId = event.id,
                sessionId = event.liveSessionId,
                isEvent = true
            )
            runCatching {
                LiveCallInClient.requestServerWaitingRoom(
                    roomName = roomName,
                    userId = uid,
                    name = displayName,
                    email = profile.email.ifBlank { null },
                    role = profile.userRole.technicalRole,
                    courseId = event.courseId,
                    eventId = event.id,
                    sessionId = event.liveSessionId
                )
            }
        }
        return res
    }

    suspend fun leaveWaitingRoomOrAttendance(event: AppEvent, userId: String): Result<AppEvent> {
        if (userId.isBlank()) return Result.failure(IllegalStateException("User not signed in."))
        val roomName = LiveClassHelpers.getEventRoomName(event)
        WaitingRoomWatcher.clearPendingWaitingRoom(
            context = appContext,
            room = roomName,
            eventId = event.id,
            courseId = event.courseId
        )
        val nextQueue = event.waitingRoom.filter { it.userId != userId }
        val nextAttendees = event.attendees.filter { it.userId != userId }
        return updateEvent(event.copy(waitingRoom = nextQueue, attendees = nextAttendees))
    }

    suspend fun admitWaitingUser(event: AppEvent, targetUserId: String): Result<AppEvent> {
        val now = currentIso()
        val target = event.waitingRoom.firstOrNull { it.userId == targetUserId }
        val nextQueue = event.waitingRoom.map { w ->
            if (w.userId == targetUserId) w.copy(status = "admitted", admittedAt = now, sessionId = event.liveSessionId)
            else w
        }
        val nextAttendees = if (target != null) {
            event.attendees.filter { it.userId != targetUserId } + EventAttendee(
                userId = target.userId,
                name = target.name,
                email = target.email,
                role = target.role,
                sessionId = event.liveSessionId,
                status = "going",
                joinedAt = now
            )
        } else event.attendees
        val res = updateEvent(event.copy(waitingRoom = nextQueue, attendees = nextAttendees))
        if (res.isSuccess) {
            runCatching {
                LiveCallInClient.admitServerWaitingRoom(
                    roomName = LiveClassHelpers.getEventRoomName(event),
                    courseId = event.courseId,
                    eventId = event.id,
                    targetUserId = targetUserId,
                    all = false
                )
            }
        }
        return res
    }

    suspend fun admitAllWaitingUsers(event: AppEvent): Result<AppEvent> {
        val now = currentIso()
        val waitingUsers = event.waitingRoom.filter { it.status == "waiting" }
        val nextQueue = event.waitingRoom.map { w ->
            if (w.status == "waiting") w.copy(status = "admitted", admittedAt = now, sessionId = event.liveSessionId)
            else w
        }
        val existingById = event.attendees.associateBy { it.userId }.toMutableMap()
        waitingUsers.forEach { w ->
            existingById[w.userId] = EventAttendee(
                userId = w.userId,
                name = w.name,
                email = w.email,
                role = w.role,
                sessionId = event.liveSessionId,
                status = "going",
                joinedAt = now
            )
        }
        val res = updateEvent(event.copy(waitingRoom = nextQueue, attendees = existingById.values.toList()))
        if (res.isSuccess) {
            runCatching {
                LiveCallInClient.admitServerWaitingRoom(
                    roomName = LiveClassHelpers.getEventRoomName(event),
                    courseId = event.courseId,
                    eventId = event.id,
                    all = true
                )
            }
        }
        return res
    }

    suspend fun rejectWaitingUser(event: AppEvent, targetUserId: String): Result<AppEvent> {
        val nextQueue = event.waitingRoom.map { w ->
            if (w.userId == targetUserId) w.copy(status = "rejected") else w
        }
        val nextAttendees = event.attendees.filter { it.userId != targetUserId }
        val res = updateEvent(event.copy(waitingRoom = nextQueue, attendees = nextAttendees))
        if (res.isSuccess) {
            runCatching {
                LiveCallInClient.rejectServerWaitingRoom(
                    roomName = LiveClassHelpers.getEventRoomName(event),
                    targetUserId = targetUserId,
                    courseId = event.courseId,
                    eventId = event.id
                )
            }
        }
        return res
    }

    suspend fun markAttending(event: AppEvent, profile: UserProfile): Result<AppEvent> {
        val uid = currentUid().ifBlank { profile.userId }
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        val record = EventAttendee(
            userId = uid,
            name = profile.name.ifBlank { profile.displayName.ifBlank { "Participant" } },
            email = profile.email.ifBlank { null },
            role = profile.userRole.technicalRole,
            sessionId = event.liveSessionId,
            status = "going",
            joinedAt = currentIso()
        )
        val nextAttendees = event.attendees.filter { it.userId != uid } + record
        return updateEvent(event.copy(attendees = nextAttendees))
    }

    // =========================================================================
    // COURSE LIVE CLASS START / END (Triggers Incoming Call Ringing for Students)
    // =========================================================================

    suspend fun startCourseLiveClass(
        course: CourseItem,
        existingEvent: ScheduleEvent? = null
    ): Result<ScheduleEvent> {
        val uid = currentUid()
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        val nowMs = System.currentTimeMillis()
        val roomName = LiveClassHelpers.getLiveClassRoomName(existingEvent, course.id)
        val eventId = existingEvent?.id?.ifBlank { null } ?: "live_${course.id}_$nowMs"
        val ownerDocId = resolveDocId(existingEvent?.ownerDocId ?: course.orgId, uid)

        val liveEvent = ScheduleEvent(
            id = eventId,
            courseId = course.id,
            title = existingEvent?.title?.ifBlank { null } ?: "${course.title} Live Class",
            date = existingEvent?.date?.ifBlank { null } ?: todayYmd(),
            time = existingEvent?.time?.ifBlank { null } ?: currentHm(),
            durationMins = existingEvent?.durationMins ?: 60,
            type = existingEvent?.type ?: "lecture",
            meetingUrl = roomName,
            isActive = true,
            createdAt = existingEvent?.createdAt ?: nowMs,
            endedAt = null,
            updatedAt = nowMs,
            ownerDocId = ownerDocId
        )

        val map = mutableMapOf<String, Any?>(
            "id" to liveEvent.id,
            "courseId" to liveEvent.courseId,
            "title" to liveEvent.title,
            "date" to liveEvent.date,
            "time" to liveEvent.time,
            "durationMins" to liveEvent.durationMins,
            "type" to liveEvent.type,
            "meetingUrl" to roomName,
            "isActive" to true,
            "createdAt" to (liveEvent.createdAt ?: nowMs),
            "updatedAt" to nowMs
        )

        val saved = updateCourseArray(ownerDocId, "scheduleEvents") { list ->
            val exists = list.any { it["id"]?.toString() == eventId }
            if (exists) list.map { item ->
                if (item["id"]?.toString() == eventId) {
                    item.toMutableMap().apply {
                        putAll(map)
                        remove("endedAt")
                    }
                } else item
            } else listOf(map) + list
        }
        return if (saved) Result.success(liveEvent)
        else Result.failure(IllegalStateException("Could not start live class session."))
    }

    suspend fun endCourseLiveClass(
        courseId: String,
        scheduleEventId: String?,
        ownerDocId: String? = null
    ): Result<Unit> {
        val uid = currentUid()
        val roomName = LiveClassHelpers.normalizeLiveRoomName(null, courseId)
        LiveKitTokenClient.endRoomOnServer(roomName, courseId)

        val nowMs = System.currentTimeMillis()
        val candidateDocs = listOfNotNull(ownerDocId, uid).filter { it.isNotBlank() }.distinct()
        var updated = false
        for (docId in candidateDocs) {
            val ok = updateCourseArray(docId, "scheduleEvents") { list ->
                list.map { item ->
                    val matchesId = !scheduleEventId.isNullOrBlank() && item["id"]?.toString() == scheduleEventId
                    val matchesCourseActive = item["courseId"]?.toString() == courseId && (item["isActive"] as? Boolean) == true
                    if (matchesId || matchesCourseActive) {
                        item.toMutableMap().apply {
                            put("isActive", false)
                            put("endedAt", nowMs)
                            put("updatedAt", nowMs)
                        }
                    } else item
                }
            }
            if (ok) updated = true
        }
        return if (updated) Result.success(Unit) else Result.success(Unit)
    }

    // =========================================================================
    // COURSE TIMETABLE CRUD (Exact Web parity: `backpack/{ownerDoc}.user.course.scheduleEvents`)
    // =========================================================================

    suspend fun addScheduleEvent(
        course: CourseItem,
        title: String,
        date: String,
        time: String,
        endTime: String,
        durationMins: Int,
        type: String
    ): Result<ScheduleEvent> {
        val uid = currentUid()
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) return Result.failure(IllegalArgumentException("Session title is required."))
        if (date.isBlank() || time.isBlank()) return Result.failure(IllegalArgumentException("Date and start time are required."))
        val safeDuration = durationMins.coerceAtLeast(5)
        val nowMs = System.currentTimeMillis()
        val id = "sched_${nowMs}_${UUID.randomUUID().toString().take(6)}"
        val ownerDocId = resolveDocId(course.ownerDocId ?: course.orgId, uid)

        val evt = ScheduleEvent(
            id = id,
            courseId = course.id,
            title = trimmedTitle,
            date = date.trim(),
            time = time.trim(),
            endTime = endTime.trim().ifBlank { EventScheduleHelpers.addMinutesToTime(time.trim(), safeDuration) },
            durationMins = safeDuration,
            type = type.lowercase().takeIf { it in setOf("lecture", "meeting", "exam") } ?: "lecture",
            isActive = false,
            createdAt = nowMs,
            updatedAt = nowMs,
            ownerDocId = ownerDocId
        )

        val map = linkedMapOf<String, Any?>(
            "id" to evt.id,
            "courseId" to evt.courseId,
            "title" to evt.title,
            "date" to evt.date,
            "time" to evt.time,
            "endTime" to evt.endTime,
            "durationMins" to evt.durationMins,
            "type" to evt.type,
            "isActive" to false,
            "createdAt" to nowMs,
            "updatedAt" to nowMs
        )

        val saved = updateCourseArray(ownerDocId, "scheduleEvents") { list ->
            listOf(map) + list.filter { it["id"]?.toString() != id }
        }
        return if (saved) Result.success(evt)
        else Result.failure(IllegalStateException("Could not save timetable slot."))
    }

    suspend fun deleteScheduleEvent(
        course: CourseItem,
        scheduleEvent: ScheduleEvent
    ): Result<Unit> {
        val uid = currentUid()
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        val candidateDocs = listOfNotNull(
            scheduleEvent.ownerDocId,
            course.ownerDocId,
            course.orgId.removePrefix("org_").ifBlank { null },
            uid
        ).filter { it.isNotBlank() }.distinct()

        var deleted = false
        for (docId in candidateDocs) {
            val ok = updateCourseArray(docId, "scheduleEvents") { list ->
                val filtered = list.filter { it["id"]?.toString() != scheduleEvent.id }
                if (filtered.size != list.size) deleted = true
                filtered
            }
            if (ok && deleted) break
        }
        return if (deleted) Result.success(Unit)
        else Result.failure(IllegalStateException("Could not delete timetable slot."))
    }

    // =========================================================================
    // COURSE CERTIFICATE DESIGN PERSISTENCE (`backpack/{ownerDoc}.user.course.courses`)
    // =========================================================================

    suspend fun updateCourseCertificateConfig(
        course: CourseItem,
        config: CertificateConfig
    ): Result<CertificateConfig> {
        val uid = currentUid()
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        val candidateDocs = listOfNotNull(
            course.ownerDocId,
            course.orgId.removePrefix("org_").ifBlank { null },
            course.createdBy,
            uid
        ).filter { it.isNotBlank() }.distinct()

        val certMap = linkedMapOf<String, Any?>(
            "enabled" to config.enabled,
            "customText" to config.customText.ifBlank { "Certificate of Completion" },
            "themeColor" to config.themeColor.ifBlank { "#4f46e5" },
            "textColor" to config.textColor.ifBlank { "#0f172a" },
            "layout" to config.layout.ifBlank { "classic" }
        )
        config.orgName?.trim()?.ifBlank { null }?.let { certMap["orgName"] = it }
        config.gradeLevel?.trim()?.ifBlank { null }?.let { certMap["gradeLevel"] = it }
        config.qualificationTitle?.trim()?.ifBlank { null }?.let { certMap["qualificationTitle"] = it }
        config.signatureUrl?.trim()?.ifBlank { null }?.let { certMap["signatureUrl"] = it }
        config.authorizedSealUrl?.trim()?.ifBlank { null }?.let { certMap["authorizedSealUrl"] = it }

        var updatedCourse = false
        for (docId in candidateDocs) {
            val ok = updateCourseArray(docId, "courses") { list ->
                list.map { item ->
                    if (item["id"]?.toString() == course.id) {
                        updatedCourse = true
                        item.toMutableMap().apply {
                            put("certificateConfig", certMap)
                        }
                    } else item
                }
            }
            if (ok && updatedCourse) break
        }
        return if (updatedCourse) Result.success(config)
        else Result.failure(IllegalStateException("Could not save certificate settings for this course."))
    }

    suspend fun updateCourseAdmissionStatus(
        course: CourseItem,
        newStatus: String // "open" | "closed"
    ): Result<String> {
        val uid = currentUid()
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        val normalized = if (newStatus.equals("closed", ignoreCase = true)) "closed" else "open"
        val candidateDocs = listOfNotNull(
            course.ownerDocId,
            course.orgId.removePrefix("org_").ifBlank { null },
            course.createdBy,
            uid
        ).filter { it.isNotBlank() }.distinct()

        var updated = false
        for (docId in candidateDocs) {
            val ok = updateCourseArray(docId, "courses") { list ->
                list.map { item ->
                    if (item["id"]?.toString() == course.id) {
                        updated = true
                        item.toMutableMap().apply {
                            put("admissionStatus", normalized)
                        }
                    } else item
                }
            }
            if (ok && updated) break
        }
        return if (updated) Result.success(normalized)
        else Result.failure(IllegalStateException("Could not update course admission status."))
    }
}
