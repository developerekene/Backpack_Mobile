package com.example.ui.events

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.preferences.LocalAppPreferences
import com.example.core.reminders.StudyReminderScheduler
import com.example.core.sharing.CalendarAndShareHelper
import com.example.data.model.*
import com.example.ui.courses.BackpackImagePreview
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailScreen(
    event: AppEvent,
    userProfile: UserProfile?,
    isOrganizer: Boolean,
    isSubmitting: Boolean,
    onNavigateBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleRegister: () -> Unit,
    onStartLive: () -> Unit,
    onEndLive: () -> Unit,
    onJoinLiveRoom: () -> Unit,
    onRequestWaitingRoom: () -> Unit,
    onLeaveQueue: () -> Unit,
    onAdmitWaitingUser: (String) -> Unit,
    onAdmitAllWaiting: () -> Unit,
    onRejectWaitingUser: (String) -> Unit,
    isEmbeddedTab: Boolean = true
) {
    val context = LocalContext.current
    val uid = userProfile?.userId.orEmpty()
    val isHostUser = isOrganizer

    // Live clock refresh every 15s matching Web EventDetailsPage.tsx
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val availability = remember(event, nowMs) {
        EventScheduleHelpers.evaluateEventAvailability(event, nowMs)
    }
    val registrationWindow = remember(event, nowMs) {
        EventScheduleHelpers.evaluateEventRegistrationWindow(event, nowMs)
    }

    val isRegistered = remember(event.registrations, uid) {
        uid.isNotBlank() && event.registrations.any { it.userId == uid }
    }
    val isAttending = remember(event.attendees, uid) {
        uid.isNotBlank() && event.attendees.any { it.userId == uid && it.status == "going" }
    }
    val myWaitingEntry = remember(event.waitingRoom, uid) {
        event.waitingRoom.firstOrNull { it.userId == uid }
    }
    val waitingStatus = myWaitingEntry?.status
    val waitingQueue = remember(event.waitingRoom) {
        event.waitingRoom.filter { it.status == "waiting" }
    }

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = LocalAppPreferences.current
    val reminderKey = "evt_${event.id}"
    val isReminderSet = reminderKey in prefs.reminderIds

    BackHandler { onNavigateBack() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = if (isEmbeddedTab) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            TopAppBar(
                windowInsets = if (isEmbeddedTab) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets,
                title = { Text("Event Details", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("event_detail_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val (_, msg) = StudyReminderScheduler.toggleReminder(
                                context = context,
                                reminderId = reminderKey,
                                title = event.title,
                                dateStr = event.date,
                                timeStr = event.startTime?.ifBlank { null } ?: event.time,
                                destination = "events"
                            )
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        modifier = Modifier.testTag("event_detail_reminder_btn")
                    ) {
                        Icon(
                            imageVector = if (isReminderSet) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                            contentDescription = if (isReminderSet) "Cancel Reminder" else "Remind Me",
                            tint = if (isReminderSet) BackpackStatusOrange else LocalContentColor.current
                        )
                    }
                    IconButton(
                        onClick = { CalendarAndShareHelper.addAppEventToCalendar(context, event) },
                        modifier = Modifier.testTag("event_detail_calendar_btn")
                    ) {
                        Icon(Icons.Default.EventAvailable, contentDescription = "Add to Calendar")
                    }
                    IconButton(
                        onClick = { CalendarAndShareHelper.shareAppEvent(context, event) },
                        modifier = Modifier.testTag("event_detail_share_btn")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share Event")
                    }
                    if (isHostUser) {
                        IconButton(onClick = onEdit, modifier = Modifier.testTag("event_detail_edit_btn")) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Event")
                        }
                        IconButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.testTag("event_detail_delete_btn")) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Event", tint = BackpackStatusRed)
                        }
                    } else {
                        IconButton(onClick = { showReportDialog = true }, modifier = Modifier.testTag("event_detail_report_btn")) {
                            Icon(Icons.Default.Flag, contentDescription = "Report Event")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!event.bannerUrl.isNullOrBlank()) {
                BackpackImagePreview(
                    imageUrl = event.bannerUrl,
                    contentDescription = event.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
            }

            // Status Badges Row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (event.liveSessionActive && !availability.isExpired) {
                    Surface(color = BackpackStatusRed, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "LIVE NOW",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
                Surface(
                    color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = event.categoryLabel.uppercase(),
                        color = BackpackPrimaryBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (event.isGoLive) "GO LIVE" else "PRIVATE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
                if (!event.isApproved) {
                    val statusColor = if (event.approvalStatus == "rejected") BackpackStatusRed else BackpackStatusOrange
                    Surface(color = statusColor.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = event.approvalStatus.uppercase(),
                            color = statusColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text(
                text = event.title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)
            )

            if (event.subject.isNotBlank() && event.subject != event.title) {
                Text(
                    text = event.subject,
                    fontSize = 14.sp,
                    color = BackpackPrimaryBlue,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (event.approvalStatus == "rejected" && !event.rejectionReason.isNullOrBlank()) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = BackpackStatusRed.copy(alpha = 0.1f))
                ) {
                    Text(
                        text = "Rejection Note: ${event.rejectionReason}",
                        color = BackpackStatusRed,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Key Metadata Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EventMetaRow(
                        icon = Icons.Default.CalendarToday,
                        text = buildString {
                            when (event.scheduleType) {
                                "continuous_anytime" -> append("Continuous • Open Anytime")
                                "continuous_weekly" -> {
                                    val days = event.recurringDays.sorted()
                                        .mapNotNull { d -> EventScheduleHelpers.WEEKDAY_OPTIONS.firstOrNull { it.first == d }?.second }
                                        .joinToString(", ")
                                    append("Weekly ($days)")
                                    val t = event.startTime?.ifBlank { null } ?: event.time.ifBlank { null }
                                    if (t != null) append(" • $t")
                                    event.endTime?.ifBlank { null }?.let { append(" - $it") }
                                }
                                else -> {
                                    append(event.date.ifBlank { "Scheduled Session" })
                                    event.endDate?.ifBlank { null }?.takeIf { it != event.date }?.let { append(" to $it") }
                                    val t = event.startTime?.ifBlank { null } ?: event.time.ifBlank { null }
                                    if (t != null) append(" • $t")
                                    event.endTime?.ifBlank { null }?.let { append(" - $it") }
                                }
                            }
                        }
                    )
                    EventMetaRow(
                        icon = Icons.Default.Schedule,
                        text = "Status: ${availability.statusLabel}"
                    )
                    EventMetaRow(
                        icon = Icons.Default.LocationOn,
                        text = event.location.ifBlank { "Online Event" }
                    )
                    EventMetaRow(
                        icon = Icons.Default.Person,
                        text = buildString {
                            append("Host: ${event.facilitatorName?.ifBlank { null } ?: event.createdBy.name.ifBlank { "Organizer" }}")
                            event.orgName?.ifBlank { null }?.let { append(" • $it") }
                        }
                    )
                    event.courseTitle?.ifBlank { null }?.let { ct ->
                        EventMetaRow(icon = Icons.Default.Class, text = "Course: $ct")
                    }
                    EventMetaRow(
                        icon = Icons.Default.Groups,
                        text = "${event.registrations.size} registered • ${event.attendees.size} attended"
                    )
                }
            }

            // Live Room Action Section — 1:1 Web EventDetailsPage.tsx rules
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Live Event",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )

                    when {
                        // 1. Unapproved event cannot start or join
                        !event.isApproved -> {
                            Surface(
                                color = BackpackStatusOrange.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.HourglassTop, contentDescription = null, tint = BackpackStatusOrange)
                                    Text(
                                        text = if (event.approvalStatus == "rejected") {
                                            "Event Declined"
                                        } else {
                                            "Waiting for Approval"
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = BackpackStatusOrange
                                    )
                                }
                            }
                        }

                        // 2. Schedule window locked (more than 30 min before start OR expired)
                        !availability.canJoinOrStart -> {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = if (availability.isExpired) "Event Ended (Disabled)" else availability.statusLabel,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                    if (availability.lockReason.isNotBlank()) {
                                        Text(
                                            text = availability.lockReason,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        // 3. Host (Organizer)
                        isHostUser -> {
                            if (event.liveSessionActive) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = onJoinLiveRoom,
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                                        modifier = Modifier
                                            .weight(1.3f)
                                            .heightIn(min = 48.dp)
                                            .testTag("event_host_enter_live_btn"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.Videocam, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Enter Live Event Room", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = onEndLive,
                                        enabled = !isSubmitting,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("event_host_end_live_btn"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("End Live", color = BackpackStatusRed, fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else {
                                Button(
                                    onClick = onStartLive,
                                    enabled = !isSubmitting,
                                    colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("event_host_go_live_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Videocam, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Start Live Event Room", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // 4. Go Live Public Event Attendee (strictly Waiting Room Moderated, exact Web parity)
                        event.isGoLive -> {
                            if (!event.liveSessionActive) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.HourglassTop, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "Only the host can start this live event. Waiting for host to start.",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            } else if (waitingStatus == "admitted" || isAttending) {
                                Button(
                                    onClick = onJoinLiveRoom,
                                    colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("event_student_join_live_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Videocam, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Enter Live Event", fontWeight = FontWeight.ExtraBold)
                                }
                                OutlinedButton(
                                    onClick = onLeaveQueue,
                                    enabled = !isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("event_leave_attendance_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Leave Event", fontWeight = FontWeight.SemiBold)
                                }
                            } else if (waitingStatus == "waiting") {
                                OutlinedButton(
                                    onClick = onLeaveQueue,
                                    enabled = !isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("event_leave_waiting_queue_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.HourglassTop, contentDescription = null, tint = BackpackStatusOrange, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Waiting for Organizer Acceptance (Leave Queue)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = BackpackStatusOrange
                                    )
                                }
                            } else {
                                Button(
                                    onClick = onRequestWaitingRoom,
                                    enabled = !isSubmitting,
                                    colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("event_request_waiting_room_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.MeetingRoom, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (waitingStatus == "rejected") "Request Access Again" else "Join Waiting Room",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // 5. Private Event Attendee (exact Web EventDetailsPage.tsx parity)
                        else -> {
                            if (isAttending || waitingStatus == "admitted") {
                                if (!event.liveSessionActive) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Default.HourglassTop, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Text(
                                                text = "Only the host can start this live event. Waiting for host to start.",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = onJoinLiveRoom,
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("event_private_enter_live_btn"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.Videocam, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Enter Live Event", fontWeight = FontWeight.ExtraBold)
                                    }
                                    OutlinedButton(
                                        onClick = onLeaveQueue,
                                        enabled = !isSubmitting,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Leave", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            } else {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "Admittance is only available through the host's invite link.",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Pre-Event Registration Button (attendees only; hosts see Host indicator)
                    if (isHostUser) {
                        Surface(
                            color = BackpackPrimaryBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("event_detail_host_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WorkspacePremium,
                                    contentDescription = null,
                                    tint = BackpackPrimaryBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Host · You are hosting this event",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BackpackPrimaryBlue
                                )
                            }
                        }
                    } else if (registrationWindow.supported && event.isApproved) {
                        if (registrationWindow.isOpen || isRegistered) {
                            OutlinedButton(
                                onClick = onToggleRegister,
                                enabled = !isSubmitting && (isRegistered || registrationWindow.isOpen),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("event_detail_register_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (isRegistered) Icons.Default.CheckCircle else Icons.Default.EventAvailable,
                                    contentDescription = null,
                                    tint = if (isRegistered) BackpackStatusGreen else BackpackPrimaryBlue
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isRegistered) "Registered • Tap to Cancel" else "Register for Event",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Text(
                                text = registrationWindow.closedReason.ifBlank { registrationWindow.statusLabel },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Host Waiting Room Queue Section
            if (isHostUser && waitingQueue.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Waiting Room (${waitingQueue.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            TextButton(onClick = onAdmitAllWaiting) {
                                Text("Admit All", fontWeight = FontWeight.Bold, color = BackpackStatusGreen)
                            }
                        }
                        waitingQueue.forEach { w ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(w.name.ifBlank { "Participant" }, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    w.role?.let { Text(it.uppercase(), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onAdmitWaitingUser(w.userId) },
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Admit", fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { onRejectWaitingUser(w.userId) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Decline", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Description Section
            event.description?.ifBlank { null }?.let { desc ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("About This Event", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            text = desc,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Event?") },
            text = { Text("This will permanently remove \"${event.title}\" for all participants.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusRed)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showReportDialog) {
        com.example.ui.profile.ReportAbuseDialog(
            reporter = userProfile,
            targetType = "event",
            targetId = event.id,
            targetTitle = event.title,
            targetOwnerId = event.orgId ?: event.createdBy.id,
            targetOwnerName = event.orgName ?: event.createdBy.name,
            onDismiss = { showReportDialog = false }
        )
    }
}

@Composable
private fun EventMetaRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = BackpackPrimaryBlue, modifier = Modifier.size(18.dp))
        Text(text = text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}
