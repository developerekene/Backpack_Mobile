package com.example.ui.live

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.model.LiveCallSession
import com.example.ui.theme.BackpackBlueSecondary
import com.example.ui.theme.BackpackDarkBg
import com.example.ui.theme.BackpackDarkBorder
import com.example.ui.theme.BackpackDarkSurface
import com.example.ui.theme.BackpackDarkTextMain
import com.example.ui.theme.BackpackDarkTextMuted
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackPrimaryBrightBlue
import com.example.ui.theme.BackpackSkyAccent
import com.example.ui.theme.BackpackStatusRed

/**
 * Pre-Join Green Room modal allowing users to verify their display name and choose
 * initial microphone and camera settings before entering a Backpack Live Event call.
 */
@Composable
fun LiveCallGreenRoomDialog(
    session: LiveCallSession,
    initialMicOn: Boolean,
    initialCamOn: Boolean,
    onConfirmJoin: (updatedSession: LiveCallSession, micOn: Boolean, camOn: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var displayName by remember(session) { mutableStateOf(session.participantName) }
    var micOn by remember(session) { mutableStateOf(initialMicOn) }
    var camOn by remember(session) { mutableStateOf(initialCamOn) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = BackpackDarkBg,
            border = BorderStroke(1.dp, BackpackPrimaryBlue.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .testTag("live_call_green_room_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_backpack_logo),
                            contentDescription = "Backpack",
                            modifier = Modifier.size(30.dp)
                        )
                        Column {
                            Text(
                                text = "Ready to Join?",
                                color = BackpackDarkTextMain,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp
                            )
                            Text(
                                text = session.title,
                                color = BackpackSkyAccent,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("green_room_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel", tint = BackpackDarkTextMuted)
                    }
                }

                // Stage Preview Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF15233E), BackpackDarkSurface)
                            )
                        )
                        .border(2.dp, BackpackPrimaryBrightBlue, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(BackpackPrimaryBrightBlue, BackpackBlueSecondary))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = displayName.trim()
                                    .split(" ")
                                    .filter { it.isNotBlank() }
                                    .take(2)
                                    .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                                    .joinToString("")
                                    .ifBlank { "B" },
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 22.sp
                            )
                        }
                        Text(
                            text = displayName.trim().ifBlank { session.participantName },
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = when {
                                camOn && micOn -> "Camera & Microphone ready"
                                micOn -> "Audio-only mode (Camera off)"
                                camOn -> "Camera ready (Microphone muted)"
                                else -> "Joining muted with camera off"
                            },
                            color = BackpackSkyAccent,
                            fontSize = 12.sp
                        )
                    }
                }

                // Display Name Input
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name on Call", color = BackpackDarkTextMuted) },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = BackpackSkyAccent) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = BackpackPrimaryBrightBlue,
                        unfocusedBorderColor = BackpackDarkBorder,
                        focusedContainerColor = BackpackDarkSurface,
                        unfocusedContainerColor = BackpackDarkSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("green_room_name_input")
                )

                // Media Toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        onClick = { micOn = !micOn },
                        shape = RoundedCornerShape(14.dp),
                        color = if (micOn) BackpackPrimaryBlue.copy(alpha = 0.22f) else BackpackStatusRed.copy(alpha = 0.22f),
                        border = BorderStroke(
                            1.dp,
                            if (micOn) BackpackPrimaryBrightBlue else BackpackStatusRed
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("green_room_mic_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (micOn) Icons.Default.Mic else Icons.Default.MicOff,
                                contentDescription = null,
                                tint = if (micOn) BackpackSkyAccent else BackpackStatusRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (micOn) "Mic On" else "Mic Off",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    Surface(
                        onClick = { camOn = !camOn },
                        shape = RoundedCornerShape(14.dp),
                        color = if (camOn) BackpackPrimaryBlue.copy(alpha = 0.22f) else BackpackStatusRed.copy(alpha = 0.22f),
                        border = BorderStroke(
                            1.dp,
                            if (camOn) BackpackPrimaryBrightBlue else BackpackStatusRed
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("green_room_cam_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (camOn) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                contentDescription = null,
                                tint = if (camOn) BackpackSkyAccent else BackpackStatusRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (camOn) "Cam On" else "Cam Off",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                // Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BackpackDarkBorder),
                        modifier = Modifier
                            .weight(0.42f)
                            .heightIn(min = 50.dp)
                    ) {
                        Text("Cancel", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            val cleanName = displayName.trim().ifBlank { session.participantName }
                            onConfirmJoin(session.copy(participantName = cleanName), micOn, camOn)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBrightBlue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.58f)
                            .heightIn(min = 50.dp)
                            .testTag("green_room_join_btn")
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Join Live Event", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}
