package com.example.ui.attendance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.home.AgendaEventCard
import com.example.ui.home.HomeViewModel
import com.example.ui.home.MetricCard
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Exact Web parity (`/attendance` -> `AttendancePage.tsx`):
 * Dedicated Attendance & Engagement Hub reachable from the Hamburger Menu for all roles
 * and from the School Attendance Command Center on Instructor/Organization Dashboards.
 * - Student: "My Academic Attendance & Class Standing" (rate, hours, 1-tap session check-in, My Class Attendance Ledger).
 * - Instructor: "Attendance Register" (KPIs, class check-ins, filterable Official Class Session Ledger + Course Roll Call jump).
 * - Organization / Org Admin: "School Attendance Management" (Institutional KPIs, filterable Official Class Session Ledger + Course Roll Call jump).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceHubScreen(
    homeViewModel: HomeViewModel,
    userProfile: UserProfile?,
    onOpenCourseRollCall: (CourseItem) -> Unit,
    onNavigateBack: () -> Unit
) {
    val liveProfile by homeViewModel.userProfile.collectAsState()
    val roleCourses by homeViewModel.courses.collectAsState()
    val allCourses by homeViewModel.allCourses.collectAsState()
    val attendanceRecords by homeViewModel.attendanceRecords.collectAsState()
    val scheduleEvents by homeViewModel.events.collectAsState()
    val statusMessage by homeViewModel.checkInStatusMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val activeProfile = liveProfile ?: userProfile
    val role = activeProfile?.userRole ?: UserRole.STUDENT
    val isStudent = role == UserRole.STUDENT
    val isOrgOrAdmin = role == UserRole.ORGANISATION
    val uid = activeProfile?.userId.orEmpty()

    var selectedCourseFilter by remember { mutableStateOf("all") }
    var selectedModeFilter by remember { mutableStateOf("all") } // "all", "physical", "online"

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            homeViewModel.clearMessage()
        }
    }

    BackHandler { onNavigateBack() }

    val coursesById = remember(roleCourses, allCourses) {
        (allCourses + roleCourses).associateBy { it.id }
    }

    val filteredRecords = remember(attendanceRecords, selectedCourseFilter, selectedModeFilter) {
        attendanceRecords
            .filter { rec ->
                val matchesCourse = selectedCourseFilter == "all" || rec.courseId == selectedCourseFilter
                val recMode = (rec.mode ?: "physical").lowercase()
                val matchesMode = selectedModeFilter == "all" || recMode == selectedModeFilter
                matchesCourse && matchesMode
            }
            .sortedByDescending { it.date }
    }

    // Student-specific attendance ledger entries
    val studentSessions = remember(filteredRecords, uid) {
        if (uid.isBlank()) emptyList()
        else filteredRecords.mapNotNull { rec ->
            val myEntry = rec.entries.firstOrNull { it.userId == uid }
            val legacyPresent = rec.records[uid]
            when {
                myEntry != null -> rec to myEntry
                legacyPresent != null -> rec to AttendanceEntry(
                    id = "rec_${rec.id}",
                    userId = uid,
                    status = if (legacyPresent) "present" else "absent",
                    checkInTime = rec.startTime,
                    checkOutTime = rec.endTime
                )
                else -> null
            }
        }
    }

    val allStudentSessions = remember(attendanceRecords, uid) {
        if (uid.isBlank()) emptyList()
        else attendanceRecords.mapNotNull { rec ->
            val myEntry = rec.entries.firstOrNull { it.userId == uid }
            val legacyPresent = rec.records[uid]
            when {
                myEntry != null -> rec to myEntry
                legacyPresent != null -> rec to AttendanceEntry(
                    id = "rec_${rec.id}",
                    userId = uid,
                    status = if (legacyPresent) "present" else "absent",
                    checkInTime = rec.startTime,
                    checkOutTime = rec.endTime
                )
                else -> null
            }
        }
    }

    val screenTitle = when {
        isOrgOrAdmin -> "School Attendance Management"
        role == UserRole.INSTRUCTOR -> "Attendance Register"
        else -> "My Academic Attendance"
    }

    val screenSubtitle = when {
        isOrgOrAdmin -> "Institutional attendance registers, campus & online engagement"
        role == UserRole.INSTRUCTOR -> "Class session registers & engagement logs"
        else -> "Class standing, 1-tap check-in & attendance history"
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = screenTitle,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = screenSubtitle,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("attendance_hub_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("attendance_hub_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Role-specific KPI Summary
            if (isStudent) {
                val presentCount = allStudentSessions.count { (_, e) ->
                    e.status.equals("present", ignoreCase = true) || e.status.equals("late", ignoreCase = true)
                }
                val rateText = if (attendanceRecords.isEmpty()) "—"
                else "${((presentCount.toDouble() / attendanceRecords.size) * 100.0).roundToInt()}%"
                val totalHours = allStudentSessions.sumOf { (_, e) -> e.durationMinutes } / 60.0

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            title = "Attendance",
                            value = rateText,
                            subtitle = "$presentCount/${attendanceRecords.size} Sessions",
                            icon = Icons.Default.EventAvailable,
                            iconTint = BackpackStatusGreen
                        )
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            title = "Engagement",
                            value = String.format(Locale.US, "%.1fh", totalHours),
                            subtitle = "Logged Time",
                            icon = Icons.Default.Timer,
                            iconTint = BackpackPrimaryBlue
                        )
                    }
                }

                // 1-Tap Class Session Check-In (matching Web AttendancePage.tsx Student panel)
                if (scheduleEvents.isNotEmpty()) {
                    item {
                        Text(
                            text = "Class Session 1-Tap Check-In (${scheduleEvents.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    items(scheduleEvents.take(5), key = { "sched_${it.id}" }) { evt ->
                        AgendaEventCard(
                            event = evt,
                            courseTitle = coursesById[evt.courseId]?.title,
                            onCheckIn = { homeViewModel.checkIn(evt) }
                        )
                    }
                }
            } else {
                val physicalRecs = attendanceRecords.filter { (it.mode ?: "physical").equals("physical", ignoreCase = true) }
                val onlineRecs = attendanceRecords.filter { it.mode.equals("online", ignoreCase = true) }
                val physicalHours = physicalRecs.sumOf { rec -> rec.entries.sumOf { it.durationMinutes } } / 60.0
                val onlineHours = onlineRecs.sumOf { rec -> rec.entries.sumOf { it.durationMinutes } } / 60.0
                val totalPresent = attendanceRecords.sumOf { rec ->
                    rec.entries.count { it.status == "present" || it.status == "late" }
                }
                val totalEntries = attendanceRecords.sumOf { it.entries.size }
                val overallRate = if (totalEntries > 0) "${((totalPresent.toDouble() / totalEntries) * 100.0).roundToInt()}%" else "—"

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricCard(
                                modifier = Modifier.weight(1f),
                                title = "Student Attendance",
                                value = overallRate,
                                subtitle = "${attendanceRecords.size} Session Logs",
                                icon = Icons.Default.FactCheck,
                                iconTint = BackpackStatusGreen
                            )
                            MetricCard(
                                modifier = Modifier.weight(1f),
                                title = "Physical Campus",
                                value = String.format(Locale.US, "%.1fh", physicalHours),
                                subtitle = "${physicalRecs.size} Registers",
                                icon = Icons.Default.LocationOn,
                                iconTint = BackpackPrimaryBlue
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricCard(
                                modifier = Modifier.weight(1f),
                                title = "Online Live",
                                value = String.format(Locale.US, "%.1fh", onlineHours),
                                subtitle = "${onlineRecs.size} Live Sessions",
                                icon = Icons.Default.Videocam,
                                iconTint = BackpackStatusOrange
                            )
                            MetricCard(
                                modifier = Modifier.weight(1f),
                                title = "Active Courses",
                                value = "${roleCourses.size}",
                                subtitle = "Class Registers",
                                icon = Icons.Default.Class,
                                iconTint = BackpackPrimaryBlue
                            )
                        }
                    }
                }
            }

            // Filter Toolbar (Course + Mode: All / Physical / Online — exact Web AttendancePage.tsx)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isStudent) "My Class Attendance Ledger (${studentSessions.size})"
                        else "Official Class Session Attendance Ledger (${filteredRecords.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "all" to "All Modes",
                            "physical" to "Physical Campus",
                            "online" to "Online Live"
                        ).forEach { (key, lbl) ->
                            FilterChip(
                                selected = selectedModeFilter == key,
                                onClick = { selectedModeFilter = key },
                                label = { Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BackpackPrimaryBlue,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.testTag("attendance_mode_$key")
                            )
                        }
                    }

                    if (roleCourses.size > 1) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedCourseFilter == "all",
                                onClick = { selectedCourseFilter = "all" },
                                label = { Text("All Courses", fontSize = 11.sp) }
                            )
                            roleCourses.forEach { course ->
                                FilterChip(
                                    selected = selectedCourseFilter == course.id,
                                    onClick = { selectedCourseFilter = course.id },
                                    label = {
                                        Text(
                                            text = course.title,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Ledger Rows
            if (isStudent) {
                if (studentSessions.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.EventAvailable, contentDescription = null, tint = BackpackPrimaryBlue)
                                Text(
                                    text = "No attendance records match this filter yet. Check in to a live or physical class session above or inside your Course Attendance tab.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(studentSessions, key = { "${it.first.id}_${it.second.id}" }) { (rec, entry) ->
                        val courseTitle = rec.courseTitle?.ifBlank { null }
                            ?: coursesById[rec.courseId]?.title
                            ?: rec.courseId
                        val statusColor = when (entry.status.lowercase()) {
                            "present" -> BackpackStatusGreen
                            "late" -> BackpackStatusOrange
                            "absent" -> BackpackStatusRed
                            else -> BackpackPrimaryBlue
                        }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("student_attendance_row_${rec.id}"),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = courseTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${rec.date} • ${if (rec.mode == "online") "Online Live" else "In-Person Campus"}",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val timeStr = listOfNotNull(
                                        entry.checkInTime?.let { "In: $it" },
                                        entry.checkOutTime?.let { "Out: $it" },
                                        if (entry.durationMinutes > 0) "${entry.durationMinutes}m" else null
                                    ).joinToString(" • ")
                                    if (timeStr.isNotBlank()) {
                                        Text(timeStr, fontSize = 11.sp, color = BackpackPrimaryBlue, fontWeight = FontWeight.Medium)
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = statusColor.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = entry.status.uppercase(),
                                        color = statusColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (filteredRecords.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("No Class Attendance Registers Found", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    text = "Attendance registers are generated whenever an instructor runs a classroom roll call or conducts a live session.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filteredRecords, key = { it.id }) { rec ->
                        val course = coursesById[rec.courseId]
                        val courseTitle = rec.courseTitle?.ifBlank { null } ?: course?.title ?: rec.courseId
                        val presentCnt = rec.entries.count { it.status == "present" || it.status == "late" }.takeIf { rec.entries.isNotEmpty() }
                            ?: rec.totalAttendees

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("official_attendance_row_${rec.id}"),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${rec.date} • ${if (rec.mode == "online") "Online Live" else "In-Person"}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BackpackPrimaryBlue
                                    )
                                    Surface(
                                        color = BackpackStatusGreen.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "$presentCnt Present",
                                            color = BackpackStatusGreen,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = rec.sessionTitle?.ifBlank { null } ?: "Class Attendance Session",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = courseTitle,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                rec.instructorEngagement?.let { inst ->
                                    Text(
                                        text = "Instructor: ${inst.instructorName} (${inst.checkInTime ?: "—"} – ${inst.checkOutTime ?: "—"})",
                                        fontSize = 11.sp,
                                        color = BackpackPrimaryBlue
                                    )
                                }
                                if (course != null) {
                                    OutlinedButton(
                                        onClick = { onOpenCourseRollCall(course) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("open_course_rollcall_${rec.id}"),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open Course Roll Call", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
