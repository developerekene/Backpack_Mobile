package com.example.ui.live

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.HostOngoingCallInfo
import com.example.data.model.IncomingCallInfo
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Full-screen native phone-call style Incoming Call Dialog shown while the user is actively
 * inside Backpack. Shares the exact same `IncomingLiveCallContent` layout as `IncomingCallActivity`.
 */
@Composable
fun IncomingLiveCallModal(
    incomingCall: IncomingCallInfo?,
    onAccept: (IncomingCallInfo) -> Unit,
    onDismiss: (IncomingCallInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    if (incomingCall == null) return

    Dialog(
        onDismissRequest = { /* Native phone calls require Accept or Decline */ },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        IncomingLiveCallContent(
            incomingCall = incomingCall,
            onAccept = onAccept,
            onDismiss = onDismiss,
            playLocalRingtone = true,
            modifier = modifier
        )
    }
}

/**
 * Shared full-screen Teams / Google Meet style Incoming Call UI used by both the in-app
 * modal and the lock-screen `IncomingCallActivity` launched by `CallStyle` full-screen intents.
 */
@Composable
fun IncomingLiveCallContent(
    incomingCall: IncomingCallInfo,
    onAccept: (IncomingCallInfo) -> Unit,
    onDismiss: (IncomingCallInfo) -> Unit,
    playLocalRingtone: Boolean = true,
    onMuteChanged: (Boolean) -> Unit = {},
    onExpired: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isRingMuted by remember(incomingCall.callKey) { mutableStateOf(false) }
    var acceptDragOffsetY by remember(incomingCall.callKey) { mutableFloatStateOf(0f) }
    val isDirectCallIn = !incomingCall.callInId.isNullOrBlank()
    var remainingSecs by remember(incomingCall.callKey, incomingCall.expiresAtMs) {
        val exp = incomingCall.expiresAtMs
        mutableIntStateOf(
            if (exp != null) kotlin.math.ceil((exp - System.currentTimeMillis()).coerceAtLeast(0L) / 1000.0).toInt()
            else 0
        )
    }

    LaunchedEffect(incomingCall.callKey, incomingCall.expiresAtMs) {
        val exp = incomingCall.expiresAtMs ?: return@LaunchedEffect
        while (true) {
            val left = kotlin.math.ceil((exp - System.currentTimeMillis()).coerceAtLeast(0L) / 1000.0).toInt()
            remainingSecs = left
            if (left <= 0) {
                onExpired()
                break
            }
            delay(1_000L)
        }
    }

    // Manage audible device ringtone + phone vibration pattern cleanly when not already handled by system notification
    DisposableEffect(incomingCall.callKey, isRingMuted, playLocalRingtone) {
        var ringtone: Ringtone? = null
        val vibrator: Vibrator? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()

        if (playLocalRingtone && !isRingMuted) {
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        isLooping = true
                    }
                    play()
                }
            }
            runCatching {
                if (vibrator?.hasVibrator() == true) {
                    val pattern = longArrayOf(0L, 600L, 750L, 600L, 1200L)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(pattern, 0)
                    }
                }
            }
        }

        onDispose {
            runCatching { ringtone?.stop() }
            runCatching { vibrator?.cancel() }
        }
    }

    // Fallback ringtone replay loop on pre-Android 9 devices
    LaunchedEffect(incomingCall.callKey, isRingMuted, playLocalRingtone) {
        if (playLocalRingtone && !isRingMuted && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            while (true) {
                delay(3500L)
                runCatching {
                    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    RingtoneManager.getRingtone(context, uri)?.play()
                }
            }
        }
    }

    val ringTransition = rememberInfiniteTransition(label = "native_call_rings")
    val ring1Progress by ringTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring1"
    )
    val ring2Progress by ringTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, delayMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring2"
    )
    val ring3Progress by ringTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, delayMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring3"
    )
    val answerBounce by ringTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.09f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "answer_bounce"
    )

    val hostInitials = remember(incomingCall.hostName) {
        incomingCall.hostName
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .map { it.first().uppercaseChar() }
            .joinToString("")
            .ifBlank { "BP" }
    }

    // Pressing system back silences the ringer just like a native phone call
    BackHandler {
        if (!isRingMuted) {
            isRingMuted = true
            onMuteChanged(true)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF060E1F),
                        Color(0xFF0E1F3D),
                        Color(0xFF071124),
                        Color(0xFF040812)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("incoming_live_call_modal")
    ) {
            // Subtle atmospheric emerald radial aura behind caller hero
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height * 0.38f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            BackpackStatusGreen.copy(alpha = 0.22f),
                            BackpackPrimaryBlue.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = size.minDimension * 0.62f
                    ),
                    radius = size.minDimension * 0.62f,
                    center = center
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // TOP CALL STATUS BAR
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = BackpackStatusGreen.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.border(
                            1.dp,
                            BackpackStatusGreen.copy(alpha = 0.45f),
                            RoundedCornerShape(999.dp)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .scale(answerBounce)
                                    .clip(CircleShape)
                                    .background(BackpackStatusGreen)
                            )
                            Text(
                                text = when {
                                    isDirectCallIn -> "DIRECT CALL-IN"
                                    incomingCall.isEventCall -> "INCOMING LIVE EVENT"
                                    else -> "INCOMING LIVE CLASS"
                                },
                                color = Color(0xFFA7F3D0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    FilledTonalIconButton(
                        onClick = {
                            val nextMuted = !isRingMuted
                            isRingMuted = nextMuted
                            onMuteChanged(nextMuted)
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.12f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("incoming_call_mute_ring_btn")
                    ) {
                        Icon(
                            imageVector = if (isRingMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = if (isRingMuted) "Unmute Ringtone" else "Silence Ringtone"
                        )
                    }
                }

                // CENTER CALLER HERO (Native Phone Call Layout)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Animated concentric radar ripples around caller avatar
                    Box(
                        modifier = Modifier.size(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        listOf(ring1Progress, ring2Progress, ring3Progress).forEach { progress ->
                            val ringScale = 1f + (progress * 0.92f)
                            val ringAlpha = (1f - progress).coerceIn(0f, 1f) * 0.48f
                            Box(
                                modifier = Modifier
                                    .size(116.dp)
                                    .scale(ringScale)
                                    .clip(CircleShape)
                                    .border(2.dp, BackpackStatusGreen.copy(alpha = ringAlpha), CircleShape)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(BackpackPrimaryBlue, Color(0xFF1D4ED8))
                                    )
                                )
                                .border(3.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = hostInitials,
                                color = Color.White,
                                fontSize = 36.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                        }

                        // Small live video badge anchored on avatar
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = (-42).dp, x = 40.dp)
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(BackpackStatusGreen)
                                .border(2.dp, Color(0xFF0E1F3D), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Text(
                        text = incomingCall.hostName,
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = incomingCall.title,
                        color = Color(0xFFE2E8F0),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )

                    incomingCall.orgName?.ifBlank { null }?.let { org ->
                        Text(
                            text = org,
                            color = Color(0xFF94A3B8),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }

                    incomingCall.callInNote?.trim()?.ifBlank { null }?.let { note ->
                        Surface(
                            color = Color.White.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .padding(horizontal = 20.dp)
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                        ) {
                            Text(
                                text = "\"$note\"",
                                color = Color(0xFFE2E8F0),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Text(
                        text = when {
                            isDirectCallIn && remainingSecs > 0 ->
                                if (isRingMuted) "Ringing (Muted) · ${remainingSecs}s" else "Ringing · ${remainingSecs}s"
                            else -> if (isRingMuted) "Ringing (Muted)..." else "Ringing..."
                        },
                        color = BackpackStatusGreen,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )

                    if (!incomingCall.isEventCall) {
                        Surface(
                            color = Color.White.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInNew,
                                    contentDescription = null,
                                    tint = Color(0xFF93C5FD),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Accepting opens Backpack Web Live Class",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // BOTTOM NATIVE PHONE-CALL ACTION BAR (Decline & Answer / Swipe-Up)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp)
                ) {
                    Text(
                        text = "Tap or swipe up on Accept to answer",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Decline Button (Native Crimson Circle)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                onClick = { onDismiss(incomingCall) },
                                shape = CircleShape,
                                color = BackpackStatusRed,
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .size(76.dp)
                                    .testTag("incoming_call_dismiss_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.CallEnd,
                                        contentDescription = "Decline Call",
                                        tint = Color.White,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Decline",
                                color = Color(0xFFFCA5A5),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Answer / Accept Button (Native Pulsing Emerald Circle + Swipe-Up Gesture)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                onClick = { onAccept(incomingCall) },
                                shape = CircleShape,
                                color = BackpackStatusGreen,
                                shadowElevation = 12.dp,
                                modifier = Modifier
                                    .offset { IntOffset(0, acceptDragOffsetY.roundToInt()) }
                                    .scale(answerBounce)
                                    .size(76.dp)
                                    .pointerInput(incomingCall.callKey) {
                                        detectVerticalDragGestures(
                                            onDragEnd = {
                                                if (acceptDragOffsetY < -110f) {
                                                    onAccept(incomingCall)
                                                }
                                                acceptDragOffsetY = 0f
                                            },
                                            onDragCancel = { acceptDragOffsetY = 0f },
                                            onVerticalDrag = { _, dragAmount ->
                                                acceptDragOffsetY = (acceptDragOffsetY + dragAmount).coerceIn(-180f, 0f)
                                            }
                                        )
                                    }
                                    .testTag("incoming_call_accept_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Call,
                                        contentDescription = "Accept Call",
                                        tint = Color.White,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Accept",
                                color = Color(0xFF86EFAC),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
}

/**
 * Compact persistent banner shown to Hosts (Instructor / Organisation / Super Admin)
 * when they have an active live session running while browsing other screens.
 */
@Composable
fun HostOngoingCallBanner(
    ongoingCall: HostOngoingCallInfo?,
    onReturnToCall: (HostOngoingCallInfo) -> Unit,
    onEndCall: (HostOngoingCallInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = ongoingCall != null,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        ongoingCall?.let { call ->
            val isLiveClass = call.eventId.isNullOrBlank() && !call.courseId.isNullOrBlank()
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF065F46)),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("host_ongoing_call_banner")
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
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34D399))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isLiveClass) "Live Class Active (Web)" else "Live Event Active",
                                color = Color(0xFFA7F3D0),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = call.title,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            onClick = { onEndCall(call) },
                            modifier = Modifier.testTag("host_banner_end_call_btn")
                        ) {
                            Text("End", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Button(
                            onClick = { onReturnToCall(call) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF065F46)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("host_banner_return_call_btn")
                        ) {
                            Text(
                                text = if (isLiveClass) "Open Web" else "Return",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
