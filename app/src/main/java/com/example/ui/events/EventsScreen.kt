package com.example.ui.events

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.BackpackPullToRefreshBox
import com.example.core.ui.CardListSkeletonLoader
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
fun EventsScreen(
    viewModel: EventsViewModel,
    onJoinLiveCall: (LiveCallSession) -> Unit,
    onNavigateBack: () -> Unit = {},
    isEmbeddedTab: Boolean = false,
    initialSelectedEventId: String? = null,
    onInitialEventHandled: () -> Unit = {}
) {
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val visibleEvents by viewModel.visibleEvents.collectAsStateWithLifecycle()
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val organizations by viewModel.organizations.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val isLoaded by viewModel.isLoaded.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    val uid = userProfile?.userId.orEmpty()
    val canCreate = viewModel.canCreateEvent()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedEventId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<AppEvent?>(null) }

    LaunchedEffect(initialSelectedEventId) {
        if (!initialSelectedEventId.isNullOrBlank()) {
            selectedEventId = initialSelectedEventId
            onInitialEventHandled()
        }
    }

    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }

    val selectedEvent = remember(visibleEvents, selectedEventId) {
        visibleEvents.firstOrNull { it.id == selectedEventId }
    }

    if (selectedEvent != null) {
        val isOrgHost = viewModel.isOrganizer(selectedEvent)
        EventDetailScreen(
            event = selectedEvent,
            userProfile = userProfile,
            isOrganizer = isOrgHost,
            isSubmitting = isSubmitting,
            onNavigateBack = { selectedEventId = null },
            onEdit = { editingEvent = selectedEvent },
            onDelete = {
                viewModel.deleteEvent(selectedEvent) { selectedEventId = null }
            },
            onToggleRegister = { viewModel.toggleRegistration(selectedEvent) },
            onStartLive = {
                if (isOrgHost) {
                    viewModel.startEventLiveSession(selectedEvent) { active ->
                        onJoinLiveCall(buildEventCallSession(active, userProfile, isHost = true))
                    }
                }
            },
            onEndLive = {
                if (isOrgHost) {
                    viewModel.endEventLiveSession(selectedEvent)
                }
            },
            onJoinLiveRoom = {
                val isHost = isOrgHost
                if (isHost || selectedEvent.liveSessionActive) {
                    viewModel.markAttending(selectedEvent)
                    onJoinLiveCall(buildEventCallSession(selectedEvent, userProfile, isHost = isHost))
                }
            },
            onRequestWaitingRoom = { viewModel.requestWaitingRoom(selectedEvent) },
            onLeaveQueue = { viewModel.leaveWaitingRoomOrAttendance(selectedEvent) },
            onAdmitWaitingUser = { targetId -> viewModel.admitWaitingUser(selectedEvent, targetId) },
            onAdmitAllWaiting = { viewModel.admitAllWaitingUsers(selectedEvent) },
            onRejectWaitingUser = { targetId -> viewModel.rejectWaitingUser(selectedEvent, targetId) },
            isEmbeddedTab = isEmbeddedTab
        )

        editingEvent?.let { toEdit ->
            EventEditorDialog(
                initialEvent = toEdit,
                userProfile = userProfile,
                organizations = organizations,
                courses = courses,
                isSubmitting = isSubmitting,
                onUploadBanner = { uri, cb -> viewModel.uploadBannerImage(uri, cb) },
                onSave = { updated ->
                    viewModel.updateEvent(updated) { editingEvent = null }
                },
                onDismiss = { editingEvent = null }
            )
        }
        return
    }

    if (!isEmbeddedTab) {
        BackHandler { onNavigateBack() }
    }

    val pendingCount = remember(visibleEvents) {
        visibleEvents.count { it.approvalStatus == "pending" }
    }
    val filterTabs = remember(canCreate) {
        buildList {
            add("All")
            add("Go Live")
            add("Private")
            add("Attending")
            if (canCreate) add("Pending")
        }
    }

    val filteredEvents = remember(visibleEvents, selectedFilter, searchQuery, uid) {
        val q = searchQuery.trim().lowercase()
        visibleEvents.filter { evt ->
            val matchesFilter = when (selectedFilter) {
                "Go Live" -> evt.isGoLive && evt.isApproved
                "Private" -> evt.isPrivate && evt.isApproved
                "Attending" -> evt.registrations.any { it.userId == uid } || evt.attendees.any { it.userId == uid }
                "Pending" -> evt.approvalStatus == "pending"
                else -> true
            }
            val matchesQuery = q.isBlank() ||
                evt.title.lowercase().contains(q) ||
                evt.subject.lowercase().contains(q) ||
                (evt.orgName?.lowercase()?.contains(q) == true) ||
                (evt.description?.lowercase()?.contains(q) == true)
            matchesFilter && matchesQuery
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = if (isEmbeddedTab) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!isEmbeddedTab) {
                TopAppBar(
                    title = {
                        Column {
                            Text("Event", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(
                                text = "${visibleEvents.size} events",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("events_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (canCreate) {
                            Button(
                                onClick = { showCreateDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .testTag("events_create_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Create", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isEmbeddedTab) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Event",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                        )
                        Text(
                            text = "${visibleEvents.size} events",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (canCreate) {
                        Button(
                            onClick = { showCreateDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("events_create_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Create", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search events, webinars, hosts...", fontSize = 14.sp) },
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
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("events_search_input")
            )

            // Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filterTabs) { tab ->
                    val label = if (tab == "Pending" && pendingCount > 0) "Pending ($pendingCount)" else tab
                    FilterChip(
                        selected = selectedFilter == tab,
                        onClick = { selectedFilter = tab },
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BackpackPrimaryBlue,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("events_filter_${tab.lowercase().replace(" ", "_")}")
                    )
                }
            }

            BackpackPullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        isRefreshing = true
                        delay(500L)
                        isRefreshing = false
                        snackbarHostState.showSnackbar("Events synced")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (!isLoaded && visibleEvents.isEmpty()) {
                    CardListSkeletonLoader(itemCount = 4)
                } else if (filteredEvents.isEmpty()) {
                    EmptyEventsPlaceholder(
                        title = if (searchQuery.isNotBlank()) "No Matching Events" else "No Events Yet",
                        subtitle = if (canCreate) {
                            "Tap Create to schedule a live webinar, conference, workshop, or private session."
                        } else {
                            "Upcoming organization and platform events will appear here automatically."
                        }
                    )
                } else {
                    LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredEvents, key = { it.id }) { event ->
                        val isHost = viewModel.isOrganizer(event)
                        val isReg = uid.isNotBlank() && event.registrations.any { it.userId == uid }
                        val isAdmittedOrAttending = uid.isNotBlank() && (
                            event.attendees.any { it.userId == uid && it.status == "going" } ||
                                event.waitingRoom.any { it.userId == uid && it.status == "admitted" }
                            )
                        val availability = remember(event) { EventScheduleHelpers.evaluateEventAvailability(event) }
                        val regWindow = remember(event) { EventScheduleHelpers.evaluateEventRegistrationWindow(event) }
                        AppEventCard(
                            event = event,
                            availability = availability,
                            regWindow = regWindow,
                            isHost = isHost,
                            isRegistered = isReg,
                            canQuickJoin = event.isApproved &&
                                availability.canJoinOrStart &&
                                event.liveSessionActive &&
                                (isHost || isAdmittedOrAttending),
                            onClick = { selectedEventId = event.id },
                            onQuickJoinLive = {
                                if (isHost || event.liveSessionActive) {
                                    viewModel.markAttending(event)
                                    onJoinLiveCall(buildEventCallSession(event, userProfile, isHost = isHost))
                                }
                            },
                            onQuickRegister = { viewModel.toggleRegistration(event) }
                        )
                    }
                    item(key = "events_sponsored_banner_ad") {
                        com.example.core.ads.BackpackBannerAd(
                            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

    if (showCreateDialog) {
        EventEditorDialog(
            initialEvent = null,
            userProfile = userProfile,
            organizations = organizations,
            courses = courses,
            isSubmitting = isSubmitting,
            onUploadBanner = { uri, cb -> viewModel.uploadBannerImage(uri, cb) },
            onSave = { draft ->
                viewModel.createEvent(draft) { showCreateDialog = false }
            },
            onDismiss = { showCreateDialog = false }
        )
    }
}

private fun buildEventCallSession(
    event: AppEvent,
    profile: UserProfile?,
    isHost: Boolean
): LiveCallSession {
    val resolvedName = profile?.name?.trim()?.ifBlank { null }
        ?: profile?.displayName?.trim()?.ifBlank { null }
        ?: profile?.email?.substringBefore("@")?.trim()?.ifBlank { null }
        ?: if (isHost) "Host" else "Backpack User"
    return LiveCallSession(
        roomName = LiveClassHelpers.getEventRoomName(event),
        title = event.title,
        subtitle = event.orgName.orEmpty(),
        isHost = isHost,
        courseId = event.courseId,
        eventId = event.id,
        participantName = resolvedName,
        userId = profile?.userId.orEmpty(),
        userRole = profile?.userRole?.technicalRole ?: "student"
    )
}

@Composable
private fun AppEventCard(
    event: AppEvent,
    availability: EventAvailability,
    regWindow: EventRegistrationWindow,
    isHost: Boolean,
    isRegistered: Boolean,
    canQuickJoin: Boolean,
    onClick: () -> Unit,
    onQuickJoinLive: () -> Unit,
    onQuickRegister: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("event_card_${event.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!event.bannerUrl.isNullOrBlank()) {
                BackpackImagePreview(
                    imageUrl = event.bannerUrl,
                    contentDescription = event.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                )
            }
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (event.liveSessionActive && !availability.isExpired) {
                            Surface(color = BackpackStatusRed, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = "LIVE NOW",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        } else if (availability.isExpired) {
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = "ENDED",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Surface(
                            color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = event.categoryLabel.uppercase(),
                                color = BackpackPrimaryBlue,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (!event.isApproved) {
                            val c = if (event.approvalStatus == "rejected") BackpackStatusRed else BackpackStatusOrange
                            Surface(color = c.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = event.approvalStatus.uppercase(),
                                    color = c,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (event.isGoLive) "Go Live" else "Private",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }

                Text(
                    text = event.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = buildString {
                        append(
                            when (event.scheduleType) {
                                "continuous_anytime" -> "Open Anytime"
                                "continuous_weekly" -> availability.statusLabel
                                else -> event.date.ifBlank { "Scheduled" }
                            }
                        )
                        val t = event.startTime?.ifBlank { null } ?: event.time.ifBlank { null }
                        if (t != null && event.scheduleType == "fixed") append(" • $t")
                        event.orgName?.ifBlank { null }?.let { append(" • $it") }
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${event.registrations.size} registered • ${event.attendees.size} attending",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (canQuickJoin) {
                        Button(
                            onClick = onQuickJoinLive,
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(if (isHost) "Host Live" else "Join Live", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else if (isHost) {
                        Surface(
                            color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("event_card_host_badge_${event.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WorkspacePremium,
                                    contentDescription = null,
                                    tint = BackpackPrimaryBlue,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Host",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BackpackPrimaryBlue
                                )
                            }
                        }
                    } else if (event.isApproved && regWindow.supported && (regWindow.isOpen || isRegistered)) {
                        OutlinedButton(
                            onClick = onQuickRegister,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = if (isRegistered) "Registered" else "Register",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isRegistered) BackpackStatusGreen else BackpackPrimaryBlue
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyEventsPlaceholder(title: String, subtitle: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                imageVector = Icons.Default.EventBusy,
                contentDescription = null,
                tint = BackpackPrimaryBlue.copy(alpha = 0.45f),
                modifier = Modifier.size(56.dp)
            )
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
