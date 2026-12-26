package com.example.ui.live

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAndroidRectF
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.toRect
import com.example.R
import com.example.data.model.AppEvent
import com.example.data.model.LiveCallSession
import com.example.ui.theme.BackpackBlueSecondary
import com.example.ui.theme.BackpackDarkBg
import com.example.ui.theme.BackpackDarkPillActive
import com.example.ui.theme.BackpackDarkSurface
import com.example.ui.theme.BackpackDarkTextMain
import com.example.ui.theme.BackpackDarkTextMuted
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackPrimaryBrightBlue
import com.example.ui.theme.BackpackSkyAccent
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveCallScreen(
    session: LiveCallSession,
    viewModel: LiveCallViewModel,
    activeEvent: AppEvent? = null,
    scheduleOwnerDocId: String? = null,
    pollsViewModel: com.example.ui.polls.PollsViewModel? = null,
    initialMicOn: Boolean = true,
    initialCamOn: Boolean = true,
    isInPipMode: Boolean = false,
    onEnterPip: (() -> Unit)? = null,
    onPipSourceRectChanged: (android.graphics.Rect?) -> Unit = {},
    onSuppressNextAutoPip: () -> Unit = {},
    onMinimizeToInAppPip: () -> Unit = {},
    onAdmitWaitingUser: ((AppEvent, String) -> Unit)? = null,
    onAdmitAllWaiting: ((AppEvent) -> Unit)? = null,
    onRejectWaitingUser: ((AppEvent, String) -> Unit)? = null,
    directoryUsers: List<com.example.data.repository.DirectoryUser> = emptyList(),
    allCourses: List<com.example.data.model.CourseItem> = emptyList(),
    organizations: List<com.example.data.model.Organization> = emptyList(),
    enrollmentRequests: List<com.example.data.model.EnrollmentRequest> = emptyList(),
    orgMembers: List<com.example.data.model.OrgMember> = emptyList(),
    onExitCall: () -> Unit
) {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val uiState by viewModel.uiState.collectAsState()
    val participants by viewModel.participants.collectAsState()
    val isMicEnabled by viewModel.isMicEnabled.collectAsState()
    val isCameraEnabled by viewModel.isCameraEnabled.collectAsState()
    val isScreenSharing by viewModel.isScreenSharing.collectAsState()
    val canShareScreen by viewModel.canShareScreen.collectAsState()
    val authorizedScreenSharers by viewModel.authorizedScreenSharers.collectAsState()
    val isSpeakerOn by viewModel.isSpeakerOn.collectAsState()
    val elapsedSeconds by viewModel.elapsedSeconds.collectAsState()
    val statusBanner by viewModel.statusBanner.collectAsState()
    val chatMessages by viewModel.chatMessages.collectAsState()
    val unreadChatCount by viewModel.unreadChatCount.collectAsState()
    val latestChatToast by viewModel.latestChatToast.collectAsState()
    val isHandRaised by viewModel.isHandRaised.collectAsState()
    val raisedHands by viewModel.raisedHands.collectAsState()
    val activeReactions by viewModel.activeReactions.collectAsState()

    // Web-parity live call states
    val stageLayoutMode by viewModel.stageLayoutMode.collectAsState()
    val pinnedIdentity by viewModel.pinnedParticipantIdentity.collectAsState()
    val isAudioOnlyMode by viewModel.isAudioOnlyMode.collectAsState()
    val localConnectionQuality by viewModel.localConnectionQuality.collectAsState()
    val moderators by viewModel.moderators.collectAsState()
    val canModerateCall by viewModel.canModerateCall.collectAsState()
    val captionsEnabled by viewModel.captionsEnabled.collectAsState()
    val liveCaptions by viewModel.liveCaptions.collectAsState()
    val activeCaption by viewModel.activeCaption.collectAsState()
    val breakoutSession by viewModel.breakoutSession.collectAsState()
    val activeBreakoutRoom by viewModel.activeBreakoutRoom.collectAsState()
    val breakoutBroadcast by viewModel.breakoutBroadcast.collectAsState()
    val isSwitchingBreakout by viewModel.isSwitchingBreakout.collectAsState()
    val isBreakoutActionBusy by viewModel.isBreakoutActionBusy.collectAsState()
    val breakoutError by viewModel.breakoutError.collectAsState()
    val canManageBreakouts by viewModel.canManageBreakouts.collectAsState()
    val roomCallIns by viewModel.roomCallIns.collectAsState()
    val busyCallInUserIds by viewModel.busyCallInUserIds.collectAsState()
    val callInError by viewModel.callInError.collectAsState()

    val activeRingingCallInsCount = remember(roomCallIns) {
        val now = System.currentTimeMillis()
        roomCallIns.count { com.example.data.repository.LiveCallInClient.isCallInStillRinging(it, now) }
    }

    var showParticipantsSheet by remember { mutableStateOf(false) }
    var showChatSheet by remember { mutableStateOf(false) }
    var showPollsSheet by remember { mutableStateOf(false) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showTranscriptSheet by remember { mutableStateOf(false) }
    var showBreakoutSheet by remember { mutableStateOf(false) }
    var showCallInSheet by remember { mutableStateOf(false) }
    var showReactionPicker by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }

    val allPollsState = pollsViewModel?.allPolls?.collectAsState()
    val roomPollsCount = remember(allPollsState?.value, session.roomName, session.eventId, session.courseId) {
        pollsViewModel?.getLiveRoomPolls(session.roomName, session.eventId, session.courseId)?.size ?: 0
    }
    var permissionsRequested by remember(session.roomName) { mutableStateOf(false) }

    LaunchedEffect(showChatSheet) {
        viewModel.setChatOpen(showChatSheet)
    }

    LaunchedEffect(isInPipMode) {
        if (isInPipMode) {
            showParticipantsSheet = false
            showChatSheet = false
            showPollsSheet = false
            showOptionsSheet = false
            showTranscriptSheet = false
            showBreakoutSheet = false
            showCallInSheet = false
            showReactionPicker = false
            showLeaveConfirm = false
        }
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioOk = results[Manifest.permission.RECORD_AUDIO] == true
        val camOk = results[Manifest.permission.CAMERA] == true
        viewModel.joinSession(
            session = session,
            hasAudioPermission = audioOk,
            hasCameraPermission = camOk,
            joinWithMicOn = initialMicOn,
            joinWithCamOn = initialCamOn
        )
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.startScreenShare(data)
        }
    }

    LaunchedEffect(session.roomName) {
        val alreadyActiveSameRoom = viewModel.session.value?.roomName == session.roomName &&
            (uiState is LiveCallUiState.Connected || uiState is LiveCallUiState.Connecting)
        if (alreadyActiveSameRoom) {
            permissionsRequested = true
            return@LaunchedEffect
        }
        if (!permissionsRequested) {
            permissionsRequested = true
            val hasAudio = ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            val hasCamera = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (hasAudio && hasCamera) {
                viewModel.joinSession(
                    session = session,
                    hasAudioPermission = true,
                    hasCameraPermission = true,
                    joinWithMicOn = initialMicOn,
                    joinWithCamOn = initialCamOn
                )
            } else {
                onSuppressNextAutoPip()
                mediaPermissionLauncher.launch(
                    arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                )
            }
        }
    }

    LaunchedEffect(uiState) {
        if (uiState is LiveCallUiState.Ended) {
            viewModel.resetState()
            onExitCall()
        }
    }

    // Auto-exit non-host participants when the host ends the live event
    LaunchedEffect(activeEvent?.liveSessionActive, session.isHost, uiState) {
        if (!session.isHost && activeEvent != null && !activeEvent.liveSessionActive) {
            if (uiState is LiveCallUiState.Connected || uiState is LiveCallUiState.Connecting) {
                viewModel.leaveCall()
            }
        }
    }

    BackHandler {
        when {
            showOptionsSheet -> showOptionsSheet = false
            showTranscriptSheet -> showTranscriptSheet = false
            showBreakoutSheet -> showBreakoutSheet = false
            showCallInSheet -> showCallInSheet = false
            showPollsSheet -> showPollsSheet = false
            showChatSheet -> showChatSheet = false
            showParticipantsSheet -> showParticipantsSheet = false
            showReactionPicker -> showReactionPicker = false
            else -> onMinimizeToInAppPip()
        }
    }

    val waitingParticipants = remember(activeEvent) {
        activeEvent?.waitingRoom?.filter { it.status == "waiting" }.orEmpty()
    }
    val screenSharer = remember(participants) {
        participants.firstOrNull { it.screenShareTrack != null }
    }
    val raisedHandCount = remember(participants, raisedHands) {
        participants.count { it.isHandRaised }
    }
    val shareInviteAction: () -> Unit = {
        val shareUrl = when {
            !session.eventId.isNullOrBlank() -> "https://backpack-edu.com/events/${session.eventId}"
            !session.courseId.isNullOrBlank() -> "https://backpack-edu.com/course/${session.courseId}"
            else -> "https://backpack-edu.com/events"
        }
        val shareText = "Join \"${session.title}\" live on Backpack!\n$shareUrl"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Join ${session.title} on Backpack")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        runCatching {
            onSuppressNextAutoPip()
            context.startActivity(Intent.createChooser(intent, "Share Backpack Live Invite"))
        }
        Unit
    }
    val toggleScreenShareAction = {
        if (isScreenSharing) {
            viewModel.stopScreenShare()
        } else {
            val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            if (projectionManager != null) {
                onSuppressNextAutoPip()
                screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
            }
        }
    }

    // System Picture-in-Picture minimal video stage (outside app)
    if (isInPipMode) {
        val room = viewModel.currentRoom()
        val spotlight = screenSharer
            ?: participants.firstOrNull { it.identity == pinnedIdentity }
            ?: participants.firstOrNull { !it.isLocal && it.isSpeaking }
            ?: participants.firstOrNull { !it.isLocal }
            ?: participants.firstOrNull()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackpackDarkBg)
                .testTag("live_call_pip_stage"),
            contentAlignment = Alignment.Center
        ) {
            if (screenSharer?.screenShareTrack != null && room != null) {
                LiveKitVideoSurface(
                    room = room,
                    videoTrack = screenSharer.screenShareTrack,
                    isScreenShare = true,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (spotlight != null) {
                ParticipantTile(
                    participant = spotlight,
                    room = room,
                    compact = true,
                    isAudioOnlyMode = isAudioOnlyMode,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(color = BackpackPrimaryBrightBlue, modifier = Modifier.size(28.dp))
            }

            // Compact top-start LIVE + mic indicator inside System PiP
            Surface(
                color = Color(0xFF0B1220).copy(alpha = 0.82f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(0.5.dp, BackpackSkyAccent.copy(alpha = 0.45f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isMicEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                        contentDescription = null,
                        tint = if (isMicEnabled) BackpackSkyAccent else BackpackStatusRed,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = formatDuration(elapsedSeconds),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A1428),
                        BackpackDarkBg,
                        Color(0xFF070E1C)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sleek Backpack Web-Styled Top Header Bar (mobile ergonomic)
            Surface(
                color = Color(0xFF0F1B30).copy(alpha = 0.94f),
                border = BorderStroke(0.5.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.24f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onMinimizeToInAppPip,
                            modifier = Modifier.testTag("live_call_minimize_pip_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Minimize call into PiP",
                                tint = BackpackDarkTextMain,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(BackpackPrimaryBlue.copy(alpha = 0.18f))
                                .border(
                                    1.dp,
                                    BackpackPrimaryBrightBlue.copy(alpha = 0.45f),
                                    RoundedCornerShape(10.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_backpack_logo),
                                contentDescription = "Backpack",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = if (activeBreakoutRoom != null) BackpackBlueSecondary else BackpackPrimaryBrightBlue,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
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
                                            text = if (activeBreakoutRoom != null) "BREAKOUT" else "LIVE",
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                                Text(
                                    text = activeBreakoutRoom?.name ?: session.title,
                                    color = BackpackDarkTextMain,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                ConnectionQualityBars(quality = localConnectionQuality, barMaxHeight = 10f)
                                Text(
                                    text = "${formatDuration(elapsedSeconds)} · ${participants.size.coerceAtLeast(1)} online",
                                    color = BackpackDarkTextMuted,
                                    fontSize = 11.sp
                                )
                                if (isAudioOnlyMode) {
                                    Surface(
                                        color = BackpackPrimaryBrightBlue.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "Data Saver",
                                            color = BackpackSkyAccent,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                if (raisedHandCount > 0) {
                                    Surface(
                                        color = BackpackStatusOrange.copy(alpha = 0.22f),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "✋ $raisedHandCount",
                                            color = Color(0xFFFDE68A),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Clean Mobile Header Action Icons (Attendees, Polls, Audio Output)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (pollsViewModel != null) {
                            IconButton(
                                onClick = {
                                    showReactionPicker = false
                                    showPollsSheet = true
                                },
                                modifier = Modifier.testTag("live_call_polls_btn")
                            ) {
                                if (roomPollsCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(containerColor = BackpackPrimaryBrightBlue) {
                                                Text("$roomPollsCount", color = Color.White)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Poll,
                                            contentDescription = "Live Polls",
                                            tint = BackpackDarkTextMain
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Poll,
                                        contentDescription = "Live Polls",
                                        tint = BackpackDarkTextMain
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                com.example.core.ui.BackpackHaptics.toggle(view)
                                viewModel.toggleAudioOnlyMode()
                            },
                            modifier = Modifier.testTag("live_call_audio_only_btn")
                        ) {
                            Icon(
                                imageVector = if (isAudioOnlyMode) Icons.Default.DataSaverOn else Icons.Default.Headphones,
                                contentDescription = if (isAudioOnlyMode) "Disable Audio-Only Data Saver" else "Enable Audio-Only Data Saver",
                                tint = if (isAudioOnlyMode) BackpackSkyAccent else BackpackDarkTextMain
                            )
                        }
                        IconButton(
                            onClick = {
                                com.example.core.ui.BackpackHaptics.toggle(view)
                                viewModel.toggleSpeaker()
                            },
                            modifier = Modifier.testTag("live_call_speaker_btn")
                        ) {
                            Icon(
                                imageVector = if (isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.Hearing,
                                contentDescription = if (isSpeakerOn) "Speaker On" else "Earpiece",
                                tint = BackpackDarkTextMain
                            )
                        }
                        IconButton(
                            onClick = { showParticipantsSheet = true },
                            modifier = Modifier.testTag("live_call_participants_btn")
                        ) {
                            val badgeTotal = (if (session.isHost) waitingParticipants.size else 0) + raisedHandCount
                            if (badgeTotal > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(containerColor = BackpackStatusOrange) {
                                            Text("$badgeTotal", color = Color(0xFF0F172A))
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Groups, contentDescription = "Attendees", tint = BackpackDarkTextMain)
                                }
                            } else {
                                Icon(Icons.Default.Groups, contentDescription = "Attendees", tint = BackpackDarkTextMain)
                            }
                        }
                    }
                }
            }

            // Active Breakout Room Strip
            if (activeBreakoutRoom != null) {
                Surface(
                    color = BackpackPrimaryBlue.copy(alpha = 0.28f),
                    border = BorderStroke(0.5.dp, BackpackSkyAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.MeetingRoom, contentDescription = null, tint = BackpackSkyAccent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Inside ${activeBreakoutRoom!!.name}",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TextButton(
                            onClick = { viewModel.returnToMainRoom() },
                            enabled = !isSwitchingBreakout
                        ) {
                            Text("Return to Main", color = BackpackSkyAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            } else if (breakoutSession?.isActive == true) {
                Surface(
                    color = BackpackDarkPillActive,
                    border = BorderStroke(0.5.dp, BackpackSkyAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.MeetingRoom, contentDescription = null, tint = BackpackSkyAccent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Breakout rooms open (${breakoutSession!!.rooms.size})",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(onClick = { showBreakoutSheet = true }) {
                            Text("View Rooms", color = BackpackSkyAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Status / Screen-Share Notification Banner (Backpack Blue themed)
            statusBanner?.let { banner ->
                Surface(
                    color = if (isScreenSharing) BackpackPrimaryBrightBlue.copy(alpha = 0.28f)
                    else BackpackPrimaryBlue.copy(alpha = 0.24f),
                    border = BorderStroke(0.5.dp, BackpackSkyAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (isScreenSharing) Icons.Default.ScreenShare else Icons.Default.Info,
                                contentDescription = null,
                                tint = BackpackSkyAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = banner,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (isScreenSharing) {
                            TextButton(onClick = { viewModel.stopScreenShare() }) {
                                Text("Stop Sharing", color = Color(0xFFFCA5A5), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Waiting Room Host Quick Alert Banner
            if (session.isHost && activeEvent != null && waitingParticipants.isNotEmpty()) {
                Surface(
                    color = BackpackDarkPillActive,
                    border = BorderStroke(0.5.dp, BackpackSkyAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${waitingParticipants.size} waiting to join room",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onAdmitAllWaiting?.invoke(activeEvent) }) {
                                Text("Admit All", color = BackpackSkyAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            TextButton(onClick = { showParticipantsSheet = true }) {
                                Text("Review", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Main Video Stage + Floating Overlays (Captions, Broadcasts, Reactions, Toasts, Emoji Picker)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .onGloballyPositioned { coords ->
                        val rect = coords.boundsInWindow().toAndroidRectF().toRect()
                        if (!rect.isEmpty) {
                            onPipSourceRectChanged(rect)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when (val state = uiState) {
                    is LiveCallUiState.Idle,
                    is LiveCallUiState.Connecting -> {
                        val msg = (state as? LiveCallUiState.Connecting)?.statusText ?: "Preparing live session..."
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(color = BackpackPrimaryBrightBlue)
                            Text(
                                text = msg,
                                color = BackpackDarkTextMain,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Connecting securely to Backpack Live",
                                color = BackpackDarkTextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                    is LiveCallUiState.Error -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = BackpackDarkSurface),
                            border = BorderStroke(1.dp, BackpackPrimaryBlue.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WifiOff,
                                    contentDescription = null,
                                    tint = BackpackStatusRed,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "Unable to Connect",
                                    color = BackpackDarkTextMain,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp
                                )
                                Text(
                                    text = state.message,
                                    color = BackpackDarkTextMuted,
                                    fontSize = 13.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = { viewModel.leaveCall() },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Close", color = Color.White)
                                    }
                                    Button(
                                        onClick = {
                                            val hasAudio = ContextCompat.checkSelfPermission(
                                                context, Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            val hasCam = ContextCompat.checkSelfPermission(
                                                context, Manifest.permission.CAMERA
                                            ) == PackageManager.PERMISSION_GRANTED
                                            viewModel.joinSession(session, hasAudio, hasCam)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBrightBlue),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Retry")
                                    }
                                }
                            }
                        }
                    }
                    is LiveCallUiState.Connected -> {
                        LiveCallStageContent(
                            participants = participants,
                            room = viewModel.currentRoom(),
                            stageLayoutMode = stageLayoutMode,
                            pinnedIdentity = pinnedIdentity,
                            isAudioOnlyMode = isAudioOnlyMode,
                            onTogglePin = { viewModel.togglePinParticipant(it) },
                            onClearPin = { viewModel.clearPinnedParticipant() },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    is LiveCallUiState.Ended -> Unit
                }

                // Breakout Broadcast Announcement (top of stage)
                BreakoutBroadcastOverlay(
                    broadcast = breakoutBroadcast,
                    onDismiss = { viewModel.dismissBreakoutBroadcast() },
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                // Floating Reactions Overlay (bottom-right above dock)
                FloatingReactionsOverlay(
                    reactions = activeReactions,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )

                // Stacked Bottom-Stage Overlays: Live Captions, Chat Toast, and Emoji+Hand Picker
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LiveCaptionsOverlay(
                        caption = activeCaption,
                        visible = captionsEnabled && !showReactionPicker,
                        onOpenTranscript = { showTranscriptSheet = true }
                    )
                    IncomingChatToastOverlay(
                        message = if (!showChatSheet) latestChatToast else null,
                        onOpenChat = {
                            showReactionPicker = false
                            showChatSheet = true
                        }
                    )
                    EmojiReactionPickerBar(
                        visible = showReactionPicker,
                        isHandRaised = isHandRaised,
                        onToggleHandRaise = {
                            com.example.core.ui.BackpackHaptics.confirm(view)
                            viewModel.toggleHandRaise()
                        },
                        onSelectEmoji = { emoji ->
                            com.example.core.ui.BackpackHaptics.lightTap(view)
                            viewModel.sendReaction(emoji)
                        },
                        onDismiss = { showReactionPicker = false }
                    )
                }
            }

            // Unique Mobile Floating Dark-Glass Call Control Dock
            val hasActiveOptionIndicator = isAudioOnlyMode || isScreenSharing || breakoutSession?.isActive == true
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color(0xFF0F1B30).copy(alpha = 0.95f),
                border = BorderStroke(1.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.34f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(top = 2.dp, bottom = 10.dp)
                    .widthIn(max = 520.dp)
                    .align(Alignment.CenterHorizontally)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FloatingDockButton(
                        icon = if (isMicEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                        label = if (isMicEnabled) "Mute" else "Unmute",
                        containerColor = if (isMicEnabled) BackpackDarkSurface else BackpackStatusRed,
                        borderColor = if (isMicEnabled) BackpackPrimaryBrightBlue.copy(alpha = 0.45f) else Color.Transparent,
                        testTag = "live_call_mic_btn",
                        onClick = {
                            com.example.core.ui.BackpackHaptics.toggle(view)
                            viewModel.toggleMicrophone()
                        }
                    )

                    FloatingDockButton(
                        icon = if (isCameraEnabled && !isAudioOnlyMode) Icons.Default.Videocam else Icons.Default.VideocamOff,
                        label = if (isAudioOnlyMode) "Saved" else if (isCameraEnabled) "Camera" else "Cam Off",
                        containerColor = when {
                            isAudioOnlyMode -> Color(0xFF1E293B)
                            isCameraEnabled -> BackpackDarkSurface
                            else -> BackpackStatusRed
                        },
                        contentColor = if (isAudioOnlyMode) BackpackDarkTextMuted else Color.White,
                        borderColor = if (isCameraEnabled && !isAudioOnlyMode) BackpackPrimaryBrightBlue.copy(alpha = 0.45f) else Color.Transparent,
                        testTag = "live_call_camera_btn",
                        onClick = {
                            com.example.core.ui.BackpackHaptics.toggle(view)
                            viewModel.toggleCamera()
                        }
                    )

                    FloatingDockButton(
                        icon = Icons.Default.ChatBubbleOutline,
                        label = "Chat",
                        containerColor = if (showChatSheet) BackpackPrimaryBrightBlue else BackpackDarkSurface,
                        borderColor = BackpackPrimaryBlue.copy(alpha = 0.45f),
                        badgeCount = unreadChatCount,
                        testTag = "live_call_chat_btn",
                        onClick = {
                            showReactionPicker = false
                            showChatSheet = true
                        }
                    )

                    FloatingDockButton(
                        icon = if (isHandRaised) Icons.Default.PanTool else Icons.Default.EmojiEmotions,
                        label = if (isHandRaised) "Raised" else "React",
                        containerColor = when {
                            isHandRaised -> BackpackStatusOrange
                            showReactionPicker -> BackpackPrimaryBrightBlue
                            else -> BackpackDarkSurface
                        },
                        contentColor = if (isHandRaised) Color(0xFF0F172A) else Color.White,
                        borderColor = if (isHandRaised) Color(0xFFFDE68A) else BackpackPrimaryBlue.copy(alpha = 0.45f),
                        testTag = "live_call_react_btn",
                        onClick = { showReactionPicker = !showReactionPicker }
                    )

                    FloatingDockButton(
                        icon = Icons.Default.MoreHoriz,
                        label = "More",
                        containerColor = if (showOptionsSheet) BackpackPrimaryBrightBlue else BackpackDarkSurface,
                        borderColor = if (hasActiveOptionIndicator) BackpackSkyAccent else BackpackPrimaryBlue.copy(alpha = 0.45f),
                        showActiveDot = hasActiveOptionIndicator,
                        testTag = "live_call_more_btn",
                        onClick = {
                            showReactionPicker = false
                            showOptionsSheet = true
                        }
                    )

                    FloatingDockButton(
                        icon = Icons.Default.CallEnd,
                        label = if (session.isHost) "End" else "Leave",
                        containerColor = BackpackStatusRed,
                        testTag = "live_call_leave_btn",
                        onClick = { showLeaveConfirm = true }
                    )
                }
            }
        }
    }

    // Live Messages Bottom Sheet
    if (showChatSheet) {
        LiveCallChatSheet(
            messages = chatMessages,
            onSendMessage = { viewModel.sendChatMessage(it) },
            onSendReaction = { viewModel.sendReaction(it) },
            onDismiss = { showChatSheet = false }
        )
    }

    // Live Room Polls Bottom Sheet
    if (showPollsSheet && pollsViewModel != null) {
        LiveCallPollsSheet(
            pollsViewModel = pollsViewModel,
            roomName = session.roomName,
            eventId = session.eventId,
            courseId = session.courseId,
            sessionTitle = session.title,
            canManagePolls = canModerateCall || session.userRole == "guest_speaker" || session.userRole == "speaker",
            onDismiss = { showPollsSheet = false }
        )
    }

    // Call Options & Tools Bottom Sheet (Web Kebab Menu parity)
    if (showOptionsSheet) {
        LiveCallOptionsSheet(
            stageLayoutMode = stageLayoutMode,
            onChangeLayoutMode = { viewModel.setStageLayoutMode(it) },
            isAudioOnlyMode = isAudioOnlyMode,
            onToggleAudioOnly = { viewModel.toggleAudioOnlyMode() },
            captionsEnabled = captionsEnabled,
            captionsCount = liveCaptions.size,
            onToggleCaptions = { viewModel.toggleCaptionsEnabled() },
            onOpenTranscript = { showTranscriptSheet = true },
            isCameraEnabled = isCameraEnabled,
            onFlipCamera = { viewModel.flipCamera() },
            isSpeakerOn = isSpeakerOn,
            onToggleSpeaker = { viewModel.toggleSpeaker() },
            canShareScreen = canShareScreen,
            isScreenSharing = isScreenSharing,
            onToggleScreenShare = toggleScreenShareAction,
            hasPolls = pollsViewModel != null,
            roomPollsCount = roomPollsCount,
            onOpenPolls = { showPollsSheet = true },
            breakoutSession = breakoutSession,
            activeBreakoutRoom = activeBreakoutRoom,
            canManageBreakouts = canManageBreakouts,
            onOpenBreakoutRooms = {
                viewModel.refreshBreakoutState()
                showBreakoutSheet = true
            },
            onReturnToMainRoom = { viewModel.returnToMainRoom() },
            canEnterPip = onEnterPip != null,
            onEnterPip = { onEnterPip?.invoke() },
            onShareInvite = shareInviteAction,
            canModerateCall = canModerateCall,
            raisedHandCount = raisedHandCount,
            activeRingingCallInsCount = activeRingingCallInsCount,
            onOpenCallIn = if (canModerateCall) {
                {
                    viewModel.refreshRoomCallIns()
                    showCallInSheet = true
                }
            } else null,
            onMuteAll = { viewModel.muteAllParticipants() },
            onLowerAllHands = { viewModel.lowerAllHands() },
            onDismiss = { showOptionsSheet = false }
        )
    }

    // Live Transcript Bottom Sheet
    if (showTranscriptSheet) {
        LiveCallTranscriptSheet(
            captions = liveCaptions,
            captionsEnabled = captionsEnabled,
            onToggleCaptions = { viewModel.toggleCaptionsEnabled() },
            onDismiss = { showTranscriptSheet = false }
        )
    }

    // Breakout Rooms Bottom Sheet (Full Web v0.3.0 Creation & Management Parity)
    if (showBreakoutSheet) {
        LiveCallBreakoutSheet(
            breakoutSession = breakoutSession,
            activeBreakoutRoom = activeBreakoutRoom,
            canManageBreakouts = canManageBreakouts,
            canDelegateManagers = canModerateCall,
            participants = participants,
            isSwitching = isSwitchingBreakout,
            isActionBusy = isBreakoutActionBusy,
            breakoutError = breakoutError,
            onClearError = { viewModel.clearBreakoutError() },
            onStartBreakoutRooms = { count, mode, autoMove, durationMins, roomNames, manualAssign ->
                viewModel.startBreakoutRooms(
                    roomCount = count,
                    mode = mode,
                    autoMove = autoMove,
                    durationMinutes = durationMins,
                    roomNames = roomNames,
                    manualAssignments = manualAssign
                )
            },
            onCloseBreakoutRooms = { viewModel.closeBreakoutRooms() },
            onSendBroadcast = { viewModel.sendBreakoutBroadcast(it) },
            onAssignParticipant = { participant, roomId ->
                viewModel.assignParticipantToBreakout(participant, roomId)
            },
            onToggleBreakoutManager = { participant, grant ->
                viewModel.toggleBreakoutManager(participant, grant)
            },
            onJoinRoom = { viewModel.joinBreakoutRoom(it) },
            onReturnToMainRoom = { viewModel.returnToMainRoom() },
            onRefresh = { viewModel.refreshBreakoutState() },
            onDismiss = { showBreakoutSheet = false }
        )
    }

    // Attendees & Moderation Bottom Sheet (Web LiveKitParticipantsPanel parity)
    if (showParticipantsSheet) {
        LiveCallParticipantsSheet(
            participants = participants,
            isHost = session.isHost,
            canModerateCall = canModerateCall,
            moderatorsCount = moderators.size,
            authorizedScreenSharers = authorizedScreenSharers,
            pinnedIdentity = pinnedIdentity,
            activeEvent = activeEvent,
            waitingParticipants = waitingParticipants,
            onAdmitWaitingUser = onAdmitWaitingUser,
            onAdmitAllWaiting = onAdmitAllWaiting,
            onRejectWaitingUser = onRejectWaitingUser,
            onMuteAll = { viewModel.muteAllParticipants() },
            onLowerAllHands = { viewModel.lowerAllHands() },
            onMuteParticipant = { viewModel.muteParticipant(it) },
            onTurnOffParticipantCamera = { viewModel.turnOffParticipantCamera(it) },
            onLowerParticipantHand = { viewModel.lowerParticipantHand(it) },
            onToggleScreenShareAuth = { id, allow -> viewModel.toggleParticipantScreenShareAuth(id, allow) },
            onToggleModerator = { viewModel.toggleParticipantModerator(it) },
            onTogglePin = { viewModel.togglePinParticipant(it) },
            activeRingingCallInsCount = activeRingingCallInsCount,
            onOpenCallIn = if (canModerateCall) {
                {
                    viewModel.refreshRoomCallIns()
                    showCallInSheet = true
                }
            } else null,
            onDismiss = { showParticipantsSheet = false }
        )
    }

    // Host & Moderator Live Call-In Bottom Sheet (Web LiveCallInModal parity)
    if (showCallInSheet && canModerateCall) {
        LiveCallInSheet(
            currentUserId = session.userId,
            courseId = session.courseId,
            activeEvent = activeEvent,
            participants = participants,
            directoryUsers = directoryUsers,
            allCourses = allCourses,
            organizations = organizations,
            enrollmentRequests = enrollmentRequests,
            orgMembers = orgMembers,
            roomCallIns = roomCallIns,
            busyUserIds = busyCallInUserIds,
            errorMessage = callInError,
            onClearError = { viewModel.clearCallInError() },
            onRefresh = { viewModel.refreshRoomCallIns() },
            onInitiateCallIn = { candidate, note ->
                viewModel.initiateCallIn(
                    candidate = candidate,
                    note = note,
                    activeEvent = activeEvent,
                    onPreAdmitWaiting = onAdmitWaitingUser
                )
            },
            onCancelCallIn = { viewModel.cancelCallIn(it) },
            onDismiss = { showCallInSheet = false }
        )
    }

    // Leave / End-for-All Confirmation Dialog
    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            containerColor = BackpackDarkSurface,
            titleContentColor = BackpackDarkTextMain,
            textContentColor = BackpackDarkTextMuted,
            title = { Text(if (session.isHost) "Leave or End Live Session?" else "Leave Live Session?") },
            text = {
                Text(
                    if (session.isHost) {
                        "You can leave the call while keeping it open, or end the live session for everyone."
                    } else {
                        "Are you sure you want to leave ${session.title}?"
                    }
                )
            },
            confirmButton = {
                if (session.isHost) {
                    Button(
                        onClick = {
                            showLeaveConfirm = false
                            viewModel.endCallForAll(activeEvent = activeEvent, scheduleOwnerDocId = scheduleOwnerDocId)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusRed),
                        modifier = Modifier.testTag("live_call_end_all_confirm")
                    ) {
                        Text("End for All")
                    }
                } else {
                    Button(
                        onClick = {
                            showLeaveConfirm = false
                            viewModel.leaveCall()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusRed),
                        modifier = Modifier.testTag("live_call_leave_confirm")
                    ) {
                        Text("Leave")
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (session.isHost) {
                        OutlinedButton(
                            onClick = {
                                showLeaveConfirm = false
                                viewModel.leaveCall()
                            }
                        ) {
                            Text("Just Leave", color = BackpackDarkTextMain)
                        }
                    }
                    TextButton(onClick = { showLeaveConfirm = false }) {
                        Text("Cancel", color = BackpackSkyAccent)
                    }
                }
            }
        )
    }
}

@Composable
private fun FloatingDockButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    testTag: String,
    onClick: () -> Unit,
    contentColor: Color = Color.White,
    borderColor: Color = Color.Transparent,
    badgeCount: Int = 0,
    showActiveDot: Boolean = false
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box {
            Surface(
                onClick = onClick,
                shape = CircleShape,
                color = containerColor,
                border = if (borderColor != Color.Transparent) BorderStroke(1.dp, borderColor) else null,
                modifier = Modifier
                    .size(48.dp)
                    .testTag(testTag)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = contentColor,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
            if (badgeCount > 0) {
                Surface(
                    color = BackpackPrimaryBrightBlue,
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, Color(0xFF0F1B30)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(19.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (badgeCount > 9) "9+" else "$badgeCount",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            } else if (showActiveDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(BackpackSkyAccent)
                        .border(1.5.dp, Color(0xFF0F1B30), CircleShape)
                )
            }
        }
        Text(
            text = label,
            color = BackpackDarkTextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
