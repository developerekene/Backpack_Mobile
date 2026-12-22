package com.example.ui.live

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.PlatformPoll
import com.example.data.model.PollHelpers
import com.example.data.model.PollOption
import com.example.ui.polls.PlatformPollCardView
import com.example.ui.polls.PollsViewModel
import com.example.ui.theme.BackpackPrimaryBlue

/**
 * Native Android Live Call Polls sheet matching Web `LiveCallPollsDrawer.tsx`:
 * Lets attendees vote in real time inside a Live Event call, and lets hosts create
 * or attach live room polls synced via Firestore.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveCallPollsSheet(
    pollsViewModel: PollsViewModel,
    roomName: String,
    eventId: String?,
    courseId: String?,
    sessionTitle: String,
    canManagePolls: Boolean,
    onDismiss: () -> Unit
) {
    val allPolls by pollsViewModel.allPolls.collectAsStateWithLifecycle()
    val myVotes by pollsViewModel.myVotes.collectAsStateWithLifecycle()
    val userProfile by pollsViewModel.userProfile.collectAsStateWithLifecycle()
    val manageableOrgIds by pollsViewModel.manageableOrgIds.collectAsStateWithLifecycle()
    val isSubmitting by pollsViewModel.isSubmitting.collectAsStateWithLifecycle()

    val roomPolls = remember(allPolls, roomName, eventId, courseId) {
        pollsViewModel.getLiveRoomPolls(roomName, eventId, courseId)
    }

    var showQuickCreate by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("single_choice") }
    var opt1 by remember { mutableStateOf("") }
    var opt2 by remember { mutableStateOf("") }
    var opt3 by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Poll, contentDescription = null, tint = BackpackPrimaryBlue)
                    Text(
                        text = "Live Room Polls (${roomPolls.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canManagePolls) {
                        TextButton(onClick = { showQuickCreate = !showQuickCreate }) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = BackpackPrimaryBlue)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (showQuickCreate) "Hide Form" else "New Poll",
                                color = BackpackPrimaryBlue
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Polls", tint = Color.White)
                    }
                }
            }

            if (canManagePolls && showQuickCreate) {
                Surface(
                    color = Color(0xFF1E293B),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = question,
                            onValueChange = { question = it },
                            label = { Text("Quick Poll Question", color = Color(0xFFCBD5E1)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("single_choice" to "Choices", "yes_no" to "Yes / No", "rating" to "1–5").forEach { (k, lbl) ->
                                FilterChip(
                                    selected = format == k,
                                    onClick = { format = k },
                                    label = { Text(lbl, fontSize = 11.sp) }
                                )
                            }
                        }
                        if (format == "single_choice") {
                            OutlinedTextField(
                                value = opt1,
                                onValueChange = { opt1 = it },
                                label = { Text("Option 1", color = Color(0xFFCBD5E1)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = opt2,
                                onValueChange = { opt2 = it },
                                label = { Text("Option 2", color = Color(0xFFCBD5E1)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = opt3,
                                onValueChange = { opt3 = it },
                                label = { Text("Option 3 (optional)", color = Color(0xFFCBD5E1)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        val readyOptions = remember(format, opt1, opt2, opt3) {
                            if (format == "yes_no" || format == "rating") {
                                PollHelpers.defaultOptionsForFormat(format, "live_${System.currentTimeMillis()}")
                            } else {
                                listOf(opt1, opt2, opt3).mapIndexedNotNull { idx, label ->
                                    val c = label.trim()
                                    if (c.isBlank()) null
                                    else PollOption(id = "live_${System.currentTimeMillis()}_${idx + 1}", label = c)
                                }
                            }
                        }

                        Button(
                            onClick = {
                                pollsViewModel.createPoll(
                                    PlatformPoll(
                                        question = question.trim(),
                                        format = format,
                                        options = readyOptions,
                                        category = "Events & Conferences",
                                        courseId = courseId,
                                        eventId = eventId,
                                        eventTitle = sessionTitle,
                                        liveRoomName = roomName,
                                        visibility = "live_room",
                                        resultVisibility = "always",
                                        isAnonymous = true,
                                        allowVoteChange = true
                                    )
                                ) {
                                    question = ""
                                    opt1 = ""
                                    opt2 = ""
                                    opt3 = ""
                                    showQuickCreate = false
                                }
                            },
                            enabled = !isSubmitting && question.isNotBlank() && readyOptions.size >= 2,
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Launch Poll to Room")
                        }
                    }
                }
            }

            if (roomPolls.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (canManagePolls) {
                            "No polls in this live room yet. Tap New Poll to launch one."
                        } else {
                            "No live polls yet. Polls launched by the host will appear here."
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(roomPolls, key = { it.id }) { poll ->
                        PlatformPollCardView(
                            poll = poll,
                            existingVote = myVotes[poll.id],
                            canManage = canManagePolls || PollHelpers.canUserManagePoll(poll, userProfile, manageableOrgIds),
                            isSubmitting = isSubmitting,
                            onCastVote = { optIds, rating -> pollsViewModel.castVote(poll, optIds, rating) },
                            onToggleClose = { pollsViewModel.toggleClosePoll(poll) },
                            onDelete = { pollsViewModel.deletePoll(poll.id) },
                            onShare = {},
                            darkSurface = true
                        )
                    }
                }
            }
        }
    }
}
