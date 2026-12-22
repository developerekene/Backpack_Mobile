package com.example.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.preferences.LocalAppPreferences
import com.example.core.reminders.StudyReminderScheduler
import com.example.core.sharing.CalendarAndShareHelper
import com.example.core.ui.BackpackPullToRefreshBox
import com.example.core.ui.CardListSkeletonLoader
import com.example.data.model.*
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.util.WebPortalLauncher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    userProfile: UserProfile? = null,
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit,
    onNavigateToCourses: () -> Unit,
    onOpenCourse: (CourseItem) -> Unit = { onNavigateToCourses() },
    onOpenCourseTab: (CourseItem, String) -> Unit = { course, _ -> onOpenCourse(course) },
    onOpenAttendanceHub: () -> Unit = {},
    liveEventsNow: List<AppEvent> = emptyList(),
    latestPolls: List<PlatformPoll> = emptyList(),
    pollVotes: Map<String, PollVoteRecord> = emptyMap(),
    isPollSubmitting: Boolean = false,
    latestJournalPosts: List<JournalPost> = emptyList(),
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
    val events by viewModel.events.collectAsStateWithLifecycle()
    val liveProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val enrolledCourses by viewModel.courses.collectAsStateWithLifecycle()
    val allCourses by viewModel.allCourses.collectAsStateWithLifecycle()
    val organizations by viewModel.organizations.collectAsStateWithLifecycle()
    val enrollmentRequests by viewModel.enrollmentRequests.collectAsStateWithLifecycle()
    val allEnrollmentRequests by viewModel.allEnrollmentRequests.collectAsStateWithLifecycle()
    val orgJoinRequests by viewModel.orgJoinRequests.collectAsStateWithLifecycle()
    val courseDonations by viewModel.courseDonations.collectAsStateWithLifecycle()
    val orgMembers by viewModel.orgMembers.collectAsStateWithLifecycle()
    val userProgressList by viewModel.userProgressList.collectAsStateWithLifecycle()
    val assessments by viewModel.assessments.collectAsStateWithLifecycle()
    val submissions by viewModel.submissions.collectAsStateWithLifecycle()
    val attendanceRecords by viewModel.attendanceRecords.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val isLoaded by viewModel.isLoaded.collectAsStateWithLifecycle()
    val statusMessage by viewModel.checkInStatusMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

    val activeProfile = liveProfile ?: userProfile
    val role = activeProfile?.userRole ?: UserRole.STUDENT

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    BackpackPullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            scope.launch {
                isRefreshing = true
                delay(550L)
                isRefreshing = false
                snackbarHostState.showSnackbar("Dashboard synced with Backpack")
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
        if (!isLoaded && enrolledCourses.isEmpty() && events.isEmpty()) {
            CardListSkeletonLoader(itemCount = 4)
        } else {
            when (role) {
                UserRole.STUDENT -> StudentDashboardView(
                    userProfile = activeProfile,
                    enrolledCourses = enrolledCourses,
                    allCourses = allCourses,
                    organizations = organizations,
                    enrollmentRequests = enrollmentRequests,
                    orgMembers = orgMembers,
                    userProgressList = userProgressList,
                    assessments = assessments,
                    submissions = submissions,
                    events = events,
                    liveEventsNow = liveEventsNow,
                    latestPolls = latestPolls,
                    pollVotes = pollVotes,
                    isPollSubmitting = isPollSubmitting,
                    latestJournalPosts = latestJournalPosts,
                    onCheckIn = { viewModel.checkIn(it) },
                    onOpenCourse = onOpenCourse,
                    onOpenCourseTab = onOpenCourseTab,
                    onNavigateToCourses = onNavigateToCourses,
                    onOpenAttendanceHub = onOpenAttendanceHub,
                    onOpenEvent = onOpenEvent,
                    onOpenAllEvents = onOpenAllEvents,
                    onCastPollVote = onCastPollVote,
                    onSharePoll = onSharePoll,
                    onTogglePollBookmark = onTogglePollBookmark,
                    onOpenJournalPost = onOpenJournalPost,
                    onToggleJournalBookmark = onToggleJournalBookmark,
                    onOpenAllJournal = onOpenAllJournal,
                    onUpdateWeeklyGoalMinutes = onUpdateWeeklyGoalMinutes
                )
                UserRole.INSTRUCTOR -> InstructorDashboardView(
                    userProfile = activeProfile,
                    courses = enrolledCourses,
                    organizations = organizations,
                    enrollmentRequests = enrollmentRequests,
                    allEnrollmentRequests = allEnrollmentRequests,
                    courseDonations = courseDonations,
                    orgMembers = orgMembers,
                    assessments = assessments,
                    submissions = submissions,
                    attendanceRecords = attendanceRecords,
                    events = events,
                    liveEventsNow = liveEventsNow,
                    latestPolls = latestPolls,
                    pollVotes = pollVotes,
                    isPollSubmitting = isPollSubmitting,
                    latestJournalPosts = latestJournalPosts,
                    isSubmitting = isSubmitting,
                    onApproveEnrollment = { req, done -> viewModel.approveEnrollmentRequest(req, done) },
                    onRejectEnrollment = { req, reason, done -> viewModel.rejectEnrollmentRequest(req, reason, done) },
                    onCheckIn = { viewModel.checkIn(it) },
                    onOpenCourse = onOpenCourse,
                    onOpenCourseTab = onOpenCourseTab,
                    onOpenAttendanceHub = onOpenAttendanceHub,
                    onOpenEvent = onOpenEvent,
                    onOpenAllEvents = onOpenAllEvents,
                    onCastPollVote = onCastPollVote,
                    onSharePoll = onSharePoll,
                    onTogglePollBookmark = onTogglePollBookmark,
                    onOpenJournalPost = onOpenJournalPost,
                    onToggleJournalBookmark = onToggleJournalBookmark,
                    onOpenAllJournal = onOpenAllJournal
                )
                UserRole.ORGANISATION -> OrganisationDashboardView(
                    userProfile = activeProfile,
                    courses = enrolledCourses,
                    organizations = organizations,
                    enrollmentRequests = enrollmentRequests,
                    allEnrollmentRequests = allEnrollmentRequests,
                    orgJoinRequests = orgJoinRequests,
                    courseDonations = courseDonations,
                    orgMembers = orgMembers,
                    userProgressList = userProgressList,
                    assessments = assessments,
                    submissions = submissions,
                    attendanceRecords = attendanceRecords,
                    events = events,
                    liveEventsNow = liveEventsNow,
                    latestPolls = latestPolls,
                    pollVotes = pollVotes,
                    isPollSubmitting = isPollSubmitting,
                    latestJournalPosts = latestJournalPosts,
                    isSubmitting = isSubmitting,
                    onApproveEnrollment = { req, done -> viewModel.approveEnrollmentRequest(req, done) },
                    onRejectEnrollment = { req, reason, done -> viewModel.rejectEnrollmentRequest(req, reason, done) },
                    onCheckIn = { viewModel.checkIn(it) },
                    onOpenCourse = onOpenCourse,
                    onOpenCourseTab = onOpenCourseTab,
                    onOpenAttendanceHub = onOpenAttendanceHub,
                    onOpenEvent = onOpenEvent,
                    onOpenAllEvents = onOpenAllEvents,
                    onCastPollVote = onCastPollVote,
                    onSharePoll = onSharePoll,
                    onTogglePollBookmark = onTogglePollBookmark,
                    onOpenJournalPost = onOpenJournalPost,
                    onToggleJournalBookmark = onToggleJournalBookmark,
                    onOpenAllJournal = onOpenAllJournal
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
fun MetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = value,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )

            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AgendaEventCard(
    event: ScheduleEvent,
    courseTitle: String? = null,
    onCheckIn: () -> Unit
) {
    val context = LocalContext.current

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agenda_event_card_${event.id}"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${event.date} • ${event.time} (${event.durationMins}m)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = BackpackPrimaryBlue
                        )
                        if (event.isActive) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = BackpackStatusGreen.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "LIVE NOW",
                                    color = BackpackStatusGreen,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = event.title,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    if (!courseTitle.isNullOrBlank()) {
                        Text(
                            text = courseTitle,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (event.isCheckedIn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Checked In",
                            tint = BackpackStatusGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Present",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = BackpackStatusGreen
                        )
                    }
                } else {
                    val view = androidx.compose.ui.platform.LocalView.current
                    OutlinedButton(
                        onClick = {
                            com.example.core.ui.BackpackHaptics.confirm(view)
                            onCheckIn()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("agenda_checkin_button_${event.id}"),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Check In", fontSize = 12.sp)
                    }
                }
            }

            val prefs = LocalAppPreferences.current
            val reminderKey = "sched_${event.id}"
            val isReminderSet = reminderKey in prefs.reminderIds
            var reminderFeedback by remember { mutableStateOf<String?>(null) }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                event.meetingUrl?.ifBlank { null }?.let { url ->
                    OutlinedButton(
                        onClick = { WebPortalLauncher.openUrlInBrowser(context, url) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (event.isActive) "Join Live Class" else "Open Link",
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = {
                        val (_, msg) = StudyReminderScheduler.toggleReminder(
                            context = context,
                            reminderId = reminderKey,
                            title = event.title,
                            dateStr = event.date,
                            timeStr = event.time,
                            destination = "dashboard"
                        )
                        reminderFeedback = msg
                    },
                    modifier = Modifier.testTag("agenda_reminder_btn_${event.id}")
                ) {
                    Icon(
                        imageVector = if (isReminderSet) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = if (isReminderSet) "Cancel Study Reminder" else "Remind Me 15 Min Before",
                        tint = if (isReminderSet) BackpackStatusOrange else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = { CalendarAndShareHelper.addScheduleClassToCalendar(context, event, courseTitle) },
                    modifier = Modifier.testTag("agenda_calendar_btn_${event.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.EventAvailable,
                        contentDescription = "Add Class to Calendar",
                        tint = BackpackPrimaryBlue
                    )
                }

                IconButton(
                    onClick = { CalendarAndShareHelper.shareScheduleClass(context, event, courseTitle) },
                    modifier = Modifier.testTag("agenda_share_btn_${event.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share Class",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            reminderFeedback?.let { note ->
                Text(
                    text = note,
                    fontSize = 11.sp,
                    color = BackpackPrimaryBlue,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}
