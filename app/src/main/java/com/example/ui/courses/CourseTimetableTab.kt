package com.example.ui.courses

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Exact Web parity Course Timetable tab (`src/ui/components/CourseSchedule.tsx`).
 * - Shows scheduled timetable slots sorted chronologically (excludes synthetic `live_*` records).
 * - Evaluates 10-minute early-open / end-time window every 20 seconds.
 * - Instructors / Orgs / Super Admins can add new timetable slots (Title, Date, Start/End Time,
 *   auto-synced Duration, Type: Lecture/Meeting/Exam) and delete slots.
 * - Live Class launch & join buttons open directly in the Backpack Web App.
 */
fun LazyListScope.courseTimetableTab(
    course: CourseItem,
    scheduleEvents: List<ScheduleEvent>,
    canManageCourse: Boolean,
    isSubmitting: Boolean,
    nowMs: Long,
    onAddSlot: (title: String, date: String, time: String, endTime: String, durationMins: Int, type: String, onDone: () -> Unit) -> Unit,
    onDeleteSlot: (ScheduleEvent) -> Unit,
    onOpenLiveClassOnWeb: (CourseItem, ScheduleEvent) -> Unit,
    onEndLiveClass: (ScheduleEvent) -> Unit
) {
    // Filter out instant `live_*` synthetic records just like Web CourseSchedule.tsx
    val timetableEvents = scheduleEvents
        .filter { !it.id.startsWith("live_") }
        .sortedBy { EventScheduleHelpers.getScheduleStartMs(it) ?: Long.MAX_VALUE }

    item(key = "timetable_header_and_creator") {
        TimetableHeaderAndCreatorCard(
            eventCount = timetableEvents.size,
            canManageCourse = canManageCourse,
            isSubmitting = isSubmitting,
            onAddSlot = onAddSlot
        )
    }

    if (timetableEvents.isEmpty()) {
        item(key = "timetable_empty") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = BackpackPrimaryBlue.copy(alpha = 0.5f),
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "No Timetable Sessions Yet",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = if (canManageCourse) {
                            "Tap \"Add to Timetable\" above to schedule lectures, meetings, or exams for this course."
                        } else {
                            "Scheduled classes, meetings, and exams for this course will appear here."
                        },
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        items(timetableEvents, key = { it.id }) { evt ->
            TimetableSlotCard(
                course = course,
                event = evt,
                canManageCourse = canManageCourse,
                isSubmitting = isSubmitting,
                nowMs = nowMs,
                onDeleteSlot = onDeleteSlot,
                onOpenLiveClassOnWeb = onOpenLiveClassOnWeb,
                onEndLiveClass = onEndLiveClass
            )
        }
    }
}

@Composable
fun rememberTimetableClockMs(): Long {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    return nowMs
}

@Composable
private fun TimetableHeaderAndCreatorCard(
    eventCount: Int,
    canManageCourse: Boolean,
    isSubmitting: Boolean,
    onAddSlot: (title: String, date: String, time: String, endTime: String, durationMins: Int, type: String, onDone: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    var showForm by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var startTime by remember { mutableStateOf("10:00") }
    var endTime by remember { mutableStateOf("11:00") }
    var durationMins by remember { mutableIntStateOf(60) }
    var sessionType by remember { mutableStateOf("lecture") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val durationPresets = listOf(30, 45, 60, 90, 120)
    val typeOptions = listOf("lecture" to "Lecture", "meeting" to "Meeting", "exam" to "Exam")

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Class Timetable ($eventCount)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold)
                )
                Text(
                    text = "Live classes open 10 minutes before start on the Backpack Web App.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (canManageCourse) {
                Button(
                    onClick = { showForm = !showForm },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (showForm) MaterialTheme.colorScheme.surfaceVariant else BackpackPrimaryBlue,
                        contentColor = if (showForm) MaterialTheme.colorScheme.onSurface else Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("timetable_toggle_add_btn")
                ) {
                    Icon(
                        imageVector = if (showForm) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (showForm) "Close" else "Add Slot",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (canManageCourse && showForm) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("timetable_create_form_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Schedule New Timetable Slot",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )

                    OutlinedTextField(
                        value = title,
                        onValueChange = {
                            title = it
                            validationError = null
                        },
                        label = { Text("Session Title *") },
                        placeholder = { Text("e.g., Week 3 Live Lecture") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("timetable_title_input")
                    )

                    // Date Picker Field
                    OutlinedTextField(
                        value = date,
                        onValueChange = { date = it },
                        label = { Text("Date (YYYY-MM-DD)") },
                        readOnly = true,
                        trailingIcon = {
                            IconButton(onClick = {
                                val cal = Calendar.getInstance()
                                val parts = date.split("-")
                                if (parts.size == 3) {
                                    parts[0].toIntOrNull()?.let { cal.set(Calendar.YEAR, it) }
                                    parts[1].toIntOrNull()?.let { cal.set(Calendar.MONTH, it - 1) }
                                    parts[2].toIntOrNull()?.let { cal.set(Calendar.DAY_OF_MONTH, it) }
                                }
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        date = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                                    },
                                    cal.get(Calendar.YEAR),
                                    cal.get(Calendar.MONTH),
                                    cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }) {
                                Icon(Icons.Default.CalendarToday, contentDescription = "Pick date")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("timetable_date_input")
                    )

                    // Start Time & End Time row (auto-synced with duration)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = startTime,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Start Time") },
                            trailingIcon = {
                                IconButton(onClick = {
                                    val parts = startTime.split(":")
                                    val h = parts.getOrNull(0)?.toIntOrNull() ?: 10
                                    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
                                    TimePickerDialog(context, { _, sh, sm ->
                                        val nextStart = String.format(Locale.US, "%02d:%02d", sh, sm)
                                        startTime = nextStart
                                        endTime = EventScheduleHelpers.addMinutesToTime(nextStart, durationMins)
                                    }, h, m, true).show()
                                }) {
                                    Icon(Icons.Default.Schedule, contentDescription = "Pick start time")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("timetable_start_time_input")
                        )

                        OutlinedTextField(
                            value = endTime,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("End Time") },
                            trailingIcon = {
                                IconButton(onClick = {
                                    val parts = endTime.split(":")
                                    val h = parts.getOrNull(0)?.toIntOrNull() ?: 11
                                    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
                                    TimePickerDialog(context, { _, eh, em ->
                                        val nextEnd = String.format(Locale.US, "%02d:%02d", eh, em)
                                        endTime = nextEnd
                                        val diff = EventScheduleHelpers.computeMinutesBetween(startTime, nextEnd)
                                        if (diff >= 5) durationMins = diff
                                    }, h, m, true).show()
                                }) {
                                    Icon(Icons.Default.Schedule, contentDescription = "Pick end time")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("timetable_end_time_input")
                        )
                    }

                    // Duration quick presets
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Duration (${EventScheduleHelpers.formatScheduleDuration(durationMins)})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            durationPresets.forEach { preset ->
                                FilterChip(
                                    selected = durationMins == preset,
                                    onClick = {
                                        durationMins = preset
                                        endTime = EventScheduleHelpers.addMinutesToTime(startTime, preset)
                                    },
                                    label = {
                                        Text(
                                            text = EventScheduleHelpers.formatScheduleDuration(preset),
                                            fontSize = 11.sp
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BackpackPrimaryBlue,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }

                    // Session Type selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Session Type",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            typeOptions.forEach { (key, label) ->
                                FilterChip(
                                    selected = sessionType == key,
                                    onClick = { sessionType = key },
                                    label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BackpackPrimaryBlue,
                                        selectedLabelColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("timetable_type_$key")
                                )
                            }
                        }
                    }

                    validationError?.let { err ->
                        Text(err, color = BackpackStatusRed, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showForm = false },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                if (title.trim().isBlank()) {
                                    validationError = "Please enter a session title."
                                    return@Button
                                }
                                val computedDiff = EventScheduleHelpers.computeMinutesBetween(startTime, endTime)
                                if (computedDiff < 5 || durationMins < 5) {
                                    validationError = "End time must be at least 5 minutes after start time."
                                    return@Button
                                }
                                onAddSlot(title.trim(), date, startTime, endTime, computedDiff, sessionType) {
                                    title = ""
                                    showForm = false
                                }
                            },
                            enabled = !isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                                .testTag("timetable_save_slot_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text("Add to Timetable", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimetableSlotCard(
    course: CourseItem,
    event: ScheduleEvent,
    canManageCourse: Boolean,
    isSubmitting: Boolean,
    nowMs: Long,
    onDeleteSlot: (ScheduleEvent) -> Unit,
    onOpenLiveClassOnWeb: (CourseItem, ScheduleEvent) -> Unit,
    onEndLiveClass: (ScheduleEvent) -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }

    val slotWindow = remember(event, nowMs) {
        EventScheduleHelpers.evaluateScheduleSlotWindow(event, nowMs)
    }
    val isLive = slotWindow.status == "live"
    val isPast = slotWindow.status == "ended"
    val resolvedDuration = remember(event) { EventScheduleHelpers.resolveScheduleDurationMins(event) }
    val computedEndTime = remember(event) { EventScheduleHelpers.computeScheduleEventEndTime(event) }
    val typeBadgeColor = when (event.type.lowercase()) {
        "exam" -> BackpackStatusRed
        "meeting" -> BackpackStatusOrange
        else -> BackpackPrimaryBlue
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isPast) 0.72f else 1f)
            .testTag("timetable_slot_${event.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isLive) BackpackStatusGreen.copy(alpha = 0.08f)
            else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isLive) 3.dp else 1.dp)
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
                verticalAlignment = Alignment.Top
            ) {
                // Date badge + Details
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (isLive) BackpackStatusGreen else BackpackPrimaryBlue.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = EventScheduleHelpers.formatScheduleDateShort(event.date).uppercase(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isLive) Color.White else BackpackPrimaryBlue
                            )
                            Text(
                                text = event.time,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isLive) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = typeBadgeColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = event.type.uppercase(),
                                    color = typeBadgeColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            if (isLive) {
                                Surface(color = BackpackStatusGreen, shape = RoundedCornerShape(6.dp)) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(Color.White)
                                        )
                                        Text(
                                            text = "LIVE NOW",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            } else if (isPast) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "ENDED",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = event.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )

                        Text(
                            text = "${EventScheduleHelpers.formatScheduleMonthYear(event.date)} • ${event.time} – $computedEndTime (${EventScheduleHelpers.formatScheduleDuration(resolvedDuration)})",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (canManageCourse) {
                    IconButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.testTag("timetable_delete_${event.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete timetable slot",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Live class action controls (exact Web CourseSchedule.tsx rules, opening on Web)
            if (isLive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onOpenLiveClassOnWeb(course, event) },
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("timetable_join_live_${event.id}")
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Join Live Class on Web", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    if (canManageCourse) {
                        OutlinedButton(
                            onClick = { onEndLiveClass(event) },
                            enabled = !isSubmitting,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BackpackStatusRed),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timetable_end_live_${event.id}")
                        ) {
                            Text("End Call", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            } else if (canManageCourse) {
                if (slotWindow.canStart) {
                    Button(
                        onClick = { onOpenLiveClassOnWeb(course, event) },
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("timetable_start_live_${event.id}")
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Start Live Class on Web", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isPast) Icons.Default.EventBusy else Icons.Default.LockClock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = slotWindow.message,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else {
                // Student waiting / ended status matching Web CourseSchedule.tsx
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isPast) Icons.Default.CheckCircleOutline else Icons.Default.HourglassBottom,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isPast) {
                                "Session ended"
                            } else {
                                "Waiting for instructor to start class • ${slotWindow.message}"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete Timetable Slot?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove \"${event.title}\" from this course's timetable?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteSlot(event)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = BackpackStatusRed)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
