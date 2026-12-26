package com.example.ui.notifications

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LiveClassHelpers
import com.example.data.model.NotificationItem
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.ui.profile.ProfileAlertsViewModel
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import com.example.util.WebPortalLauncher

private data class NotificationCategoryStyle(
    val icon: ImageVector,
    val label: String,
    val accent: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    viewModel: ProfileAlertsViewModel,
    userProfile: UserProfile? = null,
    onNavigateBack: () -> Unit,
    onNavigateLink: (linkUrl: String?, courseId: String?) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val rawNotifications by viewModel.notifications.collectAsStateWithLifecycle()
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val organizations by viewModel.organizations.collectAsStateWithLifecycle()
    val orgMembers by viewModel.orgMembers.collectAsStateWithLifecycle()
    val enrollmentRequests by viewModel.enrollmentRequests.collectAsStateWithLifecycle()
    val scheduleEvents by viewModel.scheduleEvents.collectAsStateWithLifecycle()

    val uid = userProfile?.userId.orEmpty()
    val userEmailLower = userProfile?.email?.trim()?.lowercase().orEmpty()
    val isStudent = (userProfile?.userRole ?: UserRole.STUDENT) == UserRole.STUDENT

    // Status tab ("all" | "unread" | "read"), category filter, search query, dialogs
    var activeTab by remember { mutableStateOf("all") }
    var categoryFilter by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedNotification by remember { mutableStateOf<NotificationItem?>(null) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    // Android Push Notifications & Full-Screen Incoming Call permission state
    var notificationsEnabled by remember { mutableStateOf(areAndroidAlertsEnabled(context)) }
    var fullScreenCallAllowed by remember {
        mutableStateOf(com.example.util.IncomingCallNotificationManager.canUseFullScreenIntent(context))
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = areAndroidAlertsEnabled(context)
                fullScreenCallAllowed =
                    com.example.util.IncomingCallNotificationManager.canUseFullScreenIntent(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsEnabled = granted && areAndroidAlertsEnabled(context)
    }

    BackHandler { onNavigateBack() }

    // Authorized / enrolled course IDs matching Web `Notifications.tsx`
    val userEnrolledCourseIds = remember(userProfile, uid, userEmailLower, isStudent, enrollmentRequests, orgMembers, courses) {
        if (uid.isBlank()) return@remember emptySet<String>()
        val ids = mutableSetOf<String>()
        if (isStudent) {
            enrollmentRequests
                .filter { it.userId == uid && it.status.equals("approved", ignoreCase = true) }
                .mapTo(ids) { it.courseId }
            orgMembers
                .filter { m ->
                    (m.userId == uid || m.id == uid || (userEmailLower.isNotBlank() && m.email.trim().lowercase() == userEmailLower)) &&
                        m.status.equals("active", ignoreCase = true)
                }
                .flatMapTo(ids) { it.courseIds }
        } else {
            courses
                .filter { c ->
                    c.createdBy == uid ||
                        c.orgId == uid ||
                        c.orgId == "org_$uid" ||
                        (!userProfile?.orgId.isNullOrBlank() && c.orgId == userProfile?.orgId)
                }
                .mapTo(ids) { it.id }
            orgMembers
                .filter { m ->
                    m.userId == uid || m.id == uid ||
                        (userEmailLower.isNotBlank() && m.email.trim().lowercase() == userEmailLower)
                }
                .flatMapTo(ids) { it.courseIds }
        }
        ids
    }

    // Active live class sessions for enrolled/instructed courses (matching Web `activeLiveCalls`)
    val activeLiveCalls = remember(scheduleEvents, userEnrolledCourseIds) {
        scheduleEvents
            .filter { e ->
                LiveClassHelpers.isScheduleEventLiveActive(e) &&
                    e.courseId.isNotBlank() &&
                    (userEnrolledCourseIds.isEmpty() || e.courseId in userEnrolledCourseIds)
            }
            .distinctBy { it.courseId.ifBlank { it.id } }
    }

    // Synthesized student course invitations (matching Web `inviteNotifications`)
    val inviteNotifications = remember(isStudent, userEmailLower, orgMembers, courses, organizations, uid) {
        if (!isStudent || userEmailLower.isBlank()) return@remember emptyList<NotificationItem>()
        orgMembers
            .filter { m ->
                m.email.trim().lowercase() == userEmailLower &&
                    m.status.equals("invited", ignoreCase = true)
            }
            .map { invite ->
                val targetCourse = courses.firstOrNull { it.id in invite.courseIds }
                    ?: courses.firstOrNull { it.orgId == invite.orgId }
                val courseTitle = targetCourse?.title?.ifBlank { null } ?: "Course"
                val sponsoringOrg = organizations.firstOrNull { o ->
                    o.id == invite.orgId || o.id == targetCourse?.orgId || o.ownerId == invite.orgId
                }
                NotificationItem(
                    id = "invite_notif_${invite.id}",
                    userId = uid,
                    courseId = targetCourse?.id,
                    title = "Course Invitation",
                    message = "You have been invited by ${sponsoringOrg?.name ?: "an organization"} to enroll in \"$courseTitle\". Tap to view and join this cohort.",
                    type = "enrollment",
                    read = false,
                    createdAt = invite.joinedAt?.ifBlank { null } ?: "Recently",
                    linkUrl = "/dashboard#pending-course-invitations"
                )
            }
    }

    // Combined & filtered user notifications (exact Web visibility rules)
    val allUserNotifications = remember(rawNotifications, inviteNotifications, uid, userEnrolledCourseIds, scheduleEvents) {
        val filteredRaw = rawNotifications.filter { n ->
            if (!n.userId.isNullOrBlank() && uid.isNotBlank() && n.userId != uid) return@filter false
            if (!n.courseId.isNullOrBlank() && userEnrolledCourseIds.isNotEmpty() && n.courseId !in userEnrolledCourseIds) {
                return@filter false
            }
            if (!n.linkUrl.isNullOrBlank() && n.linkUrl.startsWith("/course/") && userEnrolledCourseIds.isNotEmpty()) {
                val urlCourseId = n.linkUrl.substringBefore("?").split("/").getOrNull(2)
                if (!urlCourseId.isNullOrBlank() && urlCourseId !in userEnrolledCourseIds) {
                    return@filter false
                }
            }
            if (n.type.equals("live_class", ignoreCase = true) && !n.read) {
                val isCurrentlyLive = scheduleEvents.any { e ->
                    LiveClassHelpers.isScheduleEventLiveActive(e) && e.courseId == n.courseId
                }
                if (!isCurrentlyLive) return@filter false
            }
            true
        }
        val combined = inviteNotifications.filter { inv -> filteredRaw.none { it.id == inv.id } } + filteredRaw
        combined.distinctBy { it.id }
    }

    val unreadCount = remember(allUserNotifications) { allUserNotifications.count { !it.read } }
    val readCount = remember(allUserNotifications) { allUserNotifications.count { it.read } }

    val filteredNotifications = remember(allUserNotifications, activeTab, categoryFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allUserNotifications.filter { n ->
            val tabOk = when (activeTab) {
                "unread" -> !n.read
                "read" -> n.read
                else -> true
            }
            if (!tabOk) return@filter false
            val normType = normalizeNotificationType(n)
            if (categoryFilter != "all" && normType != categoryFilter) return@filter false
            if (q.isNotBlank()) {
                n.title.lowercase().contains(q) || n.message.lowercase().contains(q)
            } else {
                true
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Notifications", fontWeight = FontWeight.Bold)
                        if (unreadCount > 0) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.error,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "$unreadCount",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("notifications_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (allUserNotifications.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.markAllAsRead() },
                            modifier = Modifier.testTag("notifications_mark_all_read_btn")
                        ) {
                            Icon(
                                Icons.Default.DoneAll,
                                contentDescription = "Mark all read",
                                tint = BackpackPrimaryBlue
                            )
                        }
                        IconButton(
                            onClick = { showClearConfirmDialog = true },
                            modifier = Modifier.testTag("notifications_clear_all_btn")
                        ) {
                            Icon(
                                Icons.Default.DeleteSweep,
                                contentDescription = "Clear all notifications",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Android Push Notifications & Reminders Status Card (Android-native parity of Web Push Card)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Icon(
                                    imageVector = if (notificationsEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                    contentDescription = null,
                                    tint = if (notificationsEnabled) BackpackStatusGreen else BackpackStatusOrange,
                                    modifier = Modifier.padding(8.dp).size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Android Push Notifications & Reminders",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Surface(
                                    color = (if (notificationsEnabled) BackpackStatusGreen else BackpackStatusOrange).copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(99.dp),
                                    modifier = Modifier.padding(top = 3.dp)
                                ) {
                                    Text(
                                        text = if (notificationsEnabled) "ACTIVE ON DEVICE" else "DISABLED IN ANDROID SETTINGS",
                                        color = if (notificationsEnabled) BackpackStatusGreen else BackpackStatusOrange,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Receive instant Android alerts whenever live events or classes start, grades are released, or course materials are uploaded.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 17.sp
                        )
                        if (!notificationsEnabled) {
                            Button(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        openAndroidNotificationSettings(context)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("notifications_enable_android_alerts_btn")
                            ) {
                                Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                            Text("Enable Android Alerts", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !fullScreenCallAllowed) {
                            OutlinedButton(
                                onClick = {
                                    com.example.util.IncomingCallNotificationManager.openFullScreenIntentSettings(context)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("notifications_enable_fullscreen_calls_btn")
                            ) {
                                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Allow Full-Screen Call Alerts", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // Active Live Class Sessions Banner (exact Web parity; opens on Web portal respecting mobile restriction)
            if (activeLiveCalls.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = BackpackStatusGreen.copy(alpha = 0.10f)),
                        border = BorderStroke(1.dp, BackpackStatusGreen.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(BackpackStatusGreen)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "LIVE CLASS IN PROGRESS (${activeLiveCalls.size})",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = BackpackStatusGreen
                                    )
                                }
                                Text(
                                    text = "Happening Now",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BackpackStatusGreen
                                )
                            }

                            activeLiveCalls.forEach { call ->
                                val targetCourse = courses.firstOrNull { it.id == call.courseId }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, BackpackStatusGreen.copy(alpha = 0.25f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = call.title.ifBlank { targetCourse?.title ?: "Live Class" },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            targetCourse?.title?.takeIf { it.isNotBlank() }?.let { ct ->
                                                Text(
                                                    text = ct,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Button(
                                            onClick = {
                                                WebPortalLauncher.openLiveClassInBrowser(
                                                    context = context,
                                                    courseId = call.courseId,
                                                    scheduleEventId = call.id
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("notifications_join_live_class_${call.id}")
                                        ) {
                                            Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Join", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Search bar (matching Web `Notifications.tsx`)
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search notifications...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notifications_search_input")
                )
            }

            // All / Unread / Read Status Tabs
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple("all", "All", allUserNotifications.size),
                        Triple("unread", "Unread", unreadCount),
                        Triple("read", "Read", readCount)
                    ).forEach { (key, label, count) ->
                        val selected = activeTab == key
                        FilterChip(
                            selected = selected,
                            onClick = { activeTab = key },
                            label = {
                                Text(
                                    text = "$label ($count)",
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("notifications_tab_$key")
                        )
                    }
                }
            }

            // Category Filter Chips (matching Web categories)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "all" to "All Categories",
                        "live_class" to "Live Class",
                        "enrollment" to "Enrolment",
                        "grade" to "Grades",
                        "material" to "Materials",
                        "info" to "Announcements"
                    ).forEach { (key, label) ->
                        val selected = categoryFilter == key
                        FilterChip(
                            selected = selected,
                            onClick = { categoryFilter = key },
                            label = { Text(label, fontSize = 12.sp) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("notifications_cat_$key")
                        )
                    }
                }
            }

            // Notification Feed or Empty State
            if (filteredNotifications.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsNone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = if (searchQuery.isNotBlank() || categoryFilter != "all" || activeTab != "all") {
                                    "No matching notifications"
                                } else {
                                    "You're all caught up"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = "Class reminders, admission updates, live sessions, and announcements will appear here.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredNotifications, key = { it.id.ifBlank { it.hashCode().toString() } }) { item ->
                    NotificationCardItem(
                        notification = item,
                        onOpen = {
                            if (!item.read) {
                                viewModel.markAsRead(item)
                            }
                            selectedNotification = item.copy(read = true)
                        },
                        onDelete = if (!item.id.startsWith("invite_notif_")) {
                            { viewModel.deleteNotification(item.id) }
                        } else null
                    )
                }
            }
        }
    }

    // Full Notification Details Dialog (exact Web modal parity)
    selectedNotification?.let { notif ->
        val style = getCategoryStyle(normalizeNotificationType(notif))
        AlertDialog(
            onDismissRequest = { selectedNotification = null },
            icon = {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(style.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = style.icon,
                        contentDescription = style.label,
                        tint = style.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        color = style.accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = style.label.uppercase(),
                            color = style.accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = notif.title.ifBlank { "Notification" },
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Received: ${notif.createdAt.ifBlank { "Recently" }}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.DoneAll,
                                contentDescription = null,
                                tint = BackpackStatusGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Marked as Read",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BackpackStatusGreen
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = notif.message,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!notif.linkUrl.isNullOrBlank() || !notif.courseId.isNullOrBlank()) {
                        Button(
                            onClick = {
                                selectedNotification = null
                                onNavigateLink(notif.linkUrl, notif.courseId)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("notification_detail_open_destination_btn")
                        ) {
                            Text("Go to Destination", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                    } else {
                        TextButton(
                            onClick = { selectedNotification = null },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Close", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!notif.id.startsWith("invite_notif_")) {
                        TextButton(
                            onClick = {
                                viewModel.deleteNotification(notif.id)
                                selectedNotification = null
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = BackpackStatusRed),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("notification_detail_delete_btn")
                        ) {
                            Text("Delete", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!notif.linkUrl.isNullOrBlank() || !notif.courseId.isNullOrBlank()) {
                        TextButton(
                            onClick = { selectedNotification = null },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Close")
                        }
                    }
                }
            }
        )
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text("Clear All Notifications?", fontWeight = FontWeight.Bold) },
            text = { Text("This removes all saved notifications from your Backpack inbox across your devices.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        viewModel.clearAllNotifications()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Clear All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun NotificationCardItem(
    notification: NotificationItem,
    onOpen: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val style = getCategoryStyle(normalizeNotificationType(notification))
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
            .testTag("notification_card_${notification.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (!notification.read) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (!notification.read) BackpackPrimaryBlue.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (!notification.read) 2.dp else 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(style.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = style.icon,
                    contentDescription = style.label,
                    tint = style.accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = style.accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = style.label,
                            color = style.accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (!notification.read) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(BackpackPrimaryBlue)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Unread",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = BackpackPrimaryBlue
                            )
                        }
                    } else {
                        Text(
                            text = "Read",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = notification.createdAt.take(12),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = notification.title.ifBlank { "Backpack Alert" },
                    fontWeight = if (!notification.read) FontWeight.ExtraBold else FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = notification.message,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )
            }

            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("notification_delete_btn_${notification.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete notification",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

private fun normalizeNotificationType(item: NotificationItem): String {
    val raw = item.type.trim().lowercase()
    return when {
        raw == "live_class" || raw.contains("live") -> "live_class"
        raw == "enrollment" || raw.contains("enrol") || raw.contains("admis") || raw.contains("invite") -> "enrollment"
        raw == "grade" || raw.contains("grade") || raw.contains("assess") || raw.contains("score") -> "grade"
        raw == "material" || raw.contains("material") || raw.contains("lesson") || raw.contains("resource") -> "material"
        else -> "info"
    }
}

private fun getCategoryStyle(type: String): NotificationCategoryStyle {
    return when (type) {
        "live_class" -> NotificationCategoryStyle(
            icon = Icons.Default.Videocam,
            label = "Live Class",
            accent = BackpackStatusGreen
        )
        "enrollment" -> NotificationCategoryStyle(
            icon = Icons.Default.School,
            label = "Admission & Enrolment",
            accent = BackpackStatusGreen
        )
        "grade" -> NotificationCategoryStyle(
            icon = Icons.Default.EmojiEvents,
            label = "Grade & Assessment",
            accent = BackpackStatusOrange
        )
        "material" -> NotificationCategoryStyle(
            icon = Icons.Default.Description,
            label = "Course Material",
            accent = BackpackPrimaryBlue
        )
        else -> NotificationCategoryStyle(
            icon = Icons.Default.Info,
            label = "Announcement",
            accent = BackpackPrimaryBlue
        )
    }
}

private fun areAndroidAlertsEnabled(context: Context): Boolean {
    val channelEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    if (!channelEnabled) return false
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun openAndroidNotificationSettings(context: Context) {
    runCatching {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
