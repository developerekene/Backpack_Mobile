package com.example.ui.home

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Student Dashboard matching the Web app's `src/ui/pages/Dashboard.tsx` (lines 357-1196):
 * - Welcome header banner
 * - Pending invitations & course applications / tuition due (if any)
 * - 3 KPI cards: Enrolled Courses, Modules Completed, Average Score
 * - My Enrolled Courses (tapping opens Classroom where Modules breakdown, Academic Transcript & GPA
 *   in Assessments, Attendance, Timetable, and Certificates live — matching Web exactly)
 * - Quick link to the dedicated Attendance Hub (`/attendance`)
 * - Upcoming Timetable & Live Classes
 */
@Composable
fun StudentDashboardView(
    userProfile: UserProfile?,
    enrolledCourses: List<CourseItem>,
    allCourses: List<CourseItem>,
    organizations: List<Organization>,
    enrollmentRequests: List<EnrollmentRequest>,
    orgMembers: List<OrgMember>,
    userProgressList: List<UserProgress>,
    assessments: List<Assessment>,
    submissions: List<Submission>,
    events: List<ScheduleEvent>,
    liveEventsNow: List<AppEvent> = emptyList(),
    latestPolls: List<PlatformPoll> = emptyList(),
    pollVotes: Map<String, PollVoteRecord> = emptyMap(),
    isPollSubmitting: Boolean = false,
    latestJournalPosts: List<JournalPost> = emptyList(),
    onCheckIn: (ScheduleEvent) -> Unit,
    onOpenCourse: (CourseItem) -> Unit,
    onOpenCourseTab: (CourseItem, String) -> Unit = { course, _ -> onOpenCourse(course) },
    onNavigateToCourses: () -> Unit,
    onOpenAttendanceHub: () -> Unit = {},
    onOpenEvent: (AppEvent) -> Unit = {},
    onOpenAllEvents: () -> Unit = {},
    onCastPollVote: (PlatformPoll, List<String>, Int?) -> Unit = { _, _, _ -> },
    onSharePoll: (PlatformPoll) -> Unit = {},
    onTogglePollBookmark: (PlatformPoll) -> Unit = {},
    onOpenJournalPost: (JournalPost) -> Unit = {},
    onToggleJournalBookmark: (JournalPost) -> Unit = {},
    onOpenAllJournal: () -> Unit = {},
    onUpdateWeeklyGoalMinutes: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val orgsById = remember(organizations) { organizations.associateBy { it.id } }
    val allCoursesById = remember(allCourses) { allCourses.associateBy { it.id } }
    val assessmentsById = remember(assessments) { assessments.associateBy { it.id } }

    // Exact Web Dashboard.tsx KPI #2: total completed modules across enrolled courses
    val modulesCompleted = remember(enrolledCourses, userProgressList) {
        val enrolledIds = enrolledCourses.map { it.id }.toSet()
        userProgressList
            .filter { it.courseId in enrolledIds }
            .sumOf { it.completedModuleIds.size }
    }

    // Exact Web Dashboard.tsx KPI #3: Average Score across graded submissions
    val gradedSubmissions = remember(submissions) { submissions.filter { it.score != null } }
    val averageScoreText = remember(gradedSubmissions, assessmentsById) {
        if (gradedSubmissions.isEmpty()) "—"
        else {
            val avg = gradedSubmissions.map { sub ->
                val max = (assessmentsById[sub.assessmentId]?.maxScore ?: 100).coerceAtLeast(1)
                ((sub.score ?: 0.0) / max.toDouble()) * 100.0
            }.average()
            "${avg.roundToInt()}%"
        }
    }

    // Tuition due: Approved enrollments for paid courses that are not paid/sponsored/waived/donation-funded
    val unpaidApprovedEnrollments = remember(enrollmentRequests, allCoursesById, orgsById) {
        enrollmentRequests.filter { req ->
            if (req.status != "approved" || req.paymentStatus == "paid" || req.isSponsored || req.feeWaived) return@filter false
            val course = allCoursesById[req.courseId] ?: return@filter false
            val org = orgsById[course.orgId]
            val isDonationFunded = org?.orgType == "vocational" && course.fundingModel == "donations_sponsorships"
            course.price > 0.0 && !isDonationFunded && course.fundingModel != "donations_sponsorships"
        }
    }

    val nonEnrolledApplications = remember(enrollmentRequests) {
        enrollmentRequests.filter { it.status != "approved" }
    }
    val pendingInvites = remember(orgMembers) {
        orgMembers.filter { it.status == "invited" }
    }

    val openWebPortal: (String) -> Unit = { path ->
        com.example.util.WebPortalLauncher.openUrlInBrowser(context, "https://backpack-edu.com$path")
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("student_dashboard_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Welcome Header Banner
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("student_banner"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = BackpackPrimaryBlue)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val fullName = userProfile?.name.orEmpty()
                        .ifBlank { userProfile?.displayName.orEmpty().ifBlank { "Student" } }
                    val descriptionText = userProfile?.bio?.ifBlank { null }
                        ?: userProfile?.description?.ifBlank { null }
                        ?: userProfile?.headline?.ifBlank { null }
                    val contactLine = listOfNotNull(
                        userProfile?.email?.ifBlank { null },
                        userProfile?.phone?.ifBlank { null }
                    ).joinToString(" - ")

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Welcome,",
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = fullName,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("student_role_badge")
                        ) {
                            Surface(
                                color = Color.White.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "Student",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            if (userProfile?.kycVerified == true) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.VerifiedUser,
                                            contentDescription = "KYC Verified",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            "Verified",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                    descriptionText?.let { desc ->
                        Text(
                            text = desc,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (contactLine.isNotBlank()) {
                        Text(
                            text = contactLine,
                            color = Color.White.copy(alpha = 0.84f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Exact Web Student Dashboard 3 KPI Cards: Enrolled Courses | Modules Completed | Average Score
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("student_kpi_row"),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Enrolled Courses",
                    value = "${enrolledCourses.size}",
                    subtitle = if (enrolledCourses.size == 1) "Active Course" else "Active Courses",
                    icon = Icons.Default.School,
                    iconTint = BackpackPrimaryBlue
                )
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Modules Done",
                    value = "$modulesCompleted",
                    subtitle = "Modules Completed",
                    icon = Icons.Default.CheckCircle,
                    iconTint = BackpackStatusGreen
                )
                MetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Avg. Score",
                    value = averageScoreText,
                    subtitle = "${gradedSubmissions.size} Graded",
                    icon = Icons.Default.EmojiEvents,
                    iconTint = BackpackStatusOrange
                )
            }
        }

        // Smart Study Streak & Weekly Goal Ring
        item(key = "student_study_streak_goal") {
            StudyStreakGoalCard(
                userProgressList = userProgressList,
                submissions = submissions,
                onUpdateGoalMinutes = onUpdateWeeklyGoalMinutes
            )
        }

        // Events Happening Now, Top 3 Latest Polls, and Top 3 Latest Published Journal Posts
        dashboardHighlightsSections(
            liveEventsNow = liveEventsNow,
            latestPolls = latestPolls,
            pollVotes = pollVotes,
            isPollSubmitting = isPollSubmitting,
            latestJournalPosts = latestJournalPosts,
            onOpenEvent = onOpenEvent,
            onOpenAllEvents = onOpenAllEvents,
            onCastPollVote = onCastPollVote,
            onSharePoll = onSharePoll,
            onTogglePollBookmark = onTogglePollBookmark,
            onOpenJournalPost = onOpenJournalPost,
            onToggleJournalBookmark = onToggleJournalBookmark,
            onOpenAllJournal = onOpenAllJournal
        )

        // Pending Course Invitations (matches top of Web Student Dashboard)
        if (pendingInvites.isNotEmpty()) {
            item {
                Text(
                    text = "Pending Invitations (${pendingInvites.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            items(pendingInvites, key = { "inv_${it.id}" }) { invite ->
                val orgName = orgsById[invite.orgId]?.name ?: "Organization"
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Course Invitation • $orgName", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            invite.inviteNote?.ifBlank { null }?.let {
                                Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = "Accept or decline on Backpack Web.",
                                fontSize = 11.sp,
                                color = BackpackPrimaryBlue
                            )
                        }
                        OutlinedButton(
                            onClick = { openWebPortal("/notifications") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Open Web", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Outstanding Tuition Fees (if any)
        if (unpaidApprovedEnrollments.isNotEmpty()) {
            item {
                Text(
                    text = "Outstanding Tuition Fees (${unpaidApprovedEnrollments.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            items(unpaidApprovedEnrollments, key = { it.id }) { req ->
                val course = allCoursesById[req.courseId]
                val currency = course?.currency ?: "USD"
                val amount = course?.price ?: 0.0
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tuition_payment_card_${req.courseId}"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = course?.title?.ifBlank { req.courseTitle } ?: req.courseTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Tuition Due: $currency ${String.format(Locale.US, "%,.2f", amount)}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BackpackStatusOrange
                            )
                            Text(
                                text = "Complete payment on Backpack Web to unlock classroom.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { openWebPortal("/course/${req.courseId}") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("open_web_payment_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue)
                        ) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pay on Web", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Exact Web Section: My Enrolled Courses
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "My Enrolled Courses (${enrolledCourses.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                if (enrolledCourses.isNotEmpty()) {
                    TextButton(
                        onClick = onNavigateToCourses,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("All Courses", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (enrolledCourses.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.MenuBook,
                            contentDescription = null,
                            tint = BackpackPrimaryBlue.copy(alpha = 0.6f),
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No Active Enrolled Courses", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Browse and apply to courses on the Backpack Web Portal. Once approved, they sync here automatically.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { openWebPortal("/explore") },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Explore Courses on Web")
                        }
                    }
                }
            }
        } else {
            items(enrolledCourses, key = { it.id }) { course ->
                val prog = userProgressList.firstOrNull { it.courseId == course.id }
                val pct = course.calculateProgressPercent(prog)
                val orgName = orgsById[course.orgId]?.name
                    ?: organizations.firstOrNull { it.ownerId == course.orgId }?.name

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenCourse(course) }
                        .testTag("student_course_card_${course.id}"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = course.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val metaParts = listOfNotNull(
                                    orgName?.ifBlank { null },
                                    course.instructorName?.ifBlank { null }?.let { "Inst: $it" }
                                )
                                if (metaParts.isNotEmpty()) {
                                    Text(
                                        text = metaParts.joinToString(" • "),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                color = BackpackPrimaryBlue.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${pct.roundToInt()}%",
                                    color = BackpackPrimaryBlue,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { (pct / 100.0).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = BackpackPrimaryBlue,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenCourse(course) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("continue_course_btn_${course.id}"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Continue Learning", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                onClick = { onOpenCourseTab(course, "assessments") },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("course_transcript_btn_${course.id}")
                            ) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Transcript", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        // Dedicated Attendance Hub Entry Card (matches Web `/attendance`)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenAttendanceHub() }
                    .testTag("student_open_attendance_hub_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = BackpackStatusGreen.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.EventAvailable,
                                contentDescription = null,
                                tint = BackpackStatusGreen,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "My Academic Attendance",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "View attendance history, engagement hours & class check-in",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Open Attendance Hub",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Non-enrolled Course Applications (pending / rejected)
        if (nonEnrolledApplications.isNotEmpty()) {
            item {
                Text(
                    text = "Course Applications (${nonEnrolledApplications.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            items(nonEnrolledApplications, key = { "req_${it.id}" }) { req ->
                val badgeColor = when (req.status.lowercase()) {
                    "rejected", "cancelled" -> BackpackStatusRed
                    else -> BackpackStatusOrange
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(req.courseTitle.ifBlank { "Course Application" }, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            req.sessionName?.ifBlank { null }?.let {
                                Text("Session: $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            req.rejectionReason?.ifBlank { null }?.let {
                                Text("Note: $it", fontSize = 11.sp, color = BackpackStatusRed)
                            }
                        }
                        Surface(
                            color = badgeColor.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = req.status.uppercase(),
                                color = badgeColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Timetable & Live Classes
        if (events.isNotEmpty()) {
            item {
                Text(
                    text = "Timetable & Live Classes (${events.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            items(events, key = { it.id }) { event ->
                val courseTitle = allCoursesById[event.courseId]?.title
                AgendaEventCard(
                    event = event,
                    courseTitle = courseTitle,
                    onCheckIn = { onCheckIn(event) }
                )
            }
        }
    }
}
