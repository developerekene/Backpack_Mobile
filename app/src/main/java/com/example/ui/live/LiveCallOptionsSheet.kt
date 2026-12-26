package com.example.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.example.ui.theme.BackpackDarkBg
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveCallOptionsSheet(
    stageLayoutMode: StageLayoutMode,
    onChangeLayoutMode: (StageLayoutMode) -> Unit,
    isAudioOnlyMode: Boolean,
    onToggleAudioOnly: () -> Unit,
    captionsEnabled: Boolean,
    captionsCount: Int,
    onToggleCaptions: () -> Unit,
    onOpenTranscript: () -> Unit,
    isCameraEnabled: Boolean,
    onFlipCamera: () -> Unit,
    isSpeakerOn: Boolean,
    onToggleSpeaker: () -> Unit,
    canShareScreen: Boolean,
    isScreenSharing: Boolean,
    onToggleScreenShare: () -> Unit,
    hasPolls: Boolean,
    roomPollsCount: Int,
    onOpenPolls: () -> Unit,
    breakoutSession: BreakoutSessionUi?,
    activeBreakoutRoom: BreakoutRoomUi?,
    canManageBreakouts: Boolean = false,
    onOpenBreakoutRooms: () -> Unit,
    onReturnToMainRoom: () -> Unit,
    canEnterPip: Boolean,
    onEnterPip: () -> Unit,
    onShareInvite: () -> Unit,
    canModerateCall: Boolean,
    raisedHandCount: Int,
    activeRingingCallInsCount: Int = 0,
    onOpenCallIn: (() -> Unit)? = null,
    onMuteAll: () -> Unit,
    onLowerAllHands: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BackpackDarkBg,
        contentColor = BackpackDarkTextMain,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BackpackDarkBorder) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Call Options & Tools",
                        color = BackpackDarkTextMain,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "Customize layout, data usage, captions, and session tools",
                        color = BackpackDarkTextMuted,
                        fontSize = 12.sp
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("live_call_options_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close options",
                        tint = BackpackDarkTextMuted
                    )
                }
            }

            // 1. Stage Layout Mode Selector (Web parity: Auto / Grid / Spotlight)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BackpackDarkSurface,
                border = BorderStroke(1.dp, BackpackDarkBorder.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GridView,
                            contentDescription = null,
                            tint = BackpackSkyAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Stage Layout",
                            color = BackpackDarkTextMain,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StageLayoutMode.entries.forEach { mode ->
                            val selected = stageLayoutMode == mode
                            Surface(
                                onClick = { onChangeLayoutMode(mode) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) BackpackPrimaryBrightBlue else BackpackDarkCardNested,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) BackpackSkyAccent else BackpackDarkBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("live_call_layout_${mode.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = mode.label,
                                        color = if (selected) Color.White else BackpackDarkTextMuted,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = stageLayoutMode.subtitle + " · Tap any video tile to pin it on stage.",
                        color = BackpackDarkTextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            // 2. Audio-Only Data Saver & Live Captions Toggles
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BackpackDarkSurface,
                border = BorderStroke(1.dp, BackpackDarkBorder.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(BackpackPrimaryBlue.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DataSaverOn,
                                    contentDescription = null,
                                    tint = BackpackSkyAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Audio-Only Data Saver",
                                    color = BackpackDarkTextMain,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "Pauses incoming video to save mobile data",
                                    color = BackpackDarkTextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Switch(
                            checked = isAudioOnlyMode,
                            onCheckedChange = { onToggleAudioOnly() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = BackpackPrimaryBrightBlue,
                                uncheckedThumbColor = BackpackDarkTextMuted,
                                uncheckedTrackColor = BackpackDarkCardNested
                            ),
                            modifier = Modifier.testTag("live_call_data_saver_switch")
                        )
                    }

                    HorizontalDivider(color = BackpackDarkBorder.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(BackpackPrimaryBlue.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ClosedCaption,
                                    contentDescription = null,
                                    tint = BackpackSkyAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Live Captions",
                                    color = BackpackDarkTextMain,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = if (captionsCount > 0) "$captionsCount transcript lines received"
                                    else "Shows live subtitles when speakers share captions",
                                    color = BackpackDarkTextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Switch(
                            checked = captionsEnabled,
                            onCheckedChange = { onToggleCaptions() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = BackpackPrimaryBrightBlue,
                                uncheckedThumbColor = BackpackDarkTextMuted,
                                uncheckedTrackColor = BackpackDarkCardNested
                            ),
                            modifier = Modifier.testTag("live_call_captions_switch")
                        )
                    }

                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenTranscript()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("live_call_open_transcript_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Subtitles,
                            contentDescription = null,
                            tint = BackpackSkyAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (captionsCount > 0) "Open Live Transcript ($captionsCount)" else "Open Live Transcript",
                            color = BackpackSkyAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // 3. Quick Tools Grid
            Text(
                text = "Session Tools",
                color = BackpackDarkTextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OptionToolCard(
                        icon = if (isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.Hearing,
                        title = if (isSpeakerOn) "Speaker On" else "Earpiece",
                        subtitle = "Audio output",
                        accent = BackpackSkyAccent,
                        testTag = "live_call_opt_speaker",
                        onClick = onToggleSpeaker,
                        modifier = Modifier.weight(1f)
                    )
                    if (isCameraEnabled && !isAudioOnlyMode) {
                        OptionToolCard(
                            icon = Icons.Default.Cameraswitch,
                            title = "Flip Camera",
                            subtitle = "Front / Back",
                            accent = BackpackSkyAccent,
                            testTag = "live_call_opt_flip_cam",
                            onClick = {
                                onFlipCamera()
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else if (hasPolls) {
                        OptionToolCard(
                            icon = Icons.Default.Poll,
                            title = "Live Polls",
                            subtitle = if (roomPollsCount > 0) "$roomPollsCount active" else "View & vote",
                            accent = BackpackPrimaryBrightBlue,
                            badgeText = if (roomPollsCount > 0) "$roomPollsCount" else null,
                            testTag = "live_call_opt_polls",
                            onClick = {
                                onDismiss()
                                onOpenPolls()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OptionToolCard(
                            icon = Icons.Default.Share,
                            title = "Share Invite",
                            subtitle = "Send room link",
                            accent = BackpackSkyAccent,
                            testTag = "live_call_opt_share_top",
                            onClick = {
                                onDismiss()
                                onShareInvite()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (canShareScreen) {
                        OptionToolCard(
                            icon = if (isScreenSharing) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                            title = if (isScreenSharing) "Stop Sharing" else "Share Screen",
                            subtitle = if (isScreenSharing) "Live now" else "Present mobile",
                            accent = if (isScreenSharing) BackpackStatusRed else BackpackPrimaryBrightBlue,
                            testTag = "live_call_opt_screenshare",
                            onClick = {
                                onDismiss()
                                onToggleScreenShare()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val showBreakoutsTool = canManageBreakouts || breakoutSession?.isActive == true || activeBreakoutRoom != null
                    if (hasPolls && isCameraEnabled && !isAudioOnlyMode) {
                        OptionToolCard(
                            icon = Icons.Default.Poll,
                            title = "Live Polls",
                            subtitle = if (roomPollsCount > 0) "$roomPollsCount active" else "View & vote",
                            accent = BackpackPrimaryBrightBlue,
                            badgeText = if (roomPollsCount > 0) "$roomPollsCount" else null,
                            testTag = "live_call_opt_polls_row2",
                            onClick = {
                                onDismiss()
                                onOpenPolls()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else if (showBreakoutsTool) {
                        OptionToolCard(
                            icon = Icons.Default.MeetingRoom,
                            title = if (activeBreakoutRoom != null && !canManageBreakouts) "Main Room" else "Breakouts",
                            subtitle = when {
                                activeBreakoutRoom != null && !canManageBreakouts -> "Leave ${activeBreakoutRoom.name}"
                                breakoutSession?.isActive == true -> "${breakoutSession.rooms.size} rooms open"
                                else -> "Create & manage"
                            },
                            accent = BackpackSkyAccent,
                            badgeText = breakoutSession?.rooms?.size?.takeIf { it > 0 && breakoutSession.isActive }?.toString(),
                            testTag = "live_call_opt_breakouts",
                            onClick = {
                                onDismiss()
                                if (activeBreakoutRoom != null && !canManageBreakouts) {
                                    onReturnToMainRoom()
                                } else {
                                    onOpenBreakoutRooms()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OptionToolCard(
                            icon = Icons.Default.Share,
                            title = "Share Invite",
                            subtitle = "Send room link",
                            accent = BackpackSkyAccent,
                            testTag = "live_call_opt_share",
                            onClick = {
                                onDismiss()
                                onShareInvite()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Third row for PiP + Breakout / Share if not already shown
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (canEnterPip) {
                        OptionToolCard(
                            icon = Icons.Default.PictureInPictureAlt,
                            title = "Mini Player",
                            subtitle = "Picture-in-Picture",
                            accent = BackpackSkyAccent,
                            testTag = "live_call_opt_pip",
                            onClick = {
                                onDismiss()
                                onEnterPip()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val showBreakoutsInRow3 = (canManageBreakouts || breakoutSession?.isActive == true || activeBreakoutRoom != null) &&
                        (hasPolls && isCameraEnabled && !isAudioOnlyMode)
                    if (showBreakoutsInRow3) {
                        OptionToolCard(
                            icon = Icons.Default.MeetingRoom,
                            title = "Breakout Rooms",
                            subtitle = if (breakoutSession?.isActive == true) "${breakoutSession.rooms.size} rooms open"
                            else "Create & manage",
                            accent = BackpackSkyAccent,
                            badgeText = breakoutSession?.rooms?.size?.takeIf { it > 0 && breakoutSession.isActive }?.toString(),
                            testTag = "live_call_opt_breakouts_row3",
                            onClick = {
                                onDismiss()
                                onOpenBreakoutRooms()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OptionToolCard(
                            icon = Icons.Default.Share,
                            title = "Share Invite",
                            subtitle = "Invite via apps",
                            accent = BackpackSkyAccent,
                            testTag = "live_call_opt_share_row3",
                            onClick = {
                                onDismiss()
                                onShareInvite()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4. Host / Moderator Controls
            if (canModerateCall) {
                HorizontalDivider(color = BackpackDarkBorder.copy(alpha = 0.5f))
                Text(
                    text = "Moderation Controls",
                    color = BackpackSkyAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onMuteAll()
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("live_call_opt_mute_all")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MicOff,
                            contentDescription = null,
                            tint = BackpackStatusRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Mute All", color = BackpackStatusRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            onLowerAllHands()
                            onDismiss()
                        },
                        enabled = raisedHandCount > 0,
                        border = BorderStroke(
                            1.dp,
                            if (raisedHandCount > 0) BackpackStatusOrange.copy(alpha = 0.7f) else BackpackDarkBorder
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("live_call_opt_lower_hands")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PanTool,
                            contentDescription = null,
                            tint = if (raisedHandCount > 0) BackpackStatusOrange else BackpackDarkTextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (raisedHandCount > 0) "Lower ($raisedHandCount)" else "No Hands",
                            color = if (raisedHandCount > 0) BackpackStatusOrange else BackpackDarkTextMuted,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
                if (onOpenCallIn != null) {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenCallIn()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = com.example.ui.theme.BackpackStatusGreen,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("live_call_opt_call_in")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhoneInTalk,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (activeRingingCallInsCount > 0) {
                                "Call People In ($activeRingingCallInsCount ringing)"
                            } else {
                                "Call People Into Session"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionToolCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = BackpackDarkSurface,
        border = BorderStroke(1.dp, BackpackDarkBorder.copy(alpha = 0.75f)),
        modifier = modifier
            .heightIn(min = 66.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = title,
                        color = BackpackDarkTextMain,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Surface(
                            color = BackpackPrimaryBrightBlue,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    color = BackpackDarkTextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveCallTranscriptSheet(
    captions: List<CallCaptionEntry>,
    captionsEnabled: Boolean,
    onToggleCaptions: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BackpackDarkBg,
        contentColor = BackpackDarkTextMain,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BackpackDarkBorder) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 340.dp, max = 540.dp)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live Transcript",
                        color = BackpackDarkTextMain,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "Real-time captions shared during this session",
                        color = BackpackDarkTextMuted,
                        fontSize = 12.sp
                    )
                }
                TextButton(onClick = onToggleCaptions) {
                    Text(
                        text = if (captionsEnabled) "Hide Bar" else "Show Bar",
                        color = BackpackSkyAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close transcript", tint = BackpackDarkTextMuted)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = BackpackDarkBorder.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(10.dp))

            if (captions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Subtitles,
                            contentDescription = null,
                            tint = BackpackSkyAccent.copy(alpha = 0.7f),
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Waiting for live captions",
                            color = BackpackDarkTextMain,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "When the host or speakers broadcast live captions, they will appear here automatically.",
                            color = BackpackDarkTextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(captions, key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BackpackDarkSurface,
                            border = BorderStroke(1.dp, BackpackDarkBorder.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = entry.speaker,
                                        color = BackpackSkyAccent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    if (entry.timestamp.isNotBlank()) {
                                        Text(
                                            text = entry.timestamp,
                                            color = BackpackDarkTextMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                Text(
                                    text = entry.text,
                                    color = BackpackDarkTextMain,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveCallBreakoutSheet(
    breakoutSession: BreakoutSessionUi?,
    activeBreakoutRoom: BreakoutRoomUi?,
    canManageBreakouts: Boolean,
    canDelegateManagers: Boolean,
    participants: List<CallParticipantUi>,
    isSwitching: Boolean,
    isActionBusy: Boolean,
    breakoutError: String?,
    onClearError: () -> Unit,
    onStartBreakoutRooms: (
        roomCount: Int,
        mode: String,
        autoMove: Boolean,
        durationMinutes: Int?,
        roomNames: Map<String, String>,
        manualAssignments: Map<String, String>
    ) -> Unit,
    onCloseBreakoutRooms: () -> Unit,
    onSendBroadcast: (String) -> Unit,
    onAssignParticipant: (CallParticipantUi, String) -> Unit,
    onToggleBreakoutManager: (CallParticipantUi, Boolean) -> Unit,
    onJoinRoom: (BreakoutRoomUi) -> Unit,
    onReturnToMainRoom: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    var roomCount by remember { mutableIntStateOf(2) }
    var assignmentMode by remember { mutableStateOf("auto_shuffle") } // "auto_shuffle" | "manual" | "self_select"
    var autoMove by remember { mutableStateOf(true) }
    var selectedDurationMins by remember { mutableStateOf<Int?>(null) } // null = no timer
    var showCustomNames by remember { mutableStateOf(false) }
    val customRoomNames = remember { mutableStateMapOf<Int, String>() }
    val manualAssignments = remember { mutableStateMapOf<String, String>() }
    var broadcastInput by remember { mutableStateOf("") }
    var showAssignSection by remember { mutableStateOf(false) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(breakoutSession?.roundEndsAt, breakoutSession?.closingEndsAt, breakoutSession?.status) {
        while (breakoutSession?.isActive == true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val targetCountdownEnd = if (breakoutSession?.isClosing == true) {
        breakoutSession.closingEndsAt
    } else {
        breakoutSession?.roundEndsAt
    }
    val remainingSec = targetCountdownEnd?.let { ((it - nowMs) / 1000L).coerceAtLeast(0L) }

    val assignableParticipants = remember(participants) {
        participants.filter { !it.isLocal && !it.isHost && !it.isModerator }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BackpackDarkBg,
        contentColor = BackpackDarkTextMain,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BackpackDarkBorder) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 340.dp, max = 620.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Breakout Rooms",
                        color = BackpackDarkTextMain,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = when {
                            breakoutSession?.isClosing == true ->
                                "Closing rooms · ${remainingSec?.let { formatBreakoutCountdown(it) } ?: "Returning soon"}"
                            breakoutSession?.isActive == true -> {
                                val timerPart = remainingSec?.let { " · ${formatBreakoutCountdown(it)} left" }.orEmpty()
                                "Round ${breakoutSession.roundNumber.coerceAtLeast(1)} · ${breakoutSession.rooms.size} rooms open$timerPart"
                            }
                            canManageBreakouts -> "Configure and open breakout rooms for this call"
                            else -> "No breakout rooms are currently open"
                        },
                        color = if (breakoutSession?.isClosing == true) BackpackStatusOrange else BackpackDarkTextMuted,
                        fontSize = 12.sp
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("breakout_refresh_btn")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh breakout rooms", tint = BackpackSkyAccent)
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("breakout_close_sheet_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close breakout rooms", tint = BackpackDarkTextMuted)
                }
            }

            // Error notice
            if (!breakoutError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BackpackStatusRed.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = breakoutError,
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearError) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss error", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Active breakout banner (when inside a breakout room)
            if (activeBreakoutRoom != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BackpackPrimaryBlue.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, BackpackSkyAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Currently in ${activeBreakoutRoom.name}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Tap Main Room to return to the main call anytime",
                                color = BackpackDarkTextMuted,
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = {
                                onDismiss()
                                onReturnToMainRoom()
                            },
                            enabled = !isSwitching,
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBrightBlue),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("breakout_return_main_btn")
                        ) {
                            Text("Main Room", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // MAIN BODY: 3 States (Idle + Can Manage | Idle + Participant | Active/Closing)
            if (breakoutSession == null || !breakoutSession.isActive) {
                if (!canManageBreakouts) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MeetingRoom,
                                contentDescription = null,
                                tint = BackpackDarkTextMuted,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No Active Breakout Rooms",
                                color = BackpackDarkTextMain,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "When the host opens breakout rooms, you can join right from here.",
                                color = BackpackDarkTextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    // Host / Moderator / Breakout Manager Setup Form (Web BreakoutRoomsPanel parity)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Room Count Stepper
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BackpackDarkSurface,
                            border = BorderStroke(1.dp, BackpackDarkBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Number of Rooms",
                                        color = BackpackDarkTextMain,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Up to 20 rooms · ${assignableParticipants.size} attendees ready",
                                        color = BackpackDarkTextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { if (roomCount > 1) roomCount -= 1 },
                                        enabled = roomCount > 1 && !isActionBusy,
                                        modifier = Modifier.testTag("breakout_count_minus")
                                    ) {
                                        Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Decrease room count", tint = BackpackSkyAccent)
                                    }
                                    Text(
                                        text = "$roomCount",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                    IconButton(
                                        onClick = { if (roomCount < 20) roomCount += 1 },
                                        enabled = roomCount < 20 && !isActionBusy,
                                        modifier = Modifier.testTag("breakout_count_plus")
                                    ) {
                                        Icon(Icons.Default.AddCircleOutline, contentDescription = "Increase room count", tint = BackpackSkyAccent)
                                    }
                                }
                            }
                        }

                        // Assignment Mode Selector
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BackpackDarkSurface,
                            border = BorderStroke(1.dp, BackpackDarkBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Assignment Mode",
                                    color = BackpackDarkTextMain,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                val modes = listOf(
                                    Triple("auto_shuffle", "Auto Shuffle", "Split attendees evenly"),
                                    Triple("manual", "Manual", "Pick rooms yourself"),
                                    Triple("self_select", "Self-Select", "Attendees choose")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    modes.forEach { (id, label, _) ->
                                        val selected = assignmentMode == id
                                        Surface(
                                            onClick = { assignmentMode = id },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) BackpackPrimaryBrightBlue else BackpackDarkCardNested,
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) BackpackSkyAccent else BackpackDarkBorder
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("breakout_mode_$id")
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                                Text(
                                                    text = label,
                                                    color = if (selected) Color.White else BackpackDarkTextMuted,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = when (assignmentMode) {
                                        "auto_shuffle" -> "Automatically balances attendees across all rooms."
                                        "manual" -> "Assign specific attendees below or after rooms open."
                                        else -> "Attendees can pick any open room on their device."
                                    },
                                    color = BackpackDarkTextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        // Auto-Move & Optional Timer
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BackpackDarkSurface,
                            border = BorderStroke(1.dp, BackpackDarkBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (assignmentMode != "self_select") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Auto-Move Attendees",
                                                color = BackpackDarkTextMain,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp
                                            )
                                            Text(
                                                text = "Move assigned attendees into rooms automatically",
                                                color = BackpackDarkTextMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                        Switch(
                                            checked = autoMove,
                                            onCheckedChange = { autoMove = it },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = BackpackPrimaryBrightBlue,
                                                uncheckedThumbColor = BackpackDarkTextMuted,
                                                uncheckedTrackColor = BackpackDarkCardNested
                                            ),
                                            modifier = Modifier.testTag("breakout_automove_switch")
                                        )
                                    }
                                    HorizontalDivider(color = BackpackDarkBorder.copy(alpha = 0.5f))
                                }

                                Text(
                                    text = "Session Timer",
                                    color = BackpackDarkTextMain,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                val durations = listOf(null to "No timer", 5 to "5m", 10 to "10m", 15 to "15m", 30 to "30m")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(durations) { (mins, label) ->
                                        val selected = selectedDurationMins == mins
                                        FilterChip(
                                            selected = selected,
                                            onClick = { selectedDurationMins = mins },
                                            label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                containerColor = BackpackDarkCardNested,
                                                labelColor = BackpackDarkTextMuted,
                                                selectedContainerColor = BackpackPrimaryBrightBlue,
                                                selectedLabelColor = Color.White
                                            ),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Collapsible Room Names
                        TextButton(
                            onClick = { showCustomNames = !showCustomNames },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = if (showCustomNames) Icons.Default.ExpandLess else Icons.Default.Edit,
                                contentDescription = null,
                                tint = BackpackSkyAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (showCustomNames) "Hide Custom Room Names" else "Customize Room Names (Optional)",
                                color = BackpackSkyAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }

                        if (showCustomNames) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (idx in 1..roomCount) {
                                    OutlinedTextField(
                                        value = customRoomNames[idx].orEmpty(),
                                        onValueChange = { customRoomNames[idx] = it },
                                        singleLine = true,
                                        placeholder = { Text("Room $idx", color = BackpackDarkTextMuted, fontSize = 13.sp) },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White,
                                            focusedBorderColor = BackpackSkyAccent,
                                            unfocusedBorderColor = BackpackDarkBorder
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        // Pre-start Manual Assignments (when mode == manual)
                        if (assignmentMode == "manual" && assignableParticipants.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = BackpackDarkSurface,
                                border = BorderStroke(1.dp, BackpackDarkBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Assign Attendees Before Starting",
                                        color = BackpackDarkTextMain,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    assignableParticipants.forEach { p ->
                                        val pKey = "id:${p.identity.replace(Regex("\\s+-\\s+[a-z0-9]{4,12}$", RegexOption.IGNORE_CASE), "").trim().lowercase()}"
                                        val selectedRoomKey = manualAssignments[pKey]
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(p.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                items((1..roomCount).toList()) { idx ->
                                                    val rmId = "room-$idx"
                                                    val rmLabel = customRoomNames[idx]?.trim()?.ifBlank { null } ?: "Room $idx"
                                                    val picked = selectedRoomKey == rmId
                                                    FilterChip(
                                                        selected = picked,
                                                        onClick = {
                                                            if (picked) manualAssignments.remove(pKey)
                                                            else manualAssignments[pKey] = rmId
                                                        },
                                                        label = { Text(rmLabel, fontSize = 11.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            containerColor = BackpackDarkCardNested,
                                                            labelColor = BackpackDarkTextMuted,
                                                            selectedContainerColor = BackpackPrimaryBrightBlue,
                                                            selectedLabelColor = Color.White
                                                        ),
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val namesMap = (1..roomCount).associate { idx ->
                                    "room-$idx" to (customRoomNames[idx]?.trim()?.ifBlank { null } ?: "Room $idx")
                                }
                                onStartBreakoutRooms(
                                    roomCount,
                                    assignmentMode,
                                    if (assignmentMode == "self_select") false else autoMove,
                                    selectedDurationMins,
                                    namesMap,
                                    if (assignmentMode == "manual") manualAssignments.toMap() else emptyMap()
                                )
                            },
                            enabled = !isActionBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBrightBlue),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("breakout_start_rooms_btn")
                        ) {
                            if (isActionBusy) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Starting Rooms...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.MeetingRoom, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Start $roomCount Breakout Rooms", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                // Active / Closing Breakout Rooms View
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Host/Manager Broadcast Composer
                    if (canManageBreakouts && !breakoutSession.isClosing) {
                        item(key = "broadcast_composer") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = BackpackDarkSurface,
                                border = BorderStroke(1.dp, BackpackDarkBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Broadcast to All Rooms",
                                        color = BackpackSkyAccent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = broadcastInput,
                                            onValueChange = { broadcastInput = it },
                                            singleLine = true,
                                            placeholder = {
                                                Text(
                                                    "Send an announcement to all rooms...",
                                                    color = BackpackDarkTextMuted,
                                                    fontSize = 12.sp
                                                )
                                            },
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedTextColor = Color.White,
                                                unfocusedTextColor = Color.White,
                                                focusedBorderColor = BackpackSkyAccent,
                                                unfocusedBorderColor = BackpackDarkBorder
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        FilledIconButton(
                                            onClick = {
                                                val text = broadcastInput.trim()
                                                if (text.isNotBlank()) {
                                                    onSendBroadcast(text)
                                                    broadcastInput = ""
                                                }
                                            },
                                            enabled = broadcastInput.trim().isNotBlank() && !isActionBusy,
                                            colors = IconButtonDefaults.filledIconButtonColors(
                                                containerColor = BackpackPrimaryBrightBlue,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier.testTag("breakout_send_broadcast_btn")
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send broadcast")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Rooms List
                    items(breakoutSession.rooms, key = { it.id }) { br ->
                        val isCurrent = activeBreakoutRoom?.id == br.id
                        val isAssigned = breakoutSession.assignedRoomIdForMe == br.id
                        val alreadyVisited = !canManageBreakouts &&
                            br.id in breakoutSession.visitedRoomIdsForMe &&
                            !isCurrent &&
                            !isAssigned
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BackpackDarkSurface,
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isCurrent -> BackpackPrimaryBrightBlue
                                    isAssigned -> BackpackSkyAccent.copy(alpha = 0.6f)
                                    else -> BackpackDarkBorder
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = br.name,
                                            color = BackpackDarkTextMain,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        if (isAssigned) {
                                            Surface(
                                                color = BackpackPrimaryBrightBlue.copy(alpha = 0.22f),
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = "Assigned",
                                                    color = BackpackSkyAccent,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${br.occupantCount} inside · ${br.assignedCount} assigned",
                                        color = BackpackDarkTextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onJoinRoom(br)
                                    },
                                    enabled = !isCurrent && !isSwitching && !breakoutSession.isClosing && !alreadyVisited,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isAssigned) BackpackPrimaryBrightBlue else BackpackPrimaryBlue
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        text = when {
                                            isCurrent -> "Joined"
                                            alreadyVisited -> "Visited"
                                            canManageBreakouts -> "Visit"
                                            else -> "Join"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    // Live Participant Assignment & Breakout Manager Delegation (Hosts / Managers)
                    if (canManageBreakouts && !breakoutSession.isClosing && assignableParticipants.isNotEmpty()) {
                        item(key = "live_assign_toggle") {
                            TextButton(
                                onClick = { showAssignSection = !showAssignSection },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = if (showAssignSection) Icons.Default.ExpandLess else Icons.Default.GroupAdd,
                                    contentDescription = null,
                                    tint = BackpackSkyAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (showAssignSection) "Hide Attendee Assignments" else "Assign Attendees & Managers (${assignableParticipants.size})",
                                    color = BackpackSkyAccent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        if (showAssignSection) {
                            items(assignableParticipants, key = { "assign_${it.identity}" }) { p ->
                                val isMgr = breakoutSession.managers.any {
                                    it.identity.equals(p.identity, ignoreCase = true) ||
                                        it.displayName.equals(p.name, ignoreCase = true)
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = BackpackDarkSurface,
                                    border = BorderStroke(1.dp, BackpackDarkBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = p.name,
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (canDelegateManagers) {
                                                TextButton(
                                                    onClick = { onToggleBreakoutManager(p, !isMgr) },
                                                    enabled = !isActionBusy,
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text(
                                                        text = if (isMgr) "Revoke Mgr" else "Make Mgr",
                                                        color = if (isMgr) BackpackStatusOrange else BackpackSkyAccent,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(breakoutSession.rooms, key = { "${p.identity}_${it.id}" }) { br ->
                                                FilterChip(
                                                    selected = false,
                                                    onClick = { onAssignParticipant(p, br.id) },
                                                    enabled = !isActionBusy,
                                                    label = { Text("Move to ${br.name}", fontSize = 11.sp) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        containerColor = BackpackDarkCardNested,
                                                        labelColor = BackpackDarkTextMain
                                                    ),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Close All Rooms Button (Hosts / Managers)
                    if (canManageBreakouts) {
                        item(key = "close_all_rooms") {
                            OutlinedButton(
                                onClick = onCloseBreakoutRooms,
                                enabled = !isActionBusy && !breakoutSession.isClosing,
                                border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("breakout_close_all_rooms_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloseFullscreen,
                                    contentDescription = null,
                                    tint = BackpackStatusRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (breakoutSession.isClosing) "Closing Breakout Rooms..." else "Close All Breakout Rooms",
                                    color = BackpackStatusRed,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatBreakoutCountdown(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val mins = safe / 60L
    val secs = safe % 60L
    return "%d:%02d".format(mins, secs)
}

