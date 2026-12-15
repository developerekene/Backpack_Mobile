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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.data.model.AppEvent
import com.example.data.model.LiveCallSession
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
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

    var showParticipantsSheet by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var permissionsRequested by remember(session.roomName) { mutableStateOf(false) }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioOk = results[Manifest.permission.RECORD_AUDIO] == true
        val camOk = results[Manifest.permission.CAMERA] == true
        viewModel.joinSession(
            session = session,
            hasAudioPermission = audioOk,
            hasCameraPermission = camOk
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
                viewModel.joinSession(session, hasAudioPermission = true, hasCameraPermission = true)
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
        showLeaveConfirm = true
    }

    val waitingParticipants = remember(activeEvent) {
        activeEvent?.waitingRoom?.filter { it.status == "waiting" }.orEmpty()
    }
    val screenSharer = remember(participants) {
        participants.firstOrNull { it.screenShareTrack != null }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Call Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E293B))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = BackpackStatusRed,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "LIVE",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${formatDuration(elapsedSeconds)} • ${participants.size.coerceAtLeast(1)} in room",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { viewModel.toggleSpeaker() },
                        modifier = Modifier.testTag("live_call_speaker_btn")
                    ) {
                        Icon(
                            imageVector = if (isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.Hearing,
                            contentDescription = if (isSpeakerOn) "Speaker On" else "Earpiece",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = { showParticipantsSheet = true },
                        modifier = Modifier.testTag("live_call_participants_btn")
                    ) {
                        if (session.isHost && waitingParticipants.isNotEmpty()) {
                            BadgedBox(badge = { Badge { Text("${waitingParticipants.size}") } }) {
                                Icon(Icons.Default.Groups, contentDescription = "Participants", tint = Color.White)
                            }
                        } else {
                            Icon(Icons.Default.Groups, contentDescription = "Participants", tint = Color.White)
                        }
                    }
                }
            }

            // Status / Screen-Share Notification Banner
            statusBanner?.let { banner ->
                Surface(
                    color = if (isScreenSharing) BackpackStatusGreen.copy(alpha = 0.22f)
                    else BackpackPrimaryBlue.copy(alpha = 0.25f),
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
                                tint = Color.White,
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
                    color = Color(0xFF92400E),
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
                                Text("Admit All", color = Color(0xFF86EFAC), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            TextButton(onClick = { showParticipantsSheet = true }) {
                                Text("Review", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Main Video / Screen-Share Stage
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
                            CircularProgressIndicator(color = BackpackPrimaryBlue)
                            Text(
                                text = msg,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Connecting securely to Backpack Live Event",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp
                            )
                        }
                    }
                    is LiveCallUiState.Error -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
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
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp
                                )
                                Text(
                                    text = state.message,
                                    color = Color(0xFFCBD5E1),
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
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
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
                            // Screen Share Spotlight Layout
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
                                        .border(2.dp, BackpackStatusGreen, RoundedCornerShape(16.dp))
                                ) {
                                    LiveKitVideoSurface(
                                        room = room,
                                        videoTrack = screenSharer.screenShareTrack,
                                        isScreenShare = true,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.72f),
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
                                                tint = BackpackStatusGreen,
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
                                        .height(110.dp)
                                ) {
                                    items(participants, key = { it.sid }) { p ->
                                        ParticipantTile(
                                            participant = p,
                                            room = room,
                                            modifier = Modifier
                                                .width(126.dp)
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
                                            .height(if (cols == 1) 260.dp else 210.dp)
                                    )
                                }
                            }
                        }
                    }
                    is LiveCallUiState.Ended -> Unit
                }
            }

            // Bottom Call Controls Bar
            Surface(
                color = Color(0xFF1E293B),
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallControlButton(
                        icon = if (isMicEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                        label = if (isMicEnabled) "Mute" else "Unmute",
                        containerColor = if (isMicEnabled) Color(0xFF334155) else BackpackStatusRed,
                        testTag = "live_call_mic_btn",
                        onClick = { viewModel.toggleMicrophone() }
                    )

                    CallControlButton(
                        icon = if (isCameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                        label = if (isCameraEnabled) "Camera" else "Cam Off",
                        containerColor = if (isCameraEnabled) Color(0xFF334155) else BackpackStatusRed,
                        testTag = "live_call_camera_btn",
                        onClick = { viewModel.toggleCamera() }
                    )

                    if (isCameraEnabled) {
                        CallControlButton(
                            icon = Icons.Default.Cameraswitch,
                            label = "Flip",
                            containerColor = Color(0xFF334155),
                            testTag = "live_call_flip_cam_btn",
                            onClick = { viewModel.flipCamera() }
                        )
                    }

                    // Web parity: Share Screen button ONLY shown to Host, Guest Speaker, or Host-authorized participants
                    if (canShareScreen) {
                        CallControlButton(
                            icon = if (isScreenSharing) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                            label = if (isScreenSharing) "Stop Share" else "Share",
                            containerColor = if (isScreenSharing) BackpackStatusGreen else BackpackPrimaryBlue,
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

    // Leave / End-for-All Confirmation Dialog
    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            title = { Text(if (session.isHost) "Leave or End Live Session?" else "Leave Live Session?") },
            text = {
                Text(
                    if (session.isHost) {
                        "You can leave the call while keeping it open, or end the live session for all participants."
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

    // Participants & Waiting Room Sheet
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
                        text = "Participants (${participants.size})",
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
                                    Text(w.name.ifBlank { "Participant" }, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    w.role?.let {
                                        Text(it.uppercase(), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onAdmitWaitingUser?.invoke(activeEvent, w.userId) },
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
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
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(BackpackPrimaryBlue.copy(alpha = 0.16f)),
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
                                    Text(
                                        text = if (p.isLocal) "${p.name} (You)" else p.name,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    when {
                                        p.screenShareTrack != null -> Text("Sharing screen", fontSize = 11.sp, color = BackpackStatusGreen)
                                        isAuthSharer -> Text("Screen share allowed", fontSize = 11.sp, color = BackpackPrimaryBlue)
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
                                            tint = if (isAuthSharer) BackpackStatusGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    if (!p.isMicMuted) {
                                        IconButton(onClick = { viewModel.muteParticipant(p.identity) }) {
                                            Icon(
                                                imageVector = Icons.Default.MicOff,
                                                contentDescription = "Mute Participant",
                                                tint = BackpackStatusRed,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                Icon(
                                    imageVector = if (p.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                    contentDescription = if (p.isMicMuted) "Muted" else "Speaking",
                                    tint = if (p.isMicMuted) BackpackStatusRed else BackpackStatusGreen,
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
    modifier: Modifier = Modifier
) {
    val borderColor = if (participant.isSpeaking) BackpackStatusGreen else Color(0xFF334155)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1E293B))
            .border(if (participant.isSpeaking) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (participant.cameraTrack != null && room != null) {
            LiveKitVideoSurface(
                room = room,
                videoTrack = participant.cameraTrack,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(BackpackPrimaryBlue),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = participant.name
                            .split(" ")
                            .take(2)
                            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                            .joinToString("")
                            .ifBlank { "U" },
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (participant.isLocal) "${participant.name} (You)" else participant.name,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Name & Mic pill overlay
        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (participant.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                    contentDescription = null,
                    tint = if (participant.isMicMuted) BackpackStatusRed else BackpackStatusGreen,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (participant.isLocal) "You" else participant.name,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = containerColor,
            modifier = Modifier
                .size(50.dp)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = label,
            color = Color(0xFFCBD5E1),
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
