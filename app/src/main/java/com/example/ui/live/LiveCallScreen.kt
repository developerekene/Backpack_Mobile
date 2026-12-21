package com.example.ui.live

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.AppEvent
import com.example.data.model.LiveCallSession
import com.example.ui.theme.BackpackBlueSecondary
import com.example.ui.theme.BackpackDarkBg
import com.example.ui.theme.BackpackDarkBorder
import com.example.ui.theme.BackpackDarkCardNested
import com.example.ui.theme.BackpackDarkPillActive
import com.example.ui.theme.BackpackDarkSurface
import com.example.ui.theme.BackpackDarkTextMain
import com.example.ui.theme.BackpackDarkTextMuted
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackPrimaryBrightBlue
import com.example.ui.theme.BackpackSkyAccent
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import livekit.org.webrtc.RendererCommon
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveCallScreen(
    session: LiveCallSession,
    viewModel: LiveCallViewModel,
    activeEvent: AppEvent? = null,
    scheduleOwnerDocId: String? = null,
    initialMicOn: Boolean = true,
    initialCamOn: Boolean = true,
    isInPipMode: Boolean = false,
    onEnterPip: (() -> Unit)? = null,
    onAdmitWaitingUser: ((AppEvent, String) -> Unit)? = null,
    onAdmitAllWaiting: ((AppEvent) -> Unit)? = null,
    onRejectWaitingUser: ((AppEvent, String) -> Unit)? = null,
    onExitCall: () -> Unit
) {
    val context = LocalContext.current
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

    var showParticipantsSheet by remember { mutableStateOf(false) }
    var showChatSheet by remember { mutableStateOf(false) }
    var showReactionPicker by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var permissionsRequested by remember(session.roomName) { mutableStateOf(false) }

    LaunchedEffect(showChatSheet) {
        viewModel.setChatOpen(showChatSheet)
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

    // Only hosts can run a live event; if the host ends the live event, automatically exit non-host participants
    LaunchedEffect(activeEvent?.liveSessionActive, session.isHost, uiState) {
        if (!session.isHost && activeEvent != null && !activeEvent.liveSessionActive) {
            if (uiState is LiveCallUiState.Connected || uiState is LiveCallUiState.Connecting) {
                viewModel.leaveCall()
            }
        }
    }

    BackHandler {
        when {
            showChatSheet -> showChatSheet = false
            showParticipantsSheet -> showParticipantsSheet = false
            showReactionPicker -> showReactionPicker = false
            else -> showLeaveConfirm = true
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

    // Picture-in-Picture minimal video-only stage
    if (isInPipMode) {
        val room = viewModel.currentRoom()
        val spotlight = screenSharer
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
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(color = BackpackPrimaryBrightBlue, modifier = Modifier.size(28.dp))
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
                        Color(0xFF081020)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Backpack Branded Top Call Header Bar
            Surface(
                color = Color(0xFF101C33),
                border = BorderStroke(0.5.dp, BackpackPrimaryBlue.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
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
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = BackpackPrimaryBrightBlue,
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
                                            text = "LIVE",
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                                Text(
                                    text = session.title,
                                    color = BackpackDarkTextMain,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${formatDuration(elapsedSeconds)} • ${participants.size.coerceAtLeast(1)} online",
                                    color = BackpackDarkTextMuted,
                                    fontSize = 11.sp
                                )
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

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onEnterPip != null) {
                            IconButton(
                                onClick = onEnterPip,
                                modifier = Modifier.testTag("live_call_pip_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureInPictureAlt,
                                    contentDescription = "Picture in Picture",
                                    tint = BackpackDarkTextMain
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.toggleSpeaker() },
                            modifier = Modifier.testTag("live_call_speaker_btn")
                        ) {
                            Icon(
                                imageVector = if (isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.Hearing,
                                contentDescription = if (isSpeakerOn) "Speaker On" else "Earpiece",
                                tint = BackpackDarkTextMain
                            )
                        }
                        IconButton(
                            onClick = {
                                showReactionPicker = false
                                showChatSheet = true
                            },
                            modifier = Modifier.testTag("live_call_header_chat_btn")
                        ) {
                            if (unreadChatCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(containerColor = BackpackPrimaryBrightBlue) {
                                            Text(
                                                text = if (unreadChatCount > 9) "9+" else "$unreadChatCount",
                                                color = Color.White
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.ChatBubbleOutline,
                                        contentDescription = "Messages",
                                        tint = BackpackDarkTextMain
                                    )
                                }
                            } else {
                                Icon(
                                    Icons.Default.ChatBubbleOutline,
                                    contentDescription = "Messages",
                                    tint = BackpackDarkTextMain
                                )
                            }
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
                            .padding(horizontal = 14.dp, vertical = 8.dp),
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
                            .padding(horizontal = 14.dp, vertical = 8.dp),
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

            // Main Video / Screen-Share Stage + Floating Reactions & Message Toast
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(10.dp),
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
                        val room = viewModel.currentRoom()
                        if (screenSharer != null && screenSharer.screenShareTrack != null && room != null) {
                            // Screen Share Spotlight Layout (Backpack Blue border)
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.Black)
                                        .border(2.5.dp, BackpackPrimaryBrightBlue, RoundedCornerShape(16.dp))
                                ) {
                                    LiveKitVideoSurface(
                                        room = room,
                                        videoTrack = screenSharer.screenShareTrack,
                                        isScreenShare = true,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        color = Color(0xFF0A1428).copy(alpha = 0.82f),
                                        border = BorderStroke(1.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.6f)),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Default.ScreenShare,
                                                contentDescription = null,
                                                tint = BackpackSkyAccent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (screenSharer.isLocal) "Your Shared Screen" else "${screenSharer.name}'s Screen",
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                // Filmstrip of participant cameras below shared screen
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(114.dp)
                                ) {
                                    items(participants, key = { it.sid }) { p ->
                                        ParticipantTile(
                                            participant = p,
                                            room = room,
                                            compact = true,
                                            modifier = Modifier
                                                .width(136.dp)
                                                .fillMaxHeight()
                                        )
                                    }
                                }
                            }
                        } else if (participants.size <= 1) {
                            // Single participant full stage
                            val solo = participants.firstOrNull()
                            if (solo != null) {
                                ParticipantTile(
                                    participant = solo,
                                    room = room,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        } else {
                            // Multi-participant responsive video grid
                            val cols = if (participants.size <= 2) 1 else 2
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(cols),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(participants, key = { it.sid }) { p ->
                                    ParticipantTile(
                                        participant = p,
                                        room = room,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(if (cols == 1) 268.dp else 214.dp)
                                    )
                                }
                            }
                        }
                    }
                    is LiveCallUiState.Ended -> Unit
                }

                // Floating Reactions Overlay (bottom-right above controls)
                FloatingReactionsOverlay(
                    reactions = activeReactions,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )

                // Floating Incoming Chat Message Toast & Emoji Picker (bottom-center above controls)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    IncomingChatToastOverlay(
                        message = if (!showChatSheet) latestChatToast else null,
                        onOpenChat = {
                            showReactionPicker = false
                            showChatSheet = true
                        }
                    )
                    EmojiReactionPickerBar(
                        visible = showReactionPicker,
                        onSelectEmoji = { emoji -> viewModel.sendReaction(emoji) },
                        onDismiss = { showReactionPicker = false }
                    )
                }
            }

            // Bottom Backpack Call Controls Bar
            Surface(
                color = Color(0xFF101C33),
                border = BorderStroke(0.5.dp, BackpackPrimaryBlue.copy(alpha = 0.28f)),
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallControlButton(
                        icon = if (isMicEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                        label = if (isMicEnabled) "Mute" else "Unmute",
                        containerColor = if (isMicEnabled) BackpackDarkSurface else BackpackStatusRed,
                        borderColor = if (isMicEnabled) BackpackPrimaryBlue.copy(alpha = 0.45f) else Color.Transparent,
                        testTag = "live_call_mic_btn",
                        onClick = { viewModel.toggleMicrophone() }
                    )

                    CallControlButton(
                        icon = if (isCameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                        label = if (isCameraEnabled) "Camera" else "Cam Off",
                        containerColor = if (isCameraEnabled) BackpackDarkSurface else BackpackStatusRed,
                        borderColor = if (isCameraEnabled) BackpackPrimaryBlue.copy(alpha = 0.45f) else Color.Transparent,
                        testTag = "live_call_camera_btn",
                        onClick = { viewModel.toggleCamera() }
                    )

                    if (isCameraEnabled) {
                        CallControlButton(
                            icon = Icons.Default.Cameraswitch,
                            label = "Flip",
                            containerColor = BackpackDarkSurface,
                            borderColor = BackpackPrimaryBlue.copy(alpha = 0.45f),
                            testTag = "live_call_flip_cam_btn",
                            onClick = { viewModel.flipCamera() }
                        )
                    }

                    CallControlButton(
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

                    CallControlButton(
                        icon = Icons.Default.EmojiEmotions,
                        label = "React",
                        containerColor = if (showReactionPicker) BackpackPrimaryBrightBlue else BackpackDarkSurface,
                        borderColor = BackpackPrimaryBlue.copy(alpha = 0.45f),
                        testTag = "live_call_react_btn",
                        onClick = { showReactionPicker = !showReactionPicker }
                    )

                    CallControlButton(
                        icon = Icons.Default.PanTool,
                        label = if (isHandRaised) "Lower" else "Hand",
                        containerColor = if (isHandRaised) BackpackStatusOrange else BackpackDarkSurface,
                        contentColor = if (isHandRaised) Color(0xFF0F172A) else Color.White,
                        borderColor = if (isHandRaised) Color(0xFFFDE68A) else BackpackPrimaryBlue.copy(alpha = 0.45f),
                        testTag = "live_call_hand_btn",
                        onClick = { viewModel.toggleHandRaise() }
                    )

                    // Web parity: Share Screen button ONLY shown to Host, Guest Speaker, or Host-authorized participants
                    if (canShareScreen) {
                        CallControlButton(
                            icon = if (isScreenSharing) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                            label = if (isScreenSharing) "Stop" else "Share",
                            containerColor = if (isScreenSharing) BackpackPrimaryBrightBlue else BackpackPrimaryBlue,
                            borderColor = BackpackSkyAccent.copy(alpha = 0.6f),
                            testTag = "live_call_screenshare_btn",
                            onClick = {
                                if (isScreenSharing) {
                                    viewModel.stopScreenShare()
                                } else {
                                    val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                                    if (projectionManager != null) {
                                        screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
                                    }
                                }
                            }
                        )
                    }

                    CallControlButton(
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

    // Leave / End-for-All Confirmation Dialog
    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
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
                            Text("Just Leave")
                        }
                    }
                    TextButton(onClick = { showLeaveConfirm = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // Attendees & Waiting Room Sheet
    if (showParticipantsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showParticipantsSheet = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "In This Call (${participants.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    if (session.isHost && participants.size > 1) {
                        TextButton(onClick = { viewModel.muteAllParticipants() }) {
                            Text("Mute All", fontWeight = FontWeight.Bold, color = BackpackStatusRed, fontSize = 12.sp)
                        }
                    }
                }

                if (session.isHost && activeEvent != null && waitingParticipants.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Waiting Room (${waitingParticipants.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = BackpackPrimaryBlue
                        )
                        TextButton(onClick = { onAdmitAllWaiting?.invoke(activeEvent) }) {
                            Text("Admit All", fontWeight = FontWeight.Bold)
                        }
                    }
                    waitingParticipants.forEach { w ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(w.name.ifBlank { "Guest" }, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    w.role?.let {
                                        Text(it.uppercase(), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onAdmitWaitingUser?.invoke(activeEvent, w.userId) },
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("Admit", fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { onRejectWaitingUser?.invoke(activeEvent, w.userId) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("Decline", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    items(participants, key = { it.sid }) { p ->
                        val isAuthSharer = p.identity in authorizedScreenSharers
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(BackpackPrimaryBlue.copy(alpha = 0.16f))
                                        .border(
                                            width = if (p.isSpeaking) 2.dp else 0.dp,
                                            color = if (p.isSpeaking) BackpackPrimaryBrightBlue else Color.Transparent,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = p.name.take(1).uppercase(),
                                        fontWeight = FontWeight.Bold,
                                        color = BackpackPrimaryBlue
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (p.isLocal) "${p.name} (You)" else p.name,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (p.isHandRaised) {
                                            Surface(
                                                color = BackpackStatusOrange.copy(alpha = 0.2f),
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = "✋ Raised",
                                                    color = BackpackStatusOrange,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    when {
                                        p.screenShareTrack != null -> Text("Sharing screen", fontSize = 11.sp, color = BackpackPrimaryBrightBlue)
                                        isAuthSharer -> Text("Screen share allowed", fontSize = 11.sp, color = BackpackPrimaryBlue)
                                        p.isSpeaking -> Text("Speaking", fontSize = 11.sp, color = BackpackPrimaryBrightBlue)
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (session.isHost && !p.isLocal) {
                                    IconButton(
                                        onClick = { viewModel.toggleParticipantScreenShareAuth(p.identity, !isAuthSharer) }
                                    ) {
                                        Icon(
                                            imageVector = if (isAuthSharer) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                                            contentDescription = if (isAuthSharer) "Revoke Screen Share" else "Allow Screen Share",
                                            tint = if (isAuthSharer) BackpackPrimaryBrightBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    if (!p.isMicMuted) {
                                        IconButton(onClick = { viewModel.muteParticipant(p.identity) }) {
                                            Icon(
                                                imageVector = Icons.Default.MicOff,
                                                contentDescription = "Mute Attendee",
                                                tint = BackpackStatusRed,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                Icon(
                                    imageVector = if (p.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                    contentDescription = if (p.isMicMuted) "Muted" else "Active Mic",
                                    tint = if (p.isMicMuted) BackpackStatusRed else BackpackPrimaryBrightBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ParticipantTile(
    participant: CallParticipantUi,
    room: Room?,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    // Backpack Blue active speaker highlight rectangle (never green)
    val borderColor = if (participant.isSpeaking) BackpackPrimaryBrightBlue else BackpackDarkBorder
    val borderWidth = if (participant.isSpeaking) 3.dp else 1.dp
    val displayLabel = if (participant.isLocal) "${participant.name} (You)" else participant.name

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF15233E), BackpackDarkCardNested)
                )
            )
            .border(borderWidth, borderColor, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (participant.cameraTrack != null && room != null) {
            LiveKitVideoSurface(
                room = room,
                videoTrack = participant.cameraTrack,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (compact) 42.dp else 68.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(BackpackPrimaryBrightBlue, BackpackBlueSecondary)
                            )
                        )
                        .border(
                            width = if (participant.isSpeaking) 2.5.dp else 1.dp,
                            color = if (participant.isSpeaking) BackpackSkyAccent else Color.White.copy(alpha = 0.22f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = participant.name
                            .split(" ")
                            .filter { it.isNotBlank() }
                            .take(2)
                            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                            .joinToString("")
                            .ifBlank { "B" },
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (compact) 15.sp else 23.sp
                    )
                }
                if (!compact) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = displayLabel,
                        color = BackpackDarkTextMain,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Top-left Hand Raised badge
        if (participant.isHandRaised) {
            Surface(
                color = BackpackStatusOrange,
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Text(
                    text = if (compact) "✋" else "✋ Hand Raised",
                    color = Color(0xFF0F172A),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = if (compact) 6.dp else 9.dp, vertical = 3.dp)
                )
            }
        }

        // Top-right Active Emoji Reaction badge
        participant.activeReaction?.let { emoji ->
            Surface(
                color = BackpackDarkSurface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, BackpackPrimaryBrightBlue),
                shape = CircleShape,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Text(
                    text = emoji,
                    fontSize = if (compact) 15.sp else 20.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Bottom-left Real User Name & Mic Pill Overlay (Backpack Blue active mic & speaking indicator)
        Surface(
            color = Color(0xFF0A1428).copy(alpha = 0.78f),
            border = BorderStroke(
                width = 1.dp,
                color = if (participant.isSpeaking) BackpackPrimaryBrightBlue else Color.White.copy(alpha = 0.14f)
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (participant.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                    contentDescription = null,
                    tint = if (participant.isMicMuted) BackpackStatusRed else BackpackSkyAccent,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = displayLabel,
                    color = Color.White,
                    fontSize = if (compact) 10.sp else 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = if (compact) 94.dp else 180.dp)
                )
                if (participant.isSpeaking && !compact) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(BackpackPrimaryBrightBlue)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveKitVideoSurface(
    room: Room,
    videoTrack: VideoTrack,
    modifier: Modifier = Modifier,
    isScreenShare: Boolean = false
) {
    key(room) {
        var rendererView by remember { mutableStateOf<TextureViewRenderer?>(null) }
        var isInitialized by remember { mutableStateOf(false) }
        val attachedTrackRef = remember { arrayOfNulls<VideoTrack>(1) }

        DisposableEffect(videoTrack, rendererView, isInitialized) {
            val view = rendererView
            if (view != null && isInitialized) {
                runCatching {
                    videoTrack.addRenderer(view)
                    attachedTrackRef[0] = videoTrack
                }
            }
            onDispose {
                if (view != null) {
                    runCatching { videoTrack.removeRenderer(view) }
                    if (attachedTrackRef[0] === videoTrack) {
                        attachedTrackRef[0] = null
                    }
                }
            }
        }

        AndroidView(
            factory = { ctx ->
                TextureViewRenderer(ctx).apply {
                    id = View.generateViewId()
                    setScalingType(
                        if (isScreenShare) {
                            RendererCommon.ScalingType.SCALE_ASPECT_FIT
                        } else {
                            RendererCommon.ScalingType.SCALE_ASPECT_FILL
                        }
                    )
                    val initOk = runCatching {
                        room.initVideoRenderer(this)
                        true
                    }.getOrDefault(false)
                    rendererView = this
                    isInitialized = initOk
                }
            },
            onRelease = { view ->
                attachedTrackRef[0]?.let { track ->
                    runCatching { track.removeRenderer(view) }
                }
                attachedTrackRef[0] = null
                isInitialized = false
                rendererView = null
                runCatching { view.release() }
            },
            modifier = modifier
        )
    }
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    testTag: String,
    onClick: () -> Unit,
    contentColor: Color = Color.White,
    borderColor: Color = Color.Transparent,
    badgeCount: Int = 0
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box {
            Surface(
                onClick = onClick,
                shape = CircleShape,
                color = containerColor,
                border = if (borderColor != Color.Transparent) BorderStroke(1.dp, borderColor) else null,
                modifier = Modifier
                    .size(50.dp)
                    .testTag(testTag)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = contentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            if (badgeCount > 0) {
                Surface(
                    color = BackpackPrimaryBrightBlue,
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, Color(0xFF101C33)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(20.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (badgeCount > 9) "9+" else "$badgeCount",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
        Text(
            text = label,
            color = BackpackDarkTextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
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
