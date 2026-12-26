package com.example.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAndroidRectF
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.graphics.toRect
import com.example.data.model.LiveCallSession
import com.example.ui.theme.BackpackBlueSecondary
import com.example.ui.theme.BackpackDarkBg
import com.example.ui.theme.BackpackDarkCardNested
import com.example.ui.theme.BackpackDarkSurface
import com.example.ui.theme.BackpackPrimaryBrightBlue
import com.example.ui.theme.BackpackSkyAccent
import com.example.ui.theme.BackpackStatusRed
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Draggable in-app floating Picture-in-Picture mini-player shown whenever the user
 * navigates inside Backpack while on an active live call. Keeps audio/video live without
 * disconnecting and lets the user toggle mute, expand back to full screen, or leave.
 */
@Composable
fun LiveCallInAppPipOverlay(
    session: LiveCallSession,
    viewModel: LiveCallViewModel,
    onExpand: () -> Unit,
    onLeaveCall: () -> Unit,
    onPipSourceRectChanged: (android.graphics.Rect?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val participants by viewModel.participants.collectAsState()
    val pinnedIdentity by viewModel.pinnedParticipantIdentity.collectAsState()
    val isMicEnabled by viewModel.isMicEnabled.collectAsState()
    val isAudioOnlyMode by viewModel.isAudioOnlyMode.collectAsState()
    val elapsedSeconds by viewModel.elapsedSeconds.collectAsState()
    val activeBreakoutRoom by viewModel.activeBreakoutRoom.collectAsState()
    val room = viewModel.currentRoom()

    val screenSharer = remember(participants) {
        participants.firstOrNull { it.screenShareTrack != null }
    }
    val spotlight = remember(participants, pinnedIdentity, screenSharer) {
        screenSharer
            ?: participants.firstOrNull { it.identity == pinnedIdentity }
            ?: participants.firstOrNull { !it.isLocal && it.isSpeaking }
            ?: participants.firstOrNull { !it.isLocal }
            ?: participants.firstOrNull()
    }

    val cardWidth = 186.dp
    val cardHeight = 166.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(100f)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        val density = LocalDensity.current
        val maxX = with(density) { (maxWidth - cardWidth).coerceAtLeast(0.dp).toPx() }
        val maxY = with(density) { (maxHeight - cardHeight - 72.dp).coerceAtLeast(0.dp).toPx() }

        // Default position: bottom-right above bottom navigation bar
        var offsetX by remember { mutableFloatStateOf(-1f) }
        var offsetY by remember { mutableFloatStateOf(-1f) }

        val clampedX = (if (offsetX < 0f) maxX else offsetX).coerceIn(0f, maxX)
        val clampedY = (if (offsetY < 0f) maxY else offsetY).coerceIn(0f, maxY)

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = BackpackDarkBg,
            border = BorderStroke(1.5.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.85f)),
            shadowElevation = 14.dp,
            modifier = Modifier
                .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                .size(width = cardWidth, height = cardHeight)
                .pointerInput(maxX, maxY) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val curX = if (offsetX < 0f) maxX else offsetX
                        val curY = if (offsetY < 0f) maxY else offsetY
                        offsetX = (curX + dragAmount.x).coerceIn(0f, maxX)
                        offsetY = (curY + dragAmount.y).coerceIn(0f, maxY)
                    }
                }
                .testTag("live_call_in_app_pip_card")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Live Video / Speaker Stage (tap to expand full screen)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onGloballyPositioned { coords ->
                            val rect = coords.boundsInWindow().toAndroidRectF().toRect()
                            if (!rect.isEmpty) {
                                onPipSourceRectChanged(rect)
                            }
                        }
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF132038), BackpackDarkCardNested)
                            )
                        )
                        .clickable(onClick = onExpand)
                        .testTag("live_call_in_app_pip_video_area"),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        screenSharer?.screenShareTrack != null && room != null -> {
                            LiveKitVideoSurface(
                                room = room,
                                videoTrack = screenSharer.screenShareTrack,
                                isScreenShare = true,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        !isAudioOnlyMode && spotlight?.cameraTrack != null && room != null -> {
                            LiveKitVideoSurface(
                                room = room,
                                videoTrack = spotlight.cameraTrack,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        else -> {
                            val speakerName = spotlight?.name
                                ?: activeBreakoutRoom?.name
                                ?: session.title
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(BackpackPrimaryBrightBlue, BackpackBlueSecondary)
                                            )
                                        )
                                        .border(
                                            width = if (spotlight?.isSpeaking == true) 2.5.dp else 1.dp,
                                            color = if (spotlight?.isSpeaking == true) BackpackSkyAccent else Color.White.copy(alpha = 0.25f),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = speakerName
                                            .split(" ")
                                            .filter { it.isNotBlank() }
                                            .take(2)
                                            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                                            .joinToString("")
                                            .ifBlank { "B" },
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 14.sp
                                    )
                                }
                                Text(
                                    text = speakerName,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Top LIVE + Timer pill
                    Surface(
                        color = Color(0xFF0B1220).copy(alpha = 0.84f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(0.5.dp, BackpackSkyAccent.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(BackpackPrimaryBrightBlue)
                            )
                            Text(
                                text = formatMiniPipDuration(elapsedSeconds),
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Bottom quick controls row (48.dp touch targets preserved via standard IconButton)
                Surface(
                    color = BackpackDarkSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { viewModel.toggleMicrophone() },
                            modifier = Modifier.testTag("live_call_in_app_pip_mic_btn")
                        ) {
                            Icon(
                                imageVector = if (isMicEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                                contentDescription = if (isMicEnabled) "Mute microphone" else "Unmute microphone",
                                tint = if (isMicEnabled) BackpackSkyAccent else BackpackStatusRed,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onExpand,
                            modifier = Modifier.testTag("live_call_in_app_pip_expand_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = "Expand live call",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onLeaveCall,
                            modifier = Modifier.testTag("live_call_in_app_pip_leave_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CallEnd,
                                contentDescription = "Leave live call",
                                tint = BackpackStatusRed,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatMiniPipDuration(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
