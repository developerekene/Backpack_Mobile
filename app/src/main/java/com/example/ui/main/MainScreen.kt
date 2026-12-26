package com.example.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.preferences.AppPreferencesStore
import com.example.core.preferences.AppUserPreferences
import com.example.core.ui.AppPreferencesSheet
import com.example.core.ui.GlobalSearchOverlay
import com.example.core.ui.OfflineStatusBanner
import com.example.data.model.*
import com.example.ui.accessibility.AccessibilityMenuScreen
import com.example.ui.attendance.AttendanceHubScreen
import com.example.ui.courses.CoursesScreen
import com.example.ui.courses.CoursesViewModel
import com.example.ui.events.EventsScreen
import com.example.ui.events.EventsViewModel
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.journal.JournalScreen
import com.example.ui.journal.JournalViewModel
import com.example.ui.live.HostOngoingCallBanner
import com.example.ui.live.IncomingLiveCallModal
import com.example.ui.live.LiveCallGreenRoomDialog
import com.example.ui.live.LiveCallInAppPipOverlay
import com.example.ui.live.LiveCallScreen
import com.example.ui.live.LiveCallUiState
import com.example.ui.live.LiveCallViewModel
import com.example.ui.live.WaitingRoomAcceptedPrompt
import com.example.ui.notifications.EventReminderWatcherEffect
import com.example.ui.notifications.NotificationsScreen
import com.example.ui.profile.ProfileAlertsScreen
import com.example.ui.profile.ProfileAlertsViewModel
import com.example.ui.progress.ProgressScreen
import com.example.ui.progress.ProgressViewModel
import com.example.ui.submissions.SubmissionsReviewScreen
import com.example.ui.submissions.SubmissionsViewModel
import com.example.core.deeplink.DeepLinkTarget
import com.example.core.offline.OfflineArticleItem
import kotlinx.coroutines.launch
import com.example.core.offline.OfflineReadingCache
import com.example.core.widget.BackpackNextUpWidgetProvider
import com.example.ui.bookmarks.SavedBookmarksScreen
import com.example.ui.courses.AddCourseScreen
import com.example.ui.launchbox.LaunchBoxScreen
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.util.WebPortalLauncher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    homeViewModel: HomeViewModel,
    coursesViewModel: CoursesViewModel,
    captureViewModel: com.example.ui.capture.CaptureViewModel,
    profileAlertsViewModel: ProfileAlertsViewModel,
    progressViewModel: ProgressViewModel,
    submissionsViewModel: SubmissionsViewModel,
    eventsViewModel: EventsViewModel,
    journalViewModel: JournalViewModel,
    pollsViewModel: com.example.ui.polls.PollsViewModel,
    liveCallViewModel: LiveCallViewModel,
    userProfile: UserProfile?,
    isDarkMode: Boolean,
    isOnline: Boolean = true,
    preferences: AppUserPreferences = AppUserPreferences(),
    preferencesStore: AppPreferencesStore? = null,
    isInPipMode: Boolean = false,
    expandLiveCallTick: Int = 0,
    onToggleTheme: () -> Unit,
    onActiveLiveCallChanged: (active: Boolean, micEnabled: Boolean) -> Unit = { _, _ -> },
    onPipSourceRectChanged: (android.graphics.Rect?) -> Unit = {},
    onSuppressNextAutoPip: () -> Unit = {},
    onEnterPip: (() -> Unit)? = null,
    initialDestination: String? = null,
    onDestinationHandled: () -> Unit = {},
    pendingDeepLink: DeepLinkTarget? = null,
    onDeepLinkHandled: () -> Unit = {},
    pendingAcceptedCall: IncomingCallInfo? = null,
    onAcceptedCallHandled: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val role = userProfile?.userRole ?: UserRole.STUDENT
    val uid = userProfile?.userId.orEmpty()

    var hasRequestedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )

    LaunchedEffect(Unit) {
        preferencesStore?.recordTodayStudyActivity()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasRequestedNotificationPermission) {
            val alreadyGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            hasRequestedNotificationPermission = true
            if (!alreadyGranted) {
                runCatching {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    val tabs = remember {
        listOf(
            NavTab("Dashboard", Icons.Filled.SpaceDashboard, Icons.Outlined.SpaceDashboard, 0),
            NavTab("Courses", Icons.Filled.School, Icons.Outlined.School, 1),
            NavTab("Events", Icons.Filled.Event, Icons.Outlined.Event, 2),
            NavTab("Journal", Icons.Filled.MenuBook, Icons.Outlined.MenuBook, 3)
        )
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var currentSubScreen by rememberSaveable { mutableStateOf<String?>(null) } // "profile", "attendance", "notifications", "accessibility"
    var showHamburgerDrawer by rememberSaveable { mutableStateOf(false) }
    var showGlobalSearch by rememberSaveable { mutableStateOf(false) }
    var showPreferencesSheet by rememberSaveable { mutableStateOf(false) }
    var pendingGreenRoomCall by remember { mutableStateOf<LiveCallSession?>(null) }
    var activeLiveCall by remember { mutableStateOf<LiveCallSession?>(null) }
    var isCallMinimizedInApp by rememberSaveable { mutableStateOf(false) }
    var activeCallInitialMicOn by remember { mutableStateOf(preferences.defaultJoinMicOn) }
    var activeCallInitialCamOn by remember { mutableStateOf(preferences.defaultJoinCamOn) }
    var dismissedCallKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingOpenEventId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingOpenPostId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingOpenPollId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingOpenCourseId by rememberSaveable { mutableStateOf<String?>(null) }

    val liveCallUiState by liveCallViewModel.uiState.collectAsStateWithLifecycle()
    val liveCallMicEnabled by liveCallViewModel.isMicEnabled.collectAsStateWithLifecycle()

    LaunchedEffect(activeLiveCall, liveCallMicEnabled) {
        onActiveLiveCallChanged(activeLiveCall != null, liveCallMicEnabled)
        if (activeLiveCall == null) {
            isCallMinimizedInApp = false
        }
    }

    // Hoisted call-ended lifecycle so ending from In-App PiP, System PiP, or notification always cleans up
    LaunchedEffect(liveCallUiState) {
        if (liveCallUiState is LiveCallUiState.Ended && activeLiveCall != null) {
            liveCallViewModel.resetState()
            activeLiveCall = null
            isCallMinimizedInApp = false
        }
    }

    // Tapping the ongoing call notification expands the live call back to full screen
    LaunchedEffect(expandLiveCallTick) {
        if (expandLiveCallTick > 0 && activeLiveCall != null) {
            isCallMinimizedInApp = false
        }
    }

    LaunchedEffect(initialDestination) {
        if (!initialDestination.isNullOrBlank()) {
            if (activeLiveCall != null) {
                isCallMinimizedInApp = true
            }
            when (initialDestination.lowercase()) {
                "dashboard", "home" -> {
                    currentSubScreen = null
                    selectedTab = 0
                }
                "courses" -> {
                    currentSubScreen = null
                    coursesViewModel.clearSelectedCourse()
                    selectedTab = 1
                }
                "events", "event" -> {
                    currentSubScreen = null
                    selectedTab = 2
                }
                "journal", "blog" -> {
                    currentSubScreen = null
                    selectedTab = 3
                }
                "polls", "poll" -> {
                    currentSubScreen = "polls"
                }
                else -> {
                    currentSubScreen = initialDestination
                }
            }
            onDestinationHandled()
        }
    }

    LaunchedEffect(pendingDeepLink) {
        val target = pendingDeepLink ?: return@LaunchedEffect
        if (activeLiveCall != null) {
            isCallMinimizedInApp = true
        }
        when (target.destination) {
            "polls" -> {
                pendingOpenPollId = target.itemId
                currentSubScreen = "polls"
            }
            "events" -> {
                currentSubScreen = null
                pendingOpenEventId = target.itemId
                selectedTab = 2
            }
            "journal" -> {
                currentSubScreen = null
                pendingOpenPostId = target.itemId
                selectedTab = 3
            }
            "courses" -> {
                currentSubScreen = null
                if (!target.itemId.isNullOrBlank()) {
                    pendingOpenCourseId = target.itemId
                } else {
                    coursesViewModel.clearSelectedCourse()
                }
                selectedTab = 1
            }
            "add_course" -> currentSubScreen = "add_course"
            "launch_box" -> currentSubScreen = "launch_box"
            "attendance", "profile", "notifications", "accessibility" -> currentSubScreen = target.destination
            else -> {
                currentSubScreen = null
                selectedTab = 0
            }
        }
        onDeepLinkHandled()
    }

    BackHandler(enabled = showHamburgerDrawer) {
        showHamburgerDrawer = false
    }

    BackHandler(
        enabled = currentSubScreen != null &&
            !showHamburgerDrawer &&
            (activeLiveCall == null || isCallMinimizedInApp)
    ) {
        currentSubScreen = null
    }

    // Pressing Back from the root screen while minimized in In-App PiP enters System PiP
    // instead of exiting the Activity and disconnecting the active live call.
    BackHandler(
        enabled = activeLiveCall != null &&
            isCallMinimizedInApp &&
            currentSubScreen == null &&
            !showHamburgerDrawer &&
            !showGlobalSearch &&
            !showPreferencesSheet &&
            onEnterPip != null
    ) {
        onEnterPip?.invoke()
    }

    val unreadCount by profileAlertsViewModel.unreadCount.collectAsStateWithLifecycle()
    val allScheduleEvents by homeViewModel.allScheduleEvents.collectAsStateWithLifecycle()
    val allCourses by homeViewModel.allCourses.collectAsStateWithLifecycle()
    val roleCourses by homeViewModel.courses.collectAsStateWithLifecycle()
    val organizations by homeViewModel.organizations.collectAsStateWithLifecycle()
    val enrollmentRequests by homeViewModel.enrollmentRequests.collectAsStateWithLifecycle()
    val allEnrollmentRequests by homeViewModel.allEnrollmentRequests.collectAsStateWithLifecycle()
    val orgMembers by homeViewModel.orgMembers.collectAsStateWithLifecycle()
    val allOrgMembers by homeViewModel.allOrgMembers.collectAsStateWithLifecycle()
    val directoryUsers by homeViewModel.directoryUsers.collectAsStateWithLifecycle()
    val visibleAppEvents by eventsViewModel.visibleEvents.collectAsStateWithLifecycle()
    val visibleJournalPosts by journalViewModel.visiblePosts.collectAsStateWithLifecycle()
    val visiblePolls by pollsViewModel.visiblePolls.collectAsStateWithLifecycle()
    val myPollVotes by pollsViewModel.myVotes.collectAsStateWithLifecycle()
    val isPollSubmitting by pollsViewModel.isSubmitting.collectAsStateWithLifecycle()

    val callInScope = rememberCoroutineScope()
    var incomingDirectCallIns by remember {
        mutableStateOf<List<com.example.data.repository.LiveCallInRecord>>(emptyList())
    }
    LaunchedEffect(uid, userProfile?.email) {
        if (uid.isBlank()) {
            incomingDirectCallIns = emptyList()
            return@LaunchedEffect
        }
        com.example.data.repository.LiveCallInClient
            .observeIncomingCallIns(uid, userProfile?.email)
            .collect { records ->
                incomingDirectCallIns = records
            }
    }

    LaunchedEffect(pendingOpenCourseId, allCourses) {
        val cid = pendingOpenCourseId ?: return@LaunchedEffect
        val matched = allCourses.firstOrNull { it.id == cid }
        if (matched != null) {
            coursesViewModel.selectCourse(matched)
            selectedTab = 1
            pendingOpenCourseId = null
        }
    }

    val liveEventsNow = remember(visibleAppEvents) {
        visibleAppEvents.filter { it.liveSessionActive }
    }
    val latestPolls = remember(visiblePolls) {
        visiblePolls.sortedByDescending { it.createdAt }.take(3)
    }
    val latestPublishedJournalPosts = remember(visibleJournalPosts) {
        visibleJournalPosts
            .filter { it.isApproved || it.approvalStatus.isBlank() }
            .sortedByDescending { it.createdAt }
            .take(3)
    }

    // Sync the highest-priority live or upcoming session to the Home Screen Android Widget
    LaunchedEffect(liveEventsNow, allScheduleEvents, visibleAppEvents) {
        val liveEvt = liveEventsNow.firstOrNull()
        val liveClass = allScheduleEvents.firstOrNull { LiveClassHelpers.isScheduleEventLiveActive(it) }
        val nextSched = allScheduleEvents.firstOrNull()
        val nextEvt = visibleAppEvents.firstOrNull()

        when {
            liveEvt != null -> BackpackNextUpWidgetProvider.syncNextUp(
                context = context,
                badge = "LIVE EVENT NOW",
                status = "JOIN LIVE",
                title = liveEvt.title,
                subtitle = "Hosted by ${liveEvt.orgName?.ifBlank { null } ?: "Backpack"}"
            )
            liveClass != null -> BackpackNextUpWidgetProvider.syncNextUp(
                context = context,
                badge = "LIVE CLASS NOW",
                status = "IN PROGRESS",
                title = liveClass.title.ifBlank { "Live Classroom" },
                subtitle = listOfNotNull(
                    liveClass.time.ifBlank { null },
                    liveClass.endTime?.ifBlank { null }
                ).joinToString(" – ").ifBlank { "Live class in progress" }
            )
            nextSched != null -> BackpackNextUpWidgetProvider.syncNextUp(
                context = context,
                badge = "UPCOMING CLASS",
                status = nextSched.date.take(10).ifBlank { "SCHEDULED" },
                title = nextSched.title.ifBlank { "Scheduled Class" },
                subtitle = listOfNotNull(
                    nextSched.time.ifBlank { null },
                    nextSched.endTime?.ifBlank { null }
                ).joinToString(" – ").ifBlank { "Tap to view class timetable" }
            )
            nextEvt != null -> BackpackNextUpWidgetProvider.syncNextUp(
                context = context,
                badge = "UPCOMING EVENT",
                status = nextEvt.date.take(10).ifBlank { "EVENT" },
                title = nextEvt.title,
                subtitle = (nextEvt.startTime?.ifBlank { null } ?: nextEvt.time.ifBlank { null })
                    ?: "Tap to view event details"
            )
            else -> BackpackNextUpWidgetProvider.syncNextUp(
                context = context,
                badge = "BACKPACK NEXT UP",
                status = "READY",
                title = "Stay on track today",
                subtitle = "Open Backpack for classes, events & polls"
            )
        }
    }

    // Exact Web parity (`IncomingLiveClassCallModal.tsx`): student enrolled/added course IDs
    val myStudentCourseIds = remember(uid, userProfile?.email, enrollmentRequests, orgMembers, allCourses) {
        val ids = mutableSetOf<String>()
        if (uid.isBlank()) return@remember ids
        enrollmentRequests.forEach { req ->
            if (req.userId == uid && req.status == "approved" && req.courseId.isNotBlank()) {
                ids.add(req.courseId)
            }
        }
        val myEmail = userProfile?.email?.lowercase()?.trim().orEmpty()
        orgMembers.forEach { member ->
            val isMe = member.userId == uid || member.id == uid ||
                (myEmail.isNotBlank() && member.email.lowercase().trim() == myEmail)
            if (isMe && member.status != "invited") {
                ids.addAll(member.courseIds)
                if (member.role == "student" && member.orgId.isNotBlank()) {
                    allCourses.forEach { c ->
                        if (c.orgId == member.orgId || "org_${c.orgId}" == member.orgId || c.orgId == "org_${member.orgId}") {
                            ids.add(c.id)
                        }
                    }
                }
            }
        }
        ids
    }

    val globalDismissedCallKeys by com.example.util.IncomingCallNotificationManager.dismissedCallKeys.collectAsStateWithLifecycle()
    val isIncomingCallActivityOpen by com.example.util.IncomingCallNotificationManager.isIncomingCallActivityOpen.collectAsStateWithLifecycle()
    val isMainActivityResumed by com.example.util.IncomingCallNotificationManager.isMainActivityResumed.collectAsStateWithLifecycle()
    val effectiveDismissedCallKeys = remember(dismissedCallKeys, globalDismissedCallKeys) {
        dismissedCallKeys + globalDismissedCallKeys
    }

    // Exact Web parity (`IncomingLiveClassCallModal.tsx`):
    // 1) Highest priority: Direct Call-In from a live host/moderator (rings all roles: student, instructor, org).
    // 2) Broadcast live class ring for enrolled students (organisations & class hosts never get rung).
    val incomingCall: IncomingCallInfo? = remember(
        activeLiveCall,
        role,
        uid,
        incomingDirectCallIns,
        myStudentCourseIds,
        allCourses,
        allScheduleEvents,
        organizations,
        effectiveDismissedCallKeys
    ) {
        if (activeLiveCall != null) return@remember null

        val nowMs = System.currentTimeMillis()
        for (direct in incomingDirectCallIns) {
            if (!com.example.data.repository.LiveCallInClient.isCallInStillRinging(direct, nowMs)) continue
            if (direct.callerId == uid) continue
            val directKey = "callin_${direct.id}"
            if (directKey in effectiveDismissedCallKeys || direct.id in effectiveDismissedCallKeys) continue
            val treatAsNativeEventCall = direct.isEventCall ||
                !direct.eventId.isNullOrBlank() ||
                direct.courseId.isNullOrBlank()
            return@remember IncomingCallInfo(
                callKey = directKey,
                title = direct.sessionTitle.ifBlank { "Live Session" },
                hostName = direct.callerName.ifBlank { "Session Host" },
                orgName = if (direct.callerRole.equals("moderator", ignoreCase = true)) {
                    "Moderator is calling you in"
                } else {
                    "Host is calling you in"
                },
                isEventCall = treatAsNativeEventCall,
                courseId = direct.courseId,
                eventId = direct.eventId,
                roomName = direct.room,
                callInId = direct.id,
                callInNote = direct.note,
                callerRole = direct.callerRole,
                expiresAtMs = direct.expiresAt,
                joinUrl = direct.joinUrl
            )
        }

        if (role == UserRole.ORGANISATION) return@remember null

        for (sched in allScheduleEvents) {
            if (!LiveClassHelpers.isScheduleEventLiveActive(sched)) continue
            if (sched.courseId !in myStudentCourseIds) continue
            val course = allCourses.firstOrNull { it.id == sched.courseId } ?: continue
            // Never ring the instructor/creator/org who started the class
            if (course.instructorId == uid ||
                course.createdBy == uid ||
                course.orgId == uid ||
                course.orgId == "org_$uid"
            ) {
                continue
            }
            val callKey = "${sched.id}_${sched.updatedAt ?: ""}"
            if (callKey in effectiveDismissedCallKeys || sched.id in effectiveDismissedCallKeys) continue

            val org = organizations.firstOrNull { o ->
                o.id == course.orgId || "org_${o.id}" == course.orgId || o.id == "org_${course.orgId}"
            }
            return@remember IncomingCallInfo(
                callKey = callKey,
                title = sched.title.ifBlank { course.title },
                hostName = course.instructorName?.ifBlank { null } ?: "Course Instructor",
                orgName = org?.name,
                isEventCall = false,
                courseId = sched.courseId,
                scheduleEventId = sched.id,
                roomName = LiveClassHelpers.getLiveClassRoomName(sched, sched.courseId)
            )
        }
        null
    }

    fun handleAcceptIncomingCall(call: IncomingCallInfo) {
        dismissedCallKeys = dismissedCallKeys + call.callKey
        com.example.util.IncomingCallNotificationManager.markCallDismissed(call.callKey)
        call.callInId?.takeIf { it.isNotBlank() }?.let {
            com.example.util.IncomingCallNotificationManager.markCallDismissed(it)
        }
        com.example.util.IncomingCallNotificationManager.cancelIncomingCall(context, call.callKey)
        val directCallInId = call.callInId
        if (!directCallInId.isNullOrBlank()) {
            incomingDirectCallIns = incomingDirectCallIns.filterNot { it.id == directCallInId }
            callInScope.launch {
                com.example.data.repository.LiveCallInClient.respondToLiveCallIn(
                    callInId = directCallInId,
                    roomName = call.roomName,
                    status = "accepted",
                    courseId = call.courseId,
                    eventId = call.eventId,
                    senderId = uid
                )
            }
        }
        if (call.isEventCall && (!call.eventId.isNullOrBlank() || !directCallInId.isNullOrBlank())) {
            val resolvedName = userProfile?.name?.trim()?.ifBlank { null }
                ?: userProfile?.displayName?.trim()?.ifBlank { null }
                ?: userProfile?.email?.substringBefore("@")?.trim()?.ifBlank { null }
                ?: "Backpack User"
            isCallMinimizedInApp = false
            activeLiveCall = LiveCallSession(
                roomName = call.roomName,
                title = call.title,
                subtitle = call.orgName.orEmpty(),
                isHost = false,
                courseId = call.courseId,
                eventId = call.eventId,
                scheduleEventId = call.scheduleEventId,
                participantName = resolvedName,
                userId = uid,
                userRole = role.technicalRole,
                callInId = directCallInId
            )
        } else if (!directCallInId.isNullOrBlank() && !call.joinUrl.isNullOrBlank()) {
            // Direct call-in to a Web Live Class — preserve mobile Live Class restriction with pre-admitted callInId
            WebPortalLauncher.openRelativePathInBrowser(
                context = context,
                relativePath = call.joinUrl
            )
        } else if (!call.courseId.isNullOrBlank()) {
            // Live Class is hosted on the Backpack Web App — redirect directly
            WebPortalLauncher.openLiveClassInBrowser(
                context = context,
                courseId = call.courseId,
                scheduleEventId = call.scheduleEventId,
                callInId = directCallInId
            )
        } else if (!call.joinUrl.isNullOrBlank()) {
            WebPortalLauncher.openRelativePathInBrowser(
                context = context,
                relativePath = call.joinUrl
            )
        } else {
            val resolvedName = userProfile?.name?.trim()?.ifBlank { null }
                ?: userProfile?.displayName?.trim()?.ifBlank { null }
                ?: userProfile?.email?.substringBefore("@")?.trim()?.ifBlank { null }
                ?: "Backpack User"
            isCallMinimizedInApp = false
            activeLiveCall = LiveCallSession(
                roomName = call.roomName,
                title = call.title,
                subtitle = call.orgName.orEmpty(),
                isHost = false,
                courseId = call.courseId,
                eventId = call.eventId,
                scheduleEventId = call.scheduleEventId,
                participantName = resolvedName,
                userId = uid,
                userRole = role.technicalRole,
                callInId = directCallInId
            )
        }
    }

    // Connect immediately when the user taps "Answer" on a full-screen CallStyle notification or IncomingCallActivity
    LaunchedEffect(pendingAcceptedCall?.callKey) {
        val accepted = pendingAcceptedCall ?: return@LaunchedEffect
        handleAcceptIncomingCall(accepted)
        onAcceptedCallHandled()
    }

    // Post native Teams / Google Meet full-screen CallStyle notification whenever an incoming call
    // arrives while the app is backgrounded or the screen is off/locked; cancel it if the call ends.
    var lastNotifiedIncomingCallKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(incomingCall?.callKey, isMainActivityResumed) {
        val call = incomingCall
        if (call == null) {
            lastNotifiedIncomingCallKey?.let { prevKey ->
                com.example.util.IncomingCallNotificationManager.cancelIncomingCall(context, prevKey)
            }
            lastNotifiedIncomingCallKey = null
            return@LaunchedEffect
        }
        val activelyVisible = com.example.util.IncomingCallNotificationManager.isAppActivelyVisibleToUser(context)
        if (!activelyVisible) {
            lastNotifiedIncomingCallKey = call.callKey
            com.example.util.IncomingCallNotificationManager.showIncomingCallNotification(context, call)
        } else if (lastNotifiedIncomingCallKey == call.callKey && !isIncomingCallActivityOpen) {
            // User brought Backpack back to foreground while ringing; hand off cleanly to in-app full-screen modal
            com.example.util.IncomingCallNotificationManager.cancelIncomingCall(context, call.callKey)
            lastNotifiedIncomingCallKey = null
        }
    }

    // Exact Web parity: Host Ongoing Call Banner for instructors/organizations with an active live session
    val hostOngoingCall: HostOngoingCallInfo? = remember(
        activeLiveCall,
        role,
        uid,
        userProfile,
        allCourses,
        allScheduleEvents,
        visibleAppEvents,
        organizations,
        orgMembers
    ) {
        if (activeLiveCall != null || role == UserRole.STUDENT) return@remember null
        for (sched in allScheduleEvents) {
            if (!LiveClassHelpers.isScheduleEventLiveActive(sched)) continue
            val course = allCourses.firstOrNull { it.id == sched.courseId } ?: continue
            val isCourseHost = EventScheduleHelpers.canManageCourse(course, userProfile, organizations, orgMembers)
            if (isCourseHost) {
                return@remember HostOngoingCallInfo(
                    title = sched.title.ifBlank { course.title },
                    subtitle = course.title,
                    courseId = sched.courseId,
                    scheduleEventId = sched.id,
                    roomName = LiveClassHelpers.getLiveClassRoomName(sched, sched.courseId)
                )
            }
        }
        val activeHostEvent = visibleAppEvents.firstOrNull { evt ->
            evt.liveSessionActive && LiveClassHelpers.isEventOrganizer(evt, userProfile, organizations)
        }
        if (activeHostEvent != null) {
            return@remember HostOngoingCallInfo(
                title = activeHostEvent.title,
                subtitle = activeHostEvent.orgName.orEmpty(),
                courseId = activeHostEvent.courseId,
                eventId = activeHostEvent.id,
                roomName = LiveClassHelpers.getEventRoomName(activeHostEvent)
            )
        }
        null
    }

    // Hoist host-ended-event auto-exit so non-host participants also exit cleanly when minimized in PiP
    val activeCallMatchedEvent = remember(visibleAppEvents, activeLiveCall?.eventId) {
        activeLiveCall?.eventId?.let { eid -> visibleAppEvents.firstOrNull { it.id == eid } }
    }
    LaunchedEffect(activeCallMatchedEvent?.liveSessionActive, activeLiveCall?.isHost, liveCallUiState) {
        val current = activeLiveCall ?: return@LaunchedEffect
        if (!current.isHost && activeCallMatchedEvent != null && !activeCallMatchedEvent.liveSessionActive) {
            if (liveCallUiState is LiveCallUiState.Connected || liveCallUiState is LiveCallUiState.Connecting) {
                liveCallViewModel.leaveCall()
            }
        }
    }

    // Full-screen Live Event Audio/Video + Screen Sharing Call Screen (and System PiP stage when outside app)
    activeLiveCall?.let { callSession ->
        if (!isCallMinimizedInApp || isInPipMode) {
            val matchedSchedOwner = remember(allScheduleEvents, callSession.scheduleEventId) {
                callSession.scheduleEventId?.let { sid ->
                    allScheduleEvents.firstOrNull { it.id == sid }?.ownerDocId
                }
            }
            LiveCallScreen(
                session = callSession,
                viewModel = liveCallViewModel,
                activeEvent = activeCallMatchedEvent,
                scheduleOwnerDocId = matchedSchedOwner,
                pollsViewModel = pollsViewModel,
                initialMicOn = activeCallInitialMicOn,
                initialCamOn = activeCallInitialCamOn,
                isInPipMode = isInPipMode,
                onEnterPip = onEnterPip,
                onPipSourceRectChanged = onPipSourceRectChanged,
                onSuppressNextAutoPip = onSuppressNextAutoPip,
                onMinimizeToInAppPip = { isCallMinimizedInApp = true },
                onAdmitWaitingUser = { evt, targetUid -> eventsViewModel.admitWaitingUser(evt, targetUid) },
                onAdmitAllWaiting = { evt -> eventsViewModel.admitAllWaitingUsers(evt) },
                onRejectWaitingUser = { evt, targetUid -> eventsViewModel.rejectWaitingUser(evt, targetUid) },
                directoryUsers = directoryUsers,
                allCourses = allCourses,
                organizations = organizations,
                enrollmentRequests = allEnrollmentRequests,
                orgMembers = allOrgMembers,
                onExitCall = {
                    activeLiveCall = null
                    isCallMinimizedInApp = false
                }
            )
            return
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Sub-screen routing OR primary Scaffold
        when (currentSubScreen) {
            "profile" -> {
                ProfileAlertsScreen(
                    viewModel = profileAlertsViewModel,
                    userProfile = userProfile,
                    onSignOut = onSignOut,
                    onNavigateBack = { currentSubScreen = null }
                )
            }
            "attendance" -> {
                AttendanceHubScreen(
                    homeViewModel = homeViewModel,
                    userProfile = userProfile,
                    onOpenCourseRollCall = { course ->
                        currentSubScreen = null
                        coursesViewModel.selectCourse(course, "Roll Call")
                        selectedTab = 1
                    },
                    onNavigateBack = { currentSubScreen = null }
                )
            }
            "notifications" -> {
                NotificationsScreen(
                    viewModel = profileAlertsViewModel,
                    userProfile = userProfile,
                    onNavigateBack = { currentSubScreen = null },
                    onNavigateLink = { linkUrl, courseId ->
                        val url = linkUrl?.trim().orEmpty()
                        val cleanPath = url.substringBefore("?").substringBefore("#").lowercase()
                        when {
                            cleanPath.startsWith("/events") || cleanPath.startsWith("/event") -> {
                                val evtId = url.substringBefore("?").substringBefore("#")
                                    .split("/").getOrNull(2)?.takeIf { it.isNotBlank() }
                                currentSubScreen = null
                                pendingOpenEventId = evtId
                                selectedTab = 2
                            }
                            cleanPath.startsWith("/polls") || cleanPath.startsWith("/poll") -> {
                                val pId = url.substringBefore("?").substringBefore("#")
                                    .split("/").getOrNull(2)?.takeIf { it.isNotBlank() }
                                pendingOpenPollId = pId
                                currentSubScreen = "polls"
                            }
                            cleanPath.startsWith("/blog") || cleanPath.startsWith("/journal") -> {
                                val postId = url.substringBefore("?").substringBefore("#")
                                    .split("/").getOrNull(2)?.takeIf { it.isNotBlank() }
                                currentSubScreen = null
                                pendingOpenPostId = postId
                                selectedTab = 3
                            }
                            cleanPath.startsWith("/attendance") -> {
                                currentSubScreen = "attendance"
                            }
                            cleanPath.startsWith("/profile") -> {
                                currentSubScreen = "profile"
                            }
                            cleanPath.startsWith("/accessibility") -> {
                                currentSubScreen = "accessibility"
                            }
                            cleanPath.startsWith("/course/") || !courseId.isNullOrBlank() -> {
                                val resolvedCid = courseId?.ifBlank { null }
                                    ?: url.substringBefore("?").substringBefore("#")
                                        .split("/").getOrNull(2)?.takeIf { it.isNotBlank() }
                                val tabParam = url.substringAfter("tab=", "").substringBefore("&").lowercase()
                                val matchedCourse = resolvedCid?.let { cid -> allCourses.firstOrNull { it.id == cid } }
                                currentSubScreen = null
                                if (matchedCourse != null) {
                                    val targetTab = when (tabParam) {
                                        "schedule", "timetable" -> "Timetable"
                                        "attendance", "rollcall" -> "Roll Call"
                                        "assessments", "grades" -> "Assessments"
                                        "materials" -> "Materials"
                                        else -> null
                                    }
                                    if (targetTab != null) {
                                        coursesViewModel.selectCourse(matchedCourse, targetTab)
                                    } else {
                                        coursesViewModel.selectCourse(matchedCourse)
                                    }
                                } else if (!resolvedCid.isNullOrBlank()) {
                                    pendingOpenCourseId = resolvedCid
                                }
                                selectedTab = 1
                            }
                            cleanPath.startsWith("/dashboard") -> {
                                currentSubScreen = null
                                selectedTab = 0
                            }
                            url.startsWith("http://") || url.startsWith("https://") -> {
                                WebPortalLauncher.openUrlInBrowser(context, url)
                            }
                            url.startsWith("/") -> {
                                WebPortalLauncher.openRelativePathInBrowser(context, url)
                            }
                            else -> {
                                currentSubScreen = null
                                selectedTab = 0
                            }
                        }
                    }
                )
            }
            "accessibility" -> {
                AccessibilityMenuScreen(
                    userProfile = userProfile,
                    preferences = preferences,
                    preferencesStore = preferencesStore,
                    profileAlertsViewModel = profileAlertsViewModel,
                    onNavigateBack = { currentSubScreen = null }
                )
            }
            "polls" -> {
                com.example.ui.polls.PollsScreen(
                    viewModel = pollsViewModel,
                    onNavigateBack = { currentSubScreen = null },
                    initialSelectedPollId = pendingOpenPollId,
                    onInitialPollHandled = { pendingOpenPollId = null }
                )
            }
            "add_course" -> {
                AddCourseScreen(
                    coursesViewModel = coursesViewModel,
                    userProfile = userProfile,
                    organizations = organizations,
                    orgMembers = allOrgMembers,
                    onNavigateBack = { currentSubScreen = null },
                    onCourseCreated = {
                        currentSubScreen = null
                        selectedTab = 1
                    }
                )
            }
            "launch_box" -> {
                LaunchBoxScreen(
                    onNavigateBack = { currentSubScreen = null }
                )
            }
            "saved_bookmarks" -> {
                var offlineRefreshTick by remember { mutableIntStateOf(0) }
                val offlineItems = remember(
                    offlineRefreshTick,
                    preferences.bookmarkedJournalIds,
                    preferences.bookmarkedCourseIds
                ) {
                    OfflineReadingCache.getAll(context)
                }
                SavedBookmarksScreen(
                    courses = allCourses,
                    journalPosts = visibleJournalPosts,
                    polls = visiblePolls,
                    appPrefs = preferences,
                    offlineItems = offlineItems,
                    onNavigateBack = { currentSubScreen = null },
                    onOpenCourse = { courseId ->
                        currentSubScreen = null
                        pendingOpenCourseId = courseId
                        selectedTab = 1
                    },
                    onOpenJournalPost = { postId ->
                        currentSubScreen = null
                        pendingOpenPostId = postId
                        selectedTab = 3
                    },
                    onOpenPoll = { pollId ->
                        pendingOpenPollId = pollId
                        currentSubScreen = "polls"
                    },
                    onRemoveJournalBookmark = { postId ->
                        preferencesStore?.toggleJournalBookmark(postId)
                        OfflineReadingCache.removeItem(context, postId, "journal")
                        offlineRefreshTick++
                    },
                    onRemoveCourseBookmark = { courseId ->
                        preferencesStore?.toggleCourseBookmark(courseId)
                        OfflineReadingCache.removeItem(context, courseId, "course")
                        offlineRefreshTick++
                    },
                    onRemovePollBookmark = { pollId ->
                        preferencesStore?.togglePollBookmark(pollId)
                    },
                    onRemoveOfflineItem = { id, type ->
                        OfflineReadingCache.removeItem(context, id, type)
                        offlineRefreshTick++
                    }
                )
            }
            else -> {
                val liveEventsCount = visibleAppEvents.count { it.liveSessionActive }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavigationRail = maxWidth >= 600.dp

                    Scaffold(
                        topBar = {
                            Column {
                                TopAppBar(
                                    title = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Image(
                                                painter = painterResource(id = R.drawable.ic_backpack_logo),
                                                contentDescription = "Logo",
                                                modifier = Modifier.size(28.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "BACKPACK",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp,
                                                letterSpacing = 1.sp
                                            )
                                        }
                                    },
                                    actions = {
                                        IconButton(
                                            onClick = { showGlobalSearch = true },
                                            modifier = Modifier.testTag("top_navbar_search_button")
                                        ) {
                                            Icon(imageVector = Icons.Default.Search, contentDescription = "Quick Search")
                                        }

                                        IconButton(
                                            onClick = { currentSubScreen = "notifications" },
                                            modifier = Modifier.testTag("top_navbar_notifications_button")
                                        ) {
                                            if (unreadCount > 0) {
                                                BadgedBox(badge = { Badge { Text("$unreadCount") } }) {
                                                    Icon(imageVector = Icons.Default.Notifications, contentDescription = "Notifications")
                                                }
                                            } else {
                                                Icon(imageVector = Icons.Default.Notifications, contentDescription = "Notifications")
                                            }
                                        }

                                        IconButton(
                                            onClick = { showHamburgerDrawer = true },
                                            modifier = Modifier.testTag("hamburger_menu_button")
                                        ) {
                                            Icon(imageVector = Icons.Default.Menu, contentDescription = "Open Menu")
                                        }
                                    },
                                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                                )
                                OfflineStatusBanner(isOnline = isOnline)
                            }
                        },
                        bottomBar = {
                            if (!useNavigationRail) {
                                BackpackBottomNavigationBar(
                                    tabs = tabs,
                                    selectedTab = selectedTab,
                                    liveEventsCount = liveEventsCount,
                                    isDarkMode = isDarkMode,
                                    onSelectTab = { tab ->
                                        if (tab.index == 1) {
                                            coursesViewModel.clearSelectedCourse()
                                        }
                                        selectedTab = tab.index
                                    }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (useNavigationRail) {
                                NavigationRail(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.testTag("adaptive_navigation_rail")
                                ) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    tabs.forEach { tab ->
                                        val isSelected = selectedTab == tab.index
                                        NavigationRailItem(
                                            selected = isSelected,
                                            onClick = {
                                                if (tab.index == 1) {
                                                    coursesViewModel.clearSelectedCourse()
                                                }
                                                selectedTab = tab.index
                                            },
                                            icon = {
                                                val iconVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon
                                                if (tab.index == 2 && liveEventsCount > 0) {
                                                    BadgedBox(badge = { Badge { Text("$liveEventsCount") } }) {
                                                        Icon(imageVector = iconVector, contentDescription = tab.label)
                                                    }
                                                } else {
                                                    Icon(imageVector = iconVector, contentDescription = tab.label)
                                                }
                                            },
                                            label = { Text(tab.label, fontSize = 11.sp) },
                                            colors = NavigationRailItemDefaults.colors(selectedIconColor = BackpackPrimaryBlue)
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 920.dp)
                                ) {
                                    when (selectedTab) {
                                        0 -> HomeScreen(
                                            viewModel = homeViewModel,
                                            userProfile = userProfile,
                                            isDarkMode = isDarkMode,
                                            onToggleTheme = onToggleTheme,
                                            onNavigateToCourses = {
                                                coursesViewModel.clearSelectedCourse()
                                                selectedTab = 1
                                            },
                                            onOpenCourse = { course ->
                                                coursesViewModel.selectCourse(course)
                                                selectedTab = 1
                                            },
                                            onOpenCourseTab = { course, tabLabel ->
                                                coursesViewModel.selectCourse(course, tabLabel)
                                                selectedTab = 1
                                            },
                                            onOpenAttendanceHub = {
                                                currentSubScreen = "attendance"
                                            },
                                            liveEventsNow = liveEventsNow,
                                            latestPolls = latestPolls,
                                            pollVotes = myPollVotes,
                                            isPollSubmitting = isPollSubmitting,
                                            latestJournalPosts = latestPublishedJournalPosts,
                                            onOpenEvent = { evt ->
                                                pendingOpenEventId = evt.id
                                                selectedTab = 2
                                            },
                                            onOpenAllEvents = {
                                                selectedTab = 2
                                            },
                                            onCastPollVote = { poll, optIds, rating ->
                                                pollsViewModel.castVote(poll, optIds, rating)
                                            },
                                            onSharePoll = { poll ->
                                                pollsViewModel.recordShare(poll.id)
                                                val shareText = "${poll.question}\n\nVote on Backpack Polls:\nhttps://backpack-edu.com/polls/${poll.id}"
                                                val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(android.content.Intent.EXTRA_SUBJECT, poll.question)
                                                    putExtra(android.content.Intent.EXTRA_TEXT, shareText)
                                                }
                                                runCatching {
                                                    context.startActivity(android.content.Intent.createChooser(sendIntent, "Share Poll"))
                                                }
                                            },
                                            onTogglePollBookmark = { poll ->
                                                preferencesStore?.togglePollBookmark(poll.id)
                                            },
                                            onOpenJournalPost = { post ->
                                                pendingOpenPostId = post.id
                                                selectedTab = 3
                                            },
                                            onToggleJournalBookmark = { post ->
                                                val wasSaved = post.id in preferences.bookmarkedJournalIds
                                                preferencesStore?.toggleJournalBookmark(post.id)
                                                if (!wasSaved) {
                                                    OfflineReadingCache.saveItem(
                                                        context,
                                                        OfflineArticleItem(
                                                            id = post.id,
                                                            type = "journal",
                                                            title = post.title?.ifBlank { null } ?: "Backpack Journal Story",
                                                            subtitle = "By ${post.authorName} • ${post.category ?: "General"}",
                                                            body = LiveClassHelpers.stripHtmlToPlainText(post.content),
                                                            savedAtMs = System.currentTimeMillis()
                                                        )
                                                    )
                                                } else {
                                                    OfflineReadingCache.removeItem(context, post.id, "journal")
                                                }
                                            },
                                            onOpenAllJournal = {
                                                selectedTab = 3
                                            },
                                            onUpdateWeeklyGoalMinutes = { mins ->
                                                preferencesStore?.setWeeklyGoalMinutes(mins)
                                            }
                                        )
                                        1 -> CoursesScreen(
                                            viewModel = coursesViewModel,
                                            userProfile = userProfile,
                                            onStartLiveClass = { course, existing ->
                                                WebPortalLauncher.openLiveClassInBrowser(context, course.id, existing?.id)
                                            },
                                            onJoinLiveCall = { session ->
                                                if (activeLiveCall?.roomName == session.roomName) {
                                                    isCallMinimizedInApp = false
                                                } else if (!session.eventId.isNullOrBlank()) {
                                                    pendingGreenRoomCall = session
                                                } else if (!session.courseId.isNullOrBlank()) {
                                                    WebPortalLauncher.openLiveClassInBrowser(context, session.courseId, session.scheduleEventId)
                                                }
                                            },
                                            onAddCourse = { currentSubScreen = "add_course" }
                                        )
                                        2 -> EventsScreen(
                                            viewModel = eventsViewModel,
                                            onJoinLiveCall = { session ->
                                                if (activeLiveCall?.roomName == session.roomName) {
                                                    isCallMinimizedInApp = false
                                                } else {
                                                    pendingGreenRoomCall = session
                                                }
                                            },
                                            onNavigateBack = { selectedTab = 0 },
                                            isEmbeddedTab = true,
                                            initialSelectedEventId = pendingOpenEventId,
                                            onInitialEventHandled = { pendingOpenEventId = null }
                                        )
                                        3 -> JournalScreen(
                                            viewModel = journalViewModel,
                                            onNavigateBack = { selectedTab = 0 },
                                            isEmbeddedTab = true,
                                            initialSelectedPostId = pendingOpenPostId,
                                            onInitialPostHandled = { pendingOpenPostId = null }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right-Sliding Hamburger Menu Modal Drawer
        AnimatedVisibility(
            visible = showHamburgerDrawer,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { it }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable { showHamburgerDrawer = false },
                contentAlignment = Alignment.CenterEnd
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.85f)
                        .widthIn(max = 320.dp)
                        .clickable(enabled = false) {},
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 16.dp
                ) {
                    val isStudentUser = role == UserRole.STUDENT
                    val isInstructorUser = role == UserRole.INSTRUCTOR
                    val isOrgUser = role == UserRole.ORGANISATION
                    val roleBadgeText = when (role) {
                        UserRole.ORGANISATION -> "Organization"
                        UserRole.INSTRUCTOR -> "Instructor"
                        UserRole.STUDENT -> "Student"
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_backpack_logo),
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Backpack", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            }
                            IconButton(onClick = { showHamburgerDrawer = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close Menu")
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                        // Scrollable Role-Specific Menu Body (Student / Instructor / Organization)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showHamburgerDrawer = false
                                        currentSubScreen = "profile"
                                    }
                                    .testTag("drawer_profile_header_card"),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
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
                                            text = userProfile?.name?.ifBlank { null } ?: "Backpack User",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                        Text(
                                            text = userProfile?.email ?: "user@backpack.edu",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Surface(
                                            color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.padding(top = 4.dp)
                                        ) {
                                            Text(
                                                text = roleBadgeText.uppercase(),
                                                color = BackpackPrimaryBlue,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = "Open Profile",
                                        tint = BackpackPrimaryBlue
                                    )
                                }
                            }

                            // All roles: Profile
                            NavigationMenuItem(
                                icon = Icons.Default.Person,
                                label = "Profile",
                                testTag = "drawer_profile_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    currentSubScreen = "profile"
                                }
                            )

                            // All roles: Attendance Hub (Web /attendance -> AttendancePage.tsx)
                            NavigationMenuItem(
                                icon = Icons.Default.Timer,
                                label = "Attendance",
                                testTag = "drawer_attendance_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    currentSubScreen = "attendance"
                                }
                            )

                            // All roles: Polls (Web /polls -> Polls.tsx)
                            NavigationMenuItem(
                                icon = Icons.Default.Poll,
                                label = "Polls",
                                testTag = "drawer_polls_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    currentSubScreen = "polls"
                                }
                            )

                            // All roles: Saved Bookmarks & Offline Reading Hub
                            val savedTotalCount = preferences.bookmarkedJournalIds.size +
                                preferences.bookmarkedCourseIds.size +
                                preferences.bookmarkedPollIds.size
                            NavigationMenuItem(
                                icon = Icons.Default.Bookmarks,
                                label = "Saved & Offline",
                                badgeCount = savedTotalCount,
                                testTag = "drawer_saved_bookmarks_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    currentSubScreen = "saved_bookmarks"
                                }
                            )

                            // Web-restricted Academic Hubs (Basic Results / Higher Education / Report Card Verification)
                            val orgTypeLower = userProfile?.orgType?.lowercase().orEmpty()
                            val resultsPortalPath = if (orgTypeLower.contains("higher") || orgTypeLower.contains("university") || orgTypeLower.contains("college")) {
                                "https://backpack-edu.com/higher-education"
                            } else {
                                "https://backpack-edu.com/results"
                            }
                            NavigationMenuItem(
                                icon = Icons.Default.Grading,
                                label = "Results & Report Cards (Web)",
                                testTag = "drawer_results_web_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    WebPortalLauncher.openUrlInBrowser(context, resultsPortalPath)
                                }
                            )

                            NavigationMenuItem(
                                icon = Icons.Default.Verified,
                                label = "Verify Report Card (Web)",
                                testTag = "drawer_verify_report_web_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    WebPortalLauncher.openUrlInBrowser(context, "https://backpack-edu.com/verify-report-card")
                                }
                            )

                            // Instructor / Organization: My Payslips / Instructor Payroll
                            if (isInstructorUser || isOrgUser) {
                                NavigationMenuItem(
                                    icon = Icons.Default.Payments,
                                    label = if (isInstructorUser) "My Payslips" else "Instructor Payroll",
                                    testTag = "drawer_payroll_item",
                                    onClick = {
                                        showHamburgerDrawer = false
                                        WebPortalLauncher.openUrlInBrowser(context, "https://backpack-edu.com/payroll")
                                    }
                                )
                            }

                            // Instructor / Organization: Add Course (Native)
                            if (isInstructorUser || isOrgUser) {
                                NavigationMenuItem(
                                    icon = Icons.Default.AddCircleOutline,
                                    label = "Add Course",
                                    testTag = "drawer_add_course_item",
                                    onClick = {
                                        showHamburgerDrawer = false
                                        currentSubScreen = "add_course"
                                    }
                                )
                            }

                            // Student Only: Explore Orgs
                            if (isStudentUser) {
                                NavigationMenuItem(
                                    icon = Icons.Default.Explore,
                                    label = "Explore Orgs",
                                    testTag = "drawer_explore_orgs_item",
                                    onClick = {
                                        showHamburgerDrawer = false
                                        WebPortalLauncher.openUrlInBrowser(context, "https://backpack-edu.com/explore")
                                    }
                                )
                            }

                            // Organization Only: Organization Setup
                            if (isOrgUser) {
                                NavigationMenuItem(
                                    icon = Icons.Default.BusinessCenter,
                                    label = "Organization Setup",
                                    testTag = "drawer_org_setup_item",
                                    onClick = {
                                        showHamburgerDrawer = false
                                        WebPortalLauncher.openUrlInBrowser(context, "https://backpack-edu.com/onboard")
                                    }
                                )
                            }

                            // All roles: Lunch Box (Native with AdMob Rewarded Ads)
                            NavigationMenuItem(
                                icon = Icons.Default.LunchDining,
                                label = "Lunch Box",
                                testTag = "drawer_launch_box_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    currentSubScreen = "launch_box"
                                }
                            )

                            // All roles: Notifications (Web Navbar.tsx line 484-497)
                            NavigationMenuItem(
                                icon = Icons.Default.Notifications,
                                label = "Notifications",
                                badgeCount = unreadCount,
                                testTag = "drawer_notifications_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    currentSubScreen = "notifications"
                                }
                            )

                            // Local App Preferences & Biometric Security
                            NavigationMenuItem(
                                icon = Icons.Default.Tune,
                                label = "App Preferences & Security",
                                testTag = "drawer_app_preferences_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    showPreferencesSheet = true
                                }
                            )

                            // All roles: Settings (Web Navbar.tsx line 499-507)
                            NavigationMenuItem(
                                icon = Icons.Default.Settings,
                                label = "Account Settings (Web)",
                                testTag = "drawer_settings_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    WebPortalLauncher.openUrlInBrowser(context, "https://backpack-edu.com/settings")
                                }
                            )

                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                            // All roles: Accessibility & Special Needs (Web Navbar.tsx line 546-560)
                            NavigationMenuItem(
                                icon = Icons.Default.Accessible,
                                label = "Accessibility & Special Needs",
                                testTag = "drawer_accessibility_item",
                                onClick = {
                                    showHamburgerDrawer = false
                                    currentSubScreen = "accessibility"
                                }
                            )

                            // All roles: Dark Mode Toggle (Web Navbar.tsx line 562-575)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleTheme() },
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (isDarkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                                            contentDescription = null,
                                            tint = BackpackPrimaryBlue
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Text("Dark Mode", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    }
                                    Switch(checked = isDarkMode, onCheckedChange = { onToggleTheme() })
                                }
                            }
                        }

                        HorizontalDivider()

                        NavigationMenuItem(
                            icon = Icons.Default.ExitToApp,
                            label = "Sign Out of Backpack",
                            tint = MaterialTheme.colorScheme.error,
                            testTag = "drawer_sign_out_item",
                            onClick = {
                                showHamburgerDrawer = false
                                onSignOut()
                            }
                        )

                        Text(
                            text = "Backpack • v${com.example.BuildConfig.VERSION_NAME}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                                .testTag("drawer_app_version_text")
                        )
                    }
                }
            }
        }

        // Full-screen Native Phone-Call Style Incoming Call Modal (only when actively visible and not already shown in IncomingCallActivity)
        IncomingLiveCallModal(
            incomingCall = if (!isIncomingCallActivityOpen && isMainActivityResumed) incomingCall else null,
            onAccept = { call -> handleAcceptIncomingCall(call) },
            onDismiss = { call ->
                dismissedCallKeys = dismissedCallKeys + call.callKey
                com.example.util.IncomingCallNotificationManager.markCallDismissed(call.callKey)
                val directCallInId = call.callInId
                if (!directCallInId.isNullOrBlank()) {
                    com.example.util.IncomingCallNotificationManager.markCallDismissed(directCallInId)
                    incomingDirectCallIns = incomingDirectCallIns.filterNot { it.id == directCallInId }
                    callInScope.launch {
                        com.example.data.repository.LiveCallInClient.respondToLiveCallIn(
                            callInId = directCallInId,
                            roomName = call.roomName,
                            status = "declined",
                            courseId = call.courseId,
                            eventId = call.eventId,
                            senderId = uid
                        )
                    }
                }
                com.example.util.IncomingCallNotificationManager.cancelIncomingCall(context, call.callKey)
            }
        )

        // Global Host Ongoing Call Banner
        if (incomingCall == null) {
            HostOngoingCallBanner(
                ongoingCall = hostOngoingCall,
                onReturnToCall = { call ->
                    if (!call.eventId.isNullOrBlank()) {
                        val resolvedName = userProfile?.name?.trim()?.ifBlank { null }
                            ?: userProfile?.displayName?.trim()?.ifBlank { null }
                            ?: userProfile?.email?.substringBefore("@")?.trim()?.ifBlank { null }
                            ?: "Host"
                        activeLiveCall = LiveCallSession(
                            roomName = call.roomName,
                            title = call.title,
                            subtitle = call.subtitle,
                            isHost = true,
                            courseId = call.courseId,
                            eventId = call.eventId,
                            scheduleEventId = call.scheduleEventId,
                            participantName = resolvedName,
                            userId = uid,
                            userRole = role.technicalRole
                        )
                    } else if (!call.courseId.isNullOrBlank()) {
                        WebPortalLauncher.openLiveClassInBrowser(
                            context = context,
                            courseId = call.courseId,
                            scheduleEventId = call.scheduleEventId
                        )
                    }
                },
                onEndCall = { call ->
                    val matchedEvent = call.eventId?.let { eid -> visibleAppEvents.firstOrNull { it.id == eid } }
                    if (matchedEvent != null) {
                        eventsViewModel.endEventLiveSession(matchedEvent)
                    } else if (!call.courseId.isNullOrBlank()) {
                        val ownerDoc = call.scheduleEventId?.let { sid ->
                            allScheduleEvents.firstOrNull { it.id == sid }?.ownerDocId
                        }
                        homeViewModel.endCourseLiveClass(call.courseId, call.scheduleEventId, ownerDoc)
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        // Global Quick Search Overlay (zero extra Firestore queries)
        if (showGlobalSearch) {
            GlobalSearchOverlay(
                courses = roleCourses.ifEmpty { allCourses },
                events = visibleAppEvents,
                scheduleEvents = allScheduleEvents,
                journalPosts = visibleJournalPosts,
                recentSearches = preferences.recentSearches,
                onSaveRecentSearch = { q -> preferencesStore?.addRecentSearch(q) },
                onClearRecentSearches = { preferencesStore?.clearRecentSearches() },
                onSelectCourse = { course ->
                    showGlobalSearch = false
                    currentSubScreen = null
                    coursesViewModel.selectCourse(course)
                    selectedTab = 1
                },
                onSelectEvent = { evt ->
                    showGlobalSearch = false
                    currentSubScreen = null
                    pendingOpenEventId = evt.id
                    selectedTab = 2
                },
                onSelectScheduleClass = { sched ->
                    showGlobalSearch = false
                    currentSubScreen = null
                    val matched = allCourses.firstOrNull { it.id == sched.courseId }
                    if (matched != null) {
                        coursesViewModel.selectCourse(matched, "Timetable")
                        selectedTab = 1
                    } else {
                        selectedTab = 0
                    }
                },
                onSelectJournalPost = { post ->
                    showGlobalSearch = false
                    currentSubScreen = null
                    pendingOpenPostId = post.id
                    selectedTab = 3
                },
                onDismiss = { showGlobalSearch = false }
            )
        }

        // Pre-Join Live Call Green Room Modal
        pendingGreenRoomCall?.let { pendingSession ->
            LiveCallGreenRoomDialog(
                session = pendingSession,
                initialMicOn = preferences.defaultJoinMicOn,
                initialCamOn = preferences.defaultJoinCamOn,
                onConfirmJoin = { updatedSession, micOn, camOn ->
                    preferencesStore?.setDefaultCallMedia(micOn, camOn)
                    activeCallInitialMicOn = micOn
                    activeCallInitialCamOn = camOn
                    pendingGreenRoomCall = null
                    isCallMinimizedInApp = false
                    activeLiveCall = updatedSession
                },
                onDismiss = { pendingGreenRoomCall = null }
            )
        }

        // Local App Preferences & Biometric Security Sheet
        if (showPreferencesSheet) {
            AppPreferencesSheet(
                preferences = preferences,
                onSelectThemeMode = { mode -> preferencesStore?.setThemeMode(mode) },
                onSelectFontScale = { scale -> preferencesStore?.setFontScale(scale) },
                onToggleCompactDensity = { compact -> preferencesStore?.setCompactDensity(compact) },
                onToggleBiometricLock = { enabled -> preferencesStore?.setBiometricLockEnabled(enabled) },
                onUpdateDefaultCallMedia = { mic, cam -> preferencesStore?.setDefaultCallMedia(mic, cam) },
                onUpdateQuietHours = { enabled, startH, endH ->
                    preferencesStore?.setQuietHours(enabled, startH, endH)
                },
                onUpdateNotificationCategories = { live, polls, journal, deadlines ->
                    preferencesStore?.setNotificationCategories(
                        liveEvents = live,
                        polls = polls,
                        journal = journal,
                        courseDeadlines = deadlines
                    )
                },
                onDismiss = { showPreferencesSheet = false }
            )
        }

        // Automatic 30-min & Starting-Now Event + Course Timetable Reminder Watcher (Web EventReminderWatcher.tsx parity)
        EventReminderWatcherEffect(
            userProfile = userProfile,
            visibleAppEvents = visibleAppEvents,
            allScheduleEvents = allScheduleEvents,
            allCourses = allCourses,
            organizations = organizations,
            orgMembers = allOrgMembers,
            enrollmentRequests = allEnrollmentRequests,
            onCreateReminderNotification = { title, message, courseId, linkUrl ->
                profileAlertsViewModel.addReminderNotification(
                    title = title,
                    message = message,
                    type = "info",
                    courseId = courseId,
                    linkUrl = linkUrl
                )
            }
        )

        // Floating Waiting-Room Admission Popup (exact Web `WaitingRoomAcceptedPrompt.tsx` parity)
        if (incomingCall == null && !isInPipMode) {
            WaitingRoomAcceptedPrompt(
                userProfile = userProfile,
                visibleAppEvents = visibleAppEvents,
                allCourses = allCourses,
                allScheduleEvents = allScheduleEvents,
                organizations = organizations,
                activeLiveCall = activeLiveCall,
                onJoinEventCall = { alert, matchedEvt ->
                    val resolvedName = userProfile?.name?.trim()?.ifBlank { null }
                        ?: userProfile?.displayName?.trim()?.ifBlank { null }
                        ?: userProfile?.email?.substringBefore("@")?.trim()?.ifBlank { null }
                        ?: "Backpack User"
                    if (matchedEvt != null) {
                        eventsViewModel.markAttending(matchedEvt)
                    }
                    isCallMinimizedInApp = false
                    activeLiveCall = LiveCallSession(
                        roomName = alert.room,
                        title = alert.title,
                        subtitle = matchedEvt?.orgName.orEmpty(),
                        isHost = false,
                        courseId = alert.courseId ?: matchedEvt?.courseId,
                        eventId = alert.eventId ?: matchedEvt?.id,
                        participantName = resolvedName,
                        userId = uid,
                        userRole = role.technicalRole
                    )
                },
                onJoinClassCall = { alert ->
                    WebPortalLauncher.openLiveClassInBrowser(
                        context = context,
                        courseId = alert.courseId.orEmpty(),
                        scheduleEventId = null
                    )
                }
            )
        }

        // Draggable Floating In-App PiP Mini-Call Window when browsing Backpack during an active live call
        val minimizedCall = activeLiveCall
        if (minimizedCall != null && isCallMinimizedInApp && !isInPipMode) {
            LiveCallInAppPipOverlay(
                session = minimizedCall,
                viewModel = liveCallViewModel,
                onExpand = { isCallMinimizedInApp = false },
                onLeaveCall = { liveCallViewModel.leaveCall() },
                onPipSourceRectChanged = onPipSourceRectChanged
            )
        }
    }
}

@Composable
private fun NavigationMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    badgeCount: Int = 0,
    tint: Color = BackpackPrimaryBlue,
    testTag: String = "",
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(imageVector = icon, contentDescription = null, tint = tint)
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = label,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = if (tint == BackpackPrimaryBlue) MaterialTheme.colorScheme.onSurface else tint
                )
            }
            if (badgeCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.error,
                    shape = CircleShape
                ) {
                    Text(
                        text = "$badgeCount",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

data class NavTab(
    val label: String,
    val selectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val unselectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val index: Int
)
