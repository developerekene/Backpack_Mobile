package com.example.ui.live

import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.BackpackBlueSecondary
import com.example.ui.theme.BackpackDarkBorder
import com.example.ui.theme.BackpackDarkCardNested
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

@Composable
fun LiveCallStageContent(
    participants: List<CallParticipantUi>,
    room: Room?,
    stageLayoutMode: StageLayoutMode,
    pinnedIdentity: String?,
    isAudioOnlyMode: Boolean,
    onTogglePin: (String) -> Unit,
    onClearPin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val screenSharer = remember(participants) {
        participants.firstOrNull { it.screenShareTrack != null }
    }
    val pinnedParticipant = remember(participants, pinnedIdentity) {
        if (pinnedIdentity.isNullOrBlank()) null
        else participants.firstOrNull { it.identity == pinnedIdentity }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            // 1. Active Screen Share Spotlight (highest priority in Auto & Spotlight modes)
            screenSharer != null && screenSharer.screenShareTrack != null && room != null && stageLayoutMode != StageLayoutMode.GRID -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF060B14))
                            .border(2.dp, BackpackPrimaryBrightBlue, RoundedCornerShape(18.dp))
                    ) {
                        LiveKitVideoSurface(
                            room = room,
                            videoTrack = screenSharer.screenShareTrack,
                            isScreenShare = true,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = Color(0xFF0B1220).copy(alpha = 0.86f),
                            border = BorderStroke(1.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(999.dp),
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

                    if (participants.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp)
                        ) {
                            items(participants, key = { it.sid }) { p ->
                                ParticipantTile(
                                    participant = p,
                                    room = room,
                                    compact = true,
                                    isPinned = p.identity == pinnedIdentity,
                                    isAudioOnlyMode = isAudioOnlyMode,
                                    onTapTile = { onTogglePin(p.identity) },
                                    modifier = Modifier
                                        .width(136.dp)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }

            // 2. Solo participant full-stage
            participants.size <= 1 -> {
                val solo = participants.firstOrNull()
                if (solo != null) {
                    ParticipantTile(
                        participant = solo,
                        room = room,
                        isPinned = solo.identity == pinnedIdentity,
                        isAudioOnlyMode = isAudioOnlyMode,
                        onTapTile = { onTogglePin(solo.identity) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // 3. Spotlight Mode or Pinned Participant
            stageLayoutMode == StageLayoutMode.SPOTLIGHT || pinnedParticipant != null -> {
                val hero = pinnedParticipant
                    ?: participants.firstOrNull { !it.isLocal && it.isSpeaking }
                    ?: participants.firstOrNull { it.isHost }
                    ?: participants.firstOrNull { !it.isLocal }
                    ?: participants.first()
                val others = remember(participants, hero.sid) {
                    participants.filterNot { it.sid == hero.sid }
                }
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        ParticipantTile(
                            participant = hero,
                            room = room,
                            isPinned = hero.identity == pinnedIdentity,
                            isAudioOnlyMode = isAudioOnlyMode,
                            onTapTile = { onTogglePin(hero.identity) },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (pinnedParticipant != null) {
                            Surface(
                                onClick = onClearPin,
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFF0B1220).copy(alpha = 0.88f),
                                border = BorderStroke(1.dp, BackpackSkyAccent.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .heightIn(min = 48.dp)
                                    .testTag("live_call_unpin_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PushPin,
                                        contentDescription = "Unpin participant",
                                        tint = BackpackSkyAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Pinned · Unpin",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (others.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp)
                        ) {
                            items(others, key = { it.sid }) { p ->
                                ParticipantTile(
                                    participant = p,
                                    room = room,
                                    compact = true,
                                    isPinned = p.identity == pinnedIdentity,
                                    isAudioOnlyMode = isAudioOnlyMode,
                                    onTapTile = { onTogglePin(p.identity) },
                                    modifier = Modifier
                                        .width(134.dp)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }

            // 4. Two-person mobile split stage (fills container cleanly without empty dead space)
            participants.size == 2 && stageLayoutMode == StageLayoutMode.AUTO -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    participants.forEach { p ->
                        ParticipantTile(
                            participant = p,
                            room = room,
                            isPinned = p.identity == pinnedIdentity,
                            isAudioOnlyMode = isAudioOnlyMode,
                            onTapTile = { onTogglePin(p.identity) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }

            // 5. Multi-participant responsive Grid (Auto 3+ or explicit Grid mode)
            else -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val cols = if (maxWidth > 620.dp && participants.size >= 5) 3 else 2
                    val rowsVisible = if (participants.size <= 4) 2 else 3
                    val spacing = 8.dp
                    val tileHeight = ((maxHeight - spacing * (rowsVisible - 1)) / rowsVisible)
                        .coerceIn(168.dp, 280.dp)

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(cols),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(participants, key = { it.sid }) { p ->
                            ParticipantTile(
                                participant = p,
                                room = room,
                                isPinned = p.identity == pinnedIdentity,
                                isAudioOnlyMode = isAudioOnlyMode,
                                onTapTile = { onTogglePin(p.identity) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(tileHeight)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ParticipantTile(
    participant: CallParticipantUi,
    room: Room?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    isPinned: Boolean = false,
    isAudioOnlyMode: Boolean = false,
    onTapTile: (() -> Unit)? = null
) {
    // Backpack Signature Blue/Cyan active speaker highlight (strictly never green)
    val animatedBorderColor by animateColorAsState(
        targetValue = when {
            participant.isSpeaking -> BackpackPrimaryBrightBlue
            isPinned -> BackpackSkyAccent.copy(alpha = 0.72f)
            else -> Color.White.copy(alpha = 0.09f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "speakerBorderColor"
    )
    val borderWidth = if (participant.isSpeaking) 2.5.dp else if (isPinned) 1.5.dp else 1.dp
    val displayLabel = if (participant.isLocal) "${participant.name} (You)" else participant.name
    val cornerRadius = if (compact) 14.dp else 18.dp

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF132038), BackpackDarkCardNested)
                )
            )
            .border(borderWidth, animatedBorderColor, RoundedCornerShape(cornerRadius))
            .then(
                if (onTapTile != null) Modifier.clickable(onClick = onTapTile) else Modifier
            )
            .testTag("live_call_tile_${participant.sid}"),
        contentAlignment = Alignment.Center
    ) {
        if (!isAudioOnlyMode && participant.cameraTrack != null && room != null) {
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
                        .size(if (compact) 44.dp else 72.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(BackpackPrimaryBrightBlue, BackpackBlueSecondary)
                            )
                        )
                        .border(
                            width = if (participant.isSpeaking) 3.dp else 1.5.dp,
                            color = if (participant.isSpeaking) BackpackSkyAccent else Color.White.copy(alpha = 0.2f),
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
                        fontSize = if (compact) 15.sp else 24.sp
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
                    if (isAudioOnlyMode) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Audio-Only Mode",
                            color = BackpackSkyAccent.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Web-signature right-edge vertical Backpack Cyan-Blue speaking glow bar
        if (participant.isSpeaking) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp)
                    .width(4.dp)
                    .height(if (compact) 22.dp else 36.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(BackpackSkyAccent, BackpackPrimaryBrightBlue, BackpackPrimaryBlue)
                        )
                    )
            )
        }

        // Top-left: Hand Raised or Role Pill
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (participant.isHandRaised) {
                Surface(
                    color = BackpackStatusOrange,
                    shape = RoundedCornerShape(999.dp),
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = if (compact) "✋" else "✋ Hand Raised",
                        color = Color(0xFF0F172A),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = if (compact) 6.dp else 9.dp, vertical = 3.dp)
                    )
                }
            }
            if (!compact && !participant.roleLabel.isNullOrBlank()) {
                val badgeBg = when (participant.roleLabel) {
                    "Host" -> BackpackPrimaryBrightBlue.copy(alpha = 0.88f)
                    "Mod" -> Color(0xFF6366F1).copy(alpha = 0.88f)
                    else -> Color(0xFF0F172A).copy(alpha = 0.82f)
                }
                Surface(
                    color = badgeBg,
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = participant.roleLabel.uppercase(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Top-right: Active Emoji Reaction badge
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

        // Bottom-left: Frosted glass Name + Mic + Signal Pill
        Surface(
            color = Color(0xFF0B1220).copy(alpha = 0.82f),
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
                    modifier = Modifier.widthIn(max = if (compact) 90.dp else 175.dp)
                )
                if (!compact && participant.connectionQuality != CallConnectionQuality.UNKNOWN) {
                    Spacer(modifier = Modifier.width(6.dp))
                    ConnectionQualityBars(quality = participant.connectionQuality, barMaxHeight = 10f)
                }
            }
        }
    }
}

@Composable
fun ConnectionQualityBars(
    quality: CallConnectionQuality,
    modifier: Modifier = Modifier,
    barMaxHeight: Float = 12f
) {
    val activeBars = when (quality) {
        CallConnectionQuality.EXCELLENT -> 3
        CallConnectionQuality.GOOD -> 2
        CallConnectionQuality.POOR -> 1
        CallConnectionQuality.LOST -> 0
        CallConnectionQuality.UNKNOWN -> 3
    }
    val activeColor = when (quality) {
        CallConnectionQuality.EXCELLENT -> BackpackSkyAccent
        CallConnectionQuality.GOOD -> BackpackPrimaryBrightBlue
        CallConnectionQuality.POOR -> BackpackStatusOrange
        CallConnectionQuality.LOST -> BackpackStatusRed
        CallConnectionQuality.UNKNOWN -> BackpackDarkTextMuted
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(0.45f, 0.72f, 1.0f).forEachIndexed { idx, factor ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((barMaxHeight * factor).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(
                        if (idx < activeBars) activeColor else Color.White.copy(alpha = 0.2f)
                    )
            )
        }
    }
}

@Composable
fun LiveCaptionsOverlay(
    caption: CallCaptionEntry?,
    visible: Boolean,
    onOpenTranscript: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible && caption != null,
        enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 },
        modifier = modifier
    ) {
        caption?.let { entry ->
            Surface(
                onClick = onOpenTranscript,
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0B1220).copy(alpha = 0.90f),
                border = BorderStroke(1.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.45f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .testTag("live_call_caption_bar")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BackpackPrimaryBrightBlue.copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = "CC",
                            color = BackpackSkyAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.speaker,
                            color = BackpackSkyAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry.text,
                            color = Color.White,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BreakoutBroadcastOverlay(
    broadcast: BreakoutBroadcastUi?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = broadcast != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { -it / 2 },
        exit = fadeOut(tween(180)),
        modifier = modifier
    ) {
        broadcast?.let { bc ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF1E293B).copy(alpha = 0.96f),
                border = BorderStroke(1.2.dp, BackpackStatusOrange.copy(alpha = 0.75f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Campaign,
                        contentDescription = null,
                        tint = BackpackStatusOrange,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Announcement from ${bc.senderName}",
                            color = BackpackStatusOrange,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = bc.message,
                            color = Color.White,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss announcement",
                            tint = BackpackDarkTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LiveKitVideoSurface(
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
