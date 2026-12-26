package com.example.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AppEvent
import com.example.data.model.EventWaitingParticipant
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
fun LiveCallParticipantsSheet(
    participants: List<CallParticipantUi>,
    isHost: Boolean,
    canModerateCall: Boolean,
    moderatorsCount: Int,
    authorizedScreenSharers: Set<String>,
    pinnedIdentity: String?,
    activeEvent: AppEvent?,
    waitingParticipants: List<EventWaitingParticipant>,
    onAdmitWaitingUser: ((AppEvent, String) -> Unit)?,
    onAdmitAllWaiting: ((AppEvent) -> Unit)?,
    onRejectWaitingUser: ((AppEvent, String) -> Unit)?,
    onMuteAll: () -> Unit,
    onLowerAllHands: () -> Unit,
    onMuteParticipant: (String) -> Unit,
    onTurnOffParticipantCamera: (String) -> Unit,
    onLowerParticipantHand: (String) -> Unit,
    onToggleScreenShareAuth: (String, Boolean) -> Unit,
    onToggleModerator: (CallParticipantUi) -> Unit,
    onTogglePin: (String) -> Unit,
    activeRingingCallInsCount: Int = 0,
    onOpenCallIn: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val raisedCount = remember(participants) { participants.count { it.isHandRaised } }
    val filteredParticipants = remember(participants, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) participants
        else participants.filter {
            it.name.lowercase().contains(q) || (it.roleLabel?.lowercase()?.contains(q) == true)
        }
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
                .heightIn(min = 340.dp, max = 600.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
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
                        text = "In This Call (${participants.size})",
                        color = BackpackDarkTextMain,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Moderators: $moderatorsCount/${LiveCallViewModel.MAX_MODERATORS}",
                            color = BackpackDarkTextMuted,
                            fontSize = 11.sp
                        )
                        if (raisedCount > 0) {
                            Text(
                                text = "· ✋ $raisedCount raised",
                                color = BackpackStatusOrange,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("live_call_participants_close_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close attendees", tint = BackpackDarkTextMuted)
                }
            }

            if (canModerateCall && onOpenCallIn != null) {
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
                        .testTag("live_call_participants_call_in_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneInTalk,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (activeRingingCallInsCount > 0) {
                            "Call People In ($activeRingingCallInsCount ringing)"
                        } else {
                            "Call People In"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }

            // Host / Moderator quick action strip
            if (canModerateCall && (participants.size > 1 || raisedCount > 0)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (participants.size > 1) {
                        OutlinedButton(
                            onClick = onMuteAll,
                            border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_call_participants_mute_all_btn")
                        ) {
                            Icon(Icons.Default.MicOff, contentDescription = null, tint = BackpackStatusRed, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mute All", color = BackpackStatusRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                    if (raisedCount > 0) {
                        OutlinedButton(
                            onClick = onLowerAllHands,
                            border = BorderStroke(1.dp, BackpackStatusOrange.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_call_participants_lower_hands_btn")
                        ) {
                            Icon(Icons.Default.PanTool, contentDescription = null, tint = BackpackStatusOrange, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Lower Hands ($raisedCount)", color = BackpackStatusOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Search bar for larger calls
            if (participants.size > 5) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search attendees...", color = BackpackDarkTextMuted, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = BackpackDarkTextMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = BackpackDarkTextMain,
                        unfocusedTextColor = BackpackDarkTextMain,
                        focusedBorderColor = BackpackPrimaryBrightBlue,
                        unfocusedBorderColor = BackpackDarkBorder,
                        focusedContainerColor = BackpackDarkSurface,
                        unfocusedContainerColor = BackpackDarkSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Waiting Room Queue (Host only)
            if (isHost && activeEvent != null && waitingParticipants.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BackpackDarkSurface,
                    border = BorderStroke(1.dp, BackpackSkyAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Waiting Room (${waitingParticipants.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = BackpackSkyAccent
                            )
                            TextButton(onClick = { onAdmitAllWaiting?.invoke(activeEvent) }) {
                                Text("Admit All", color = BackpackPrimaryBrightBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        waitingParticipants.forEach { w ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BackpackDarkCardNested)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(w.name.ifBlank { "Guest" }, color = BackpackDarkTextMain, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    w.role?.let {
                                        Text(it.uppercase(), fontSize = 10.sp, color = BackpackDarkTextMuted)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onAdmitWaitingUser?.invoke(activeEvent, w.userId) },
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBrightBlue),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Admit", fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { onRejectWaitingUser?.invoke(activeEvent, w.userId) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Decline", color = BackpackDarkTextMain, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Participants List
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(filteredParticipants, key = { it.sid }) { p ->
                    val isAuthSharer = p.identity in authorizedScreenSharers
                    val isPinned = p.identity == pinnedIdentity
                    var showActionsMenu by remember(p.sid) { mutableStateOf(false) }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BackpackDarkSurface,
                        border = BorderStroke(
                            1.dp,
                            if (p.isSpeaking) BackpackPrimaryBrightBlue.copy(alpha = 0.8f)
                            else BackpackDarkBorder.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onTogglePin(p.identity)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(BackpackPrimaryBlue.copy(alpha = 0.2f))
                                        .border(
                                            width = if (p.isSpeaking) 2.dp else 1.dp,
                                            color = if (p.isSpeaking) BackpackPrimaryBrightBlue else BackpackDarkBorder,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = p.name.take(1).uppercase(),
                                        fontWeight = FontWeight.Bold,
                                        color = BackpackSkyAccent,
                                        fontSize = 15.sp
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (p.isLocal) "${p.name} (You)" else p.name,
                                            color = BackpackDarkTextMain,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!p.roleLabel.isNullOrBlank()) {
                                            Surface(
                                                color = when (p.roleLabel) {
                                                    "Host" -> BackpackPrimaryBrightBlue.copy(alpha = 0.22f)
                                                    "Mod" -> Color(0xFF6366F1).copy(alpha = 0.24f)
                                                    else -> BackpackDarkCardNested
                                                },
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = p.roleLabel,
                                                    color = when (p.roleLabel) {
                                                        "Host" -> BackpackSkyAccent
                                                        "Mod" -> Color(0xFFA5B4FC)
                                                        else -> BackpackDarkTextMuted
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        if (p.isHandRaised) {
                                            Surface(
                                                color = BackpackStatusOrange.copy(alpha = 0.2f),
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = "✋",
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val statusText = when {
                                            p.screenShareTrack != null -> "Sharing screen"
                                            p.isSpeaking -> "Speaking"
                                            isPinned -> "Pinned on stage"
                                            isAuthSharer -> "Screen share allowed"
                                            else -> "Tap to pin"
                                        }
                                        Text(
                                            text = statusText,
                                            fontSize = 11.sp,
                                            color = if (p.isSpeaking || p.screenShareTrack != null) BackpackSkyAccent else BackpackDarkTextMuted
                                        )
                                        if (p.connectionQuality != CallConnectionQuality.UNKNOWN) {
                                            ConnectionQualityBars(quality = p.connectionQuality, barMaxHeight = 9f)
                                        }
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (p.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                    contentDescription = if (p.isMicMuted) "Muted" else "Mic active",
                                    tint = if (p.isMicMuted) BackpackStatusRed else BackpackSkyAccent,
                                    modifier = Modifier.size(18.dp)
                                )

                                if (canModerateCall && !p.isLocal && !p.isHost) {
                                    Box {
                                        IconButton(onClick = { showActionsMenu = true }) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = "Manage ${p.name}",
                                                tint = BackpackDarkTextMuted
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showActionsMenu,
                                            onDismissRequest = { showActionsMenu = false },
                                            containerColor = BackpackDarkCardNested
                                        ) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (isPinned) "Unpin from Stage" else "Pin to Stage",
                                                        color = BackpackDarkTextMain
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(Icons.Default.PushPin, contentDescription = null, tint = BackpackSkyAccent)
                                                },
                                                onClick = {
                                                    showActionsMenu = false
                                                    onTogglePin(p.identity)
                                                    onDismiss()
                                                }
                                            )
                                            if (!p.isMicMuted) {
                                                DropdownMenuItem(
                                                    text = { Text("Mute Microphone", color = BackpackStatusRed) },
                                                    leadingIcon = {
                                                        Icon(Icons.Default.MicOff, contentDescription = null, tint = BackpackStatusRed)
                                                    },
                                                    onClick = {
                                                        showActionsMenu = false
                                                        onMuteParticipant(p.identity)
                                                    }
                                                )
                                            }
                                            if (p.cameraTrack != null) {
                                                DropdownMenuItem(
                                                    text = { Text("Turn Off Camera", color = BackpackStatusOrange) },
                                                    leadingIcon = {
                                                        Icon(Icons.Default.VideocamOff, contentDescription = null, tint = BackpackStatusOrange)
                                                    },
                                                    onClick = {
                                                        showActionsMenu = false
                                                        onTurnOffParticipantCamera(p.identity)
                                                    }
                                                )
                                            }
                                            if (p.isHandRaised) {
                                                DropdownMenuItem(
                                                    text = { Text("Lower Hand", color = BackpackStatusOrange) },
                                                    leadingIcon = {
                                                        Icon(Icons.Default.PanTool, contentDescription = null, tint = BackpackStatusOrange)
                                                    },
                                                    onClick = {
                                                        showActionsMenu = false
                                                        onLowerParticipantHand(p.identity)
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (isAuthSharer) "Revoke Screen Share" else "Allow Screen Share",
                                                        color = BackpackDarkTextMain
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        if (isAuthSharer) Icons.Default.StopScreenShare else Icons.Default.ScreenShare,
                                                        contentDescription = null,
                                                        tint = BackpackPrimaryBrightBlue
                                                    )
                                                },
                                                onClick = {
                                                    showActionsMenu = false
                                                    onToggleScreenShareAuth(p.identity, !isAuthSharer)
                                                }
                                            )
                                            if (isHost) {
                                                val modLimitReached = !p.isModerator && moderatorsCount >= LiveCallViewModel.MAX_MODERATORS
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            when {
                                                                p.isModerator -> "Remove Moderator"
                                                                modLimitReached -> "Moderator Limit Reached (${LiveCallViewModel.MAX_MODERATORS})"
                                                                else -> "Make Moderator"
                                                            },
                                                            color = if (modLimitReached) BackpackDarkTextMuted else BackpackSkyAccent
                                                        )
                                                    },
                                                    enabled = !modLimitReached,
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Default.AdminPanelSettings,
                                                            contentDescription = null,
                                                            tint = if (modLimitReached) BackpackDarkTextMuted else BackpackSkyAccent
                                                        )
                                                    },
                                                    onClick = {
                                                        showActionsMenu = false
                                                        onToggleModerator(p)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
