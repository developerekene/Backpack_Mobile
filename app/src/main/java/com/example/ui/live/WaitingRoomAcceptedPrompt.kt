package com.example.ui.live

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.model.AppEvent
import com.example.data.model.CourseItem
import com.example.data.model.LiveCallSession
import com.example.data.model.LiveClassHelpers
import com.example.data.model.Organization
import com.example.data.model.ScheduleEvent
import com.example.data.model.UserProfile
import com.example.data.repository.LiveCallInClient
import com.example.data.repository.WaitingRoomAdmittedAlert
import com.example.data.repository.WaitingRoomWatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Exact 1:1 Android parity of Web `src/ui/components/WaitingRoomAcceptedPrompt.tsx`.
 *
 * Watches all 3 admission sources whenever the user is NOT inside that live call:
 * 1. Real-time KeySafe SSE `waiting-room-admitted` events (`LiveCallInClient.serverWaitingRoomAdmissions`)
 * 2. Local pending waiting-room polling against `/api/webrtc/waiting-room` every 6 seconds
 * 3. Real-time Firestore `AppEvent.waitingRoom` updates (`status == "admitted"`)
 *
 * Plays a gentle confirmation chime once per newly displayed admission alert and renders
 * the exact dark-glass emerald-bordered floating popup with "Dismiss" & "Join Event/Class Now".
 */
@Composable
fun WaitingRoomAcceptedPrompt(
    userProfile: UserProfile?,
    visibleAppEvents: List<AppEvent>,
    allCourses: List<CourseItem>,
    allScheduleEvents: List<ScheduleEvent> = emptyList(),
    organizations: List<Organization>,
    activeLiveCall: LiveCallSession?,
    onJoinEventCall: (WaitingRoomAdmittedAlert, AppEvent?) -> Unit,
    onJoinClassCall: (WaitingRoomAdmittedAlert) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uid = userProfile?.userId.orEmpty()
    val userEmailLower = userProfile?.email?.trim()?.lowercase().orEmpty()

    var serverAlerts by remember(uid) { mutableStateOf<List<WaitingRoomAdmittedAlert>>(emptyList()) }
    var roomStatusMap by remember(uid) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var dismissedKeys by remember(uid) { mutableStateOf<Set<String>>(emptySet()) }
    var lastChimedAlertId by remember(uid) { mutableStateOf<String?>(null) }

    // Helper to resolve title and isEvent metadata from local catalog + pending store
    fun buildAlert(
        room: String,
        courseId: String?,
        eventId: String?,
        sessionId: String?,
        admittedAt: Long,
        fallbackTitle: String? = null,
        fallbackIsEvent: Boolean? = null
    ): WaitingRoomAdmittedAlert {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(room, courseId ?: eventId)
        val roomNorm = WaitingRoomWatcher.normalizeRoom(cleanRoom, courseId ?: eventId)
        val matchedEvent = visibleAppEvents.firstOrNull { evt ->
            (!eventId.isNullOrBlank() && evt.id == eventId) ||
                WaitingRoomWatcher.normalizeRoom(LiveClassHelpers.getEventRoomName(evt), evt.id) == roomNorm
        }
        val matchedCourse = allCourses.firstOrNull { c ->
            !courseId.isNullOrBlank() && c.id == courseId
        }
        val pendingEntry = WaitingRoomWatcher.readPendingWaitingRooms(context).firstOrNull { entry ->
            WaitingRoomWatcher.normalizeRoom(entry.room, entry.courseId ?: entry.eventId) == roomNorm ||
                (!eventId.isNullOrBlank() && entry.eventId == eventId)
        }
        val resolvedEventId = eventId?.ifBlank { null } ?: matchedEvent?.id ?: pendingEntry?.eventId
        val resolvedCourseId = courseId?.ifBlank { null } ?: matchedCourse?.id ?: pendingEntry?.courseId
        val resolvedIsEvent = fallbackIsEvent
            ?: (matchedEvent != null || !resolvedEventId.isNullOrBlank() || pendingEntry?.isEvent == true || resolvedCourseId.isNullOrBlank())
        val resolvedTitle = fallbackTitle?.trim()?.ifBlank { null }
            ?: matchedEvent?.title?.ifBlank { null }
            ?: matchedCourse?.title?.ifBlank { null }
            ?: pendingEntry?.title?.ifBlank { null }
            ?: if (resolvedIsEvent) "Live Event" else "Live Class"
        val resolvedSessionId = sessionId?.ifBlank { null }
            ?: matchedEvent?.liveSessionId?.ifBlank { null }
            ?: pendingEntry?.sessionId

        val alertKey = "wr_${roomNorm}_${resolvedSessionId ?: (admittedAt / 10_000L)}"
        return WaitingRoomAdmittedAlert(
            id = alertKey,
            room = cleanRoom,
            title = resolvedTitle,
            courseId = resolvedCourseId,
            eventId = resolvedEventId,
            sessionId = resolvedSessionId,
            isEvent = resolvedIsEvent,
            admittedAt = admittedAt
        )
    }

    // Source 1a: Real-time SSE `waiting-room-admitted` stream
    LaunchedEffect(uid, visibleAppEvents, allCourses) {
        if (uid.isBlank()) return@LaunchedEffect
        LiveCallInClient.serverWaitingRoomAdmissions.collect { payload ->
            val alert = buildAlert(
                room = payload.room,
                courseId = payload.courseId,
                eventId = payload.eventId,
                sessionId = null,
                admittedAt = payload.admittedAt
            )
            val normRoom = WaitingRoomWatcher.normalizeRoom(alert.room, alert.courseId ?: alert.eventId)
            roomStatusMap = roomStatusMap + (normRoom to "active")
            serverAlerts = (listOf(alert) + serverAlerts.filterNot {
                WaitingRoomWatcher.normalizeRoom(it.room, it.courseId ?: it.eventId) == normRoom
            }).take(10)
        }
    }

    // Source 1b: Real-time SSE `waiting-room-ended` stream -> immediately clears popup & pending room
    LaunchedEffect(uid) {
        if (uid.isBlank()) return@LaunchedEffect
        LiveCallInClient.serverWaitingRoomEnded.collect { payload ->
            val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(payload.room, payload.courseId ?: payload.eventId)
            val normRoom = WaitingRoomWatcher.normalizeRoom(cleanRoom, payload.courseId ?: payload.eventId)
            WaitingRoomWatcher.clearPendingWaitingRoom(
                context = context,
                room = cleanRoom,
                eventId = payload.eventId,
                courseId = payload.courseId
            )
            roomStatusMap = roomStatusMap + (normRoom to "ended")
            serverAlerts = serverAlerts.filterNot {
                WaitingRoomWatcher.normalizeRoom(it.room, it.courseId ?: it.eventId) == normRoom
            }
        }
    }

    // Source 2: Poll pending waiting rooms AND active server alerts every 5s to confirm call is STILL in session
    val latestServerAlerts by rememberUpdatedState(serverAlerts)
    LaunchedEffect(uid, userEmailLower) {
        if (uid.isBlank()) return@LaunchedEffect
        while (true) {
            val pending = WaitingRoomWatcher.readPendingWaitingRooms(context)
            data class PollTarget(
                val room: String,
                val courseId: String?,
                val eventId: String?,
                val sessionId: String?,
                val title: String,
                val isEvent: Boolean
            )
            val targets = linkedMapOf<String, PollTarget>()
            for (entry in pending) {
                val norm = WaitingRoomWatcher.normalizeRoom(entry.room, entry.courseId ?: entry.eventId)
                targets[norm] = PollTarget(
                    room = entry.room,
                    courseId = entry.courseId,
                    eventId = entry.eventId,
                    sessionId = entry.sessionId,
                    title = entry.title,
                    isEvent = entry.isEvent
                )
            }
            for (alert in latestServerAlerts) {
                val norm = WaitingRoomWatcher.normalizeRoom(alert.room, alert.courseId ?: alert.eventId)
                if (!targets.containsKey(norm)) {
                    targets[norm] = PollTarget(
                        room = alert.room,
                        courseId = alert.courseId,
                        eventId = alert.eventId,
                        sessionId = alert.sessionId,
                        title = alert.title,
                        isEvent = alert.isEvent
                    )
                }
            }

            for ((normRoom, entry) in targets) {
                val statusResult = LiveCallInClient.fetchServerWaitingRoomStatus(
                    roomName = entry.room,
                    courseId = entry.courseId,
                    eventId = entry.eventId
                )
                statusResult.roomStatus?.let { rs ->
                    if (roomStatusMap[normRoom] != rs) {
                        roomStatusMap = roomStatusMap + (normRoom to rs)
                    }
                }
                if (statusResult.roomStatus == "ended" || !statusResult.callInSession) {
                    if (statusResult.roomStatus == "ended") {
                        WaitingRoomWatcher.clearPendingWaitingRoom(
                            context = context,
                            room = entry.room,
                            eventId = entry.eventId,
                            courseId = entry.courseId
                        )
                    }
                    serverAlerts = serverAlerts.filterNot {
                        WaitingRoomWatcher.normalizeRoom(it.room, it.courseId ?: it.eventId) == normRoom
                    }
                    continue
                }

                val mine = statusResult.all.firstOrNull { r ->
                    r.userId == uid ||
                        (userEmailLower.isNotBlank() && r.email?.trim()?.lowercase() == userEmailLower)
                }
                when (mine?.status) {
                    "admitted" -> {
                        val alert = buildAlert(
                            room = entry.room,
                            courseId = entry.courseId,
                            eventId = entry.eventId,
                            sessionId = mine.sessionId ?: entry.sessionId,
                            admittedAt = mine.admittedAt ?: System.currentTimeMillis(),
                            fallbackTitle = entry.title,
                            fallbackIsEvent = entry.isEvent
                        )
                        serverAlerts = (listOf(alert) + serverAlerts.filterNot {
                            WaitingRoomWatcher.normalizeRoom(it.room, it.courseId ?: it.eventId) == normRoom
                        }).take(10)
                    }
                    "rejected" -> {
                        WaitingRoomWatcher.clearPendingWaitingRoom(
                            context = context,
                            room = entry.room,
                            eventId = entry.eventId,
                            courseId = entry.courseId
                        )
                    }
                }
            }
            delay(5_000L)
        }
    }

    // Source 3: Real-time Firestore `AppEvent.waitingRoom` admissions (ignoring stale sessions & organizer's own events)
    val firestoreAlerts = remember(uid, userEmailLower, visibleAppEvents, userProfile, organizations) {
        if (uid.isBlank()) return@remember emptyList<WaitingRoomAdmittedAlert>()
        visibleAppEvents.mapNotNull { evt ->
            if (!evt.liveSessionActive) return@mapNotNull null
            if (LiveClassHelpers.isEventOrganizer(evt, userProfile, organizations)) return@mapNotNull null
            val admittedEntry = evt.waitingRoom.firstOrNull { w ->
                val isMe = w.userId == uid ||
                    (userEmailLower.isNotBlank() && w.email?.trim()?.lowercase() == userEmailLower)
                isMe && w.status.equals("admitted", ignoreCase = true)
            } ?: return@mapNotNull null

            // Ignore stale admission from an earlier live session of the same event
            val activeSessionId = evt.liveSessionId?.trim().orEmpty()
            val entrySessionId = admittedEntry.sessionId?.trim().orEmpty()
            if (activeSessionId.isNotBlank() && entrySessionId.isNotBlank() && entrySessionId != activeSessionId) {
                return@mapNotNull null
            }

            val room = LiveClassHelpers.getEventRoomName(evt)
            val admittedAtMs = parseIsoMillis(admittedEntry.admittedAt) ?: System.currentTimeMillis()
            val roomNorm = WaitingRoomWatcher.normalizeRoom(room, evt.id)
            WaitingRoomAdmittedAlert(
                id = "wr_fs_${evt.id}_${activeSessionId.ifBlank { roomNorm }}",
                room = room,
                title = evt.title.ifBlank { "Live Event" },
                courseId = evt.courseId,
                eventId = evt.id,
                sessionId = evt.liveSessionId,
                isEvent = true,
                admittedAt = admittedAtMs
            )
        }
    }

    // Automatically mark as handled & clear pending if user is already in that live call
    LaunchedEffect(activeLiveCall?.roomName, activeLiveCall?.eventId, serverAlerts, firestoreAlerts) {
        val currentCall = activeLiveCall ?: return@LaunchedEffect
        val allCandidates = serverAlerts + firestoreAlerts
        val matchingIds = allCandidates.filter { alert ->
            !WaitingRoomWatcher.shouldDisplayAcceptedWaitingRoomAlert(
                alert = alert,
                dismissedKeys = emptySet(),
                activeCallRoom = currentCall.roomName,
                activeCallEventId = currentCall.eventId,
                activeCallCourseId = currentCall.courseId
            )
        }.map { it.id }

        if (matchingIds.isNotEmpty()) {
            dismissedKeys = dismissedKeys + matchingIds
            WaitingRoomWatcher.clearPendingWaitingRoom(
                context = context,
                room = currentCall.roomName,
                eventId = currentCall.eventId,
                courseId = currentCall.courseId
            )
        }
    }

    // Select highest-priority visible alert (newest admitted first, strictly confirming call is actively in session)
    val activeAlert = remember(
        serverAlerts,
        firestoreAlerts,
        roomStatusMap,
        visibleAppEvents,
        allCourses,
        allScheduleEvents,
        dismissedKeys,
        activeLiveCall
    ) {
        val combined = (serverAlerts + firestoreAlerts)
            .sortedByDescending { it.admittedAt }
            .distinctBy { WaitingRoomWatcher.normalizeRoom(it.room, it.courseId ?: it.eventId) }

        combined.firstOrNull { alert ->
            val normRoom = WaitingRoomWatcher.normalizeRoom(alert.room, alert.courseId ?: alert.eventId)
            val serverState = roomStatusMap[normRoom]
            val matchedEvt = if (!alert.eventId.isNullOrBlank()) {
                visibleAppEvents.firstOrNull { it.id == alert.eventId }
            } else {
                visibleAppEvents.firstOrNull {
                    WaitingRoomWatcher.normalizeRoom(LiveClassHelpers.getEventRoomName(it), it.id) == normRoom
                }
            }
            val matchedCourse = if (!alert.courseId.isNullOrBlank()) {
                allCourses.firstOrNull { it.id == alert.courseId }
            } else {
                allCourses.firstOrNull { c ->
                    WaitingRoomWatcher.normalizeRoom("backpack-${c.id}", c.id) == normRoom ||
                        WaitingRoomWatcher.normalizeRoom("course-${c.id}", c.id) == normRoom
                }
            }

            val isCallInSession = when {
                serverState == "ended" -> false
                matchedEvt != null -> matchedEvt.liveSessionActive && matchedEvt.liveEndedAt.isNullOrBlank()
                matchedCourse != null -> {
                    val hasLiveCourseSlot = allScheduleEvents.any { se ->
                        se.courseId == matchedCourse.id && LiveClassHelpers.isScheduleEventLiveActive(se)
                    }
                    hasLiveCourseSlot || serverState == "active"
                }
                else -> serverState == "active"
            }

            WaitingRoomWatcher.shouldDisplayAcceptedWaitingRoomAlert(
                alert = alert,
                isCallInSession = isCallInSession,
                dismissedKeys = dismissedKeys,
                activeCallRoom = activeLiveCall?.roomName,
                activeCallEventId = activeLiveCall?.eventId,
                activeCallCourseId = activeLiveCall?.courseId
            )
        }
    }

    // Source 4: Real-time Firestore cloud room status listener for the displayed alert
    // so the floating popup vanishes instantaneously the moment the host ends the call.
    val activeAlertRoom = activeAlert?.room.orEmpty()
    val activeAlertCourseId = activeAlert?.courseId
    val activeAlertEventId = activeAlert?.eventId
    LaunchedEffect(activeAlertRoom) {
        if (activeAlertRoom.isBlank()) return@LaunchedEffect
        val normRoom = WaitingRoomWatcher.normalizeRoom(activeAlertRoom, activeAlertCourseId ?: activeAlertEventId)
        LiveCallInClient.observeCloudRoomStatus(
            roomName = activeAlertRoom,
            courseId = activeAlertCourseId,
            eventId = activeAlertEventId
        ).collect { cloudStatus ->
            if (cloudStatus == "ended") {
                WaitingRoomWatcher.clearPendingWaitingRoom(
                    context = context,
                    room = activeAlertRoom,
                    eventId = activeAlertEventId,
                    courseId = activeAlertCourseId
                )
                roomStatusMap = roomStatusMap + (normRoom to "ended")
                serverAlerts = serverAlerts.filterNot {
                    WaitingRoomWatcher.normalizeRoom(it.room, it.courseId ?: it.eventId) == normRoom
                }
            }
        }
    }

    // Gentle Web-parity confirmation chime once per newly shown alert
    LaunchedEffect(activeAlert?.id) {
        val id = activeAlert?.id ?: return@LaunchedEffect
        if (id != lastChimedAlertId) {
            lastChimedAlertId = id
            withContext(Dispatchers.Default) {
                playAdmissionChime()
            }
        }
    }

    val handleDismiss: (WaitingRoomAdmittedAlert) -> Unit = { alert ->
        dismissedKeys = dismissedKeys + alert.id
        serverAlerts = serverAlerts.filterNot {
            it.id == alert.id ||
                WaitingRoomWatcher.normalizeRoom(it.room, it.courseId ?: it.eventId) ==
                WaitingRoomWatcher.normalizeRoom(alert.room, alert.courseId ?: alert.eventId)
        }
        WaitingRoomWatcher.clearPendingWaitingRoom(
            context = context,
            room = alert.room,
            eventId = alert.eventId,
            courseId = alert.courseId
        )
    }

    // Exact Web WaitingRoomAcceptedPrompt.tsx Floating Card UI
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(95f)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 78.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        AnimatedVisibility(
            visible = activeAlert != null,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
        ) {
            activeAlert?.let { alert ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF020617).copy(alpha = 0.96f),
                    border = BorderStroke(1.2.dp, Color(0xFF10B981).copy(alpha = 0.70f)),
                    shadowElevation = 18.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 400.dp)
                        .testTag("waiting_room_accepted_prompt")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF10B981).copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Admitted",
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Accepted From Waiting Room",
                                    color = Color(0xFF6EE7B7),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.4.sp
                                )
                                Text(
                                    text = alert.title,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "The host admitted you into this ${if (alert.isEvent) "live event" else "live class"}. Join now while it's live.",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }

                            IconButton(
                                onClick = { handleDismiss(alert) },
                                modifier = Modifier.testTag("waiting_room_accepted_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close admission prompt",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { handleDismiss(alert) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF1E293B),
                                    contentColor = Color(0xFFE2E8F0)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(0.38f)
                                    .heightIn(min = 48.dp)
                                    .testTag("waiting_room_accepted_dismiss_btn")
                            ) {
                                Text("Dismiss", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }

                            Button(
                                onClick = {
                                    handleDismiss(alert)
                                    val matchedEvt = visibleAppEvents.firstOrNull { evt ->
                                        (!alert.eventId.isNullOrBlank() && evt.id == alert.eventId) ||
                                            WaitingRoomWatcher.normalizeRoom(
                                                LiveClassHelpers.getEventRoomName(evt),
                                                evt.id
                                            ) == WaitingRoomWatcher.normalizeRoom(alert.room, alert.courseId ?: alert.eventId)
                                    }
                                    if (alert.isEvent || matchedEvt != null || alert.courseId.isNullOrBlank()) {
                                        onJoinEventCall(alert, matchedEvt)
                                    } else {
                                        onJoinClassCall(alert)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF10B981),
                                    contentColor = Color(0xFF020617)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(0.62f)
                                    .heightIn(min = 48.dp)
                                    .testTag("waiting_room_accepted_join_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Videocam,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (alert.isEvent) "Join Event Now" else "Join Class Now",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseIsoMillis(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'"
    )
    for (pattern in patterns) {
        runCatching {
            val sdf = SimpleDateFormat(pattern, Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            return sdf.parse(iso)?.time
        }
    }
    return null
}

private fun playAdmissionChime() {
    var toneGen: ToneGenerator? = null
    try {
        toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
        toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 260)
        Thread.sleep(320)
    } catch (_: Throwable) {
        // Ignore if audio service unavailable or muted
    } finally {
        runCatching { toneGen?.release() }
    }
}
