package com.example.ui.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BackpackDarkBg
import com.example.ui.theme.BackpackDarkBorder
import com.example.ui.theme.BackpackDarkCardNested
import com.example.ui.theme.BackpackDarkSurface
import com.example.ui.theme.BackpackDarkTextMain
import com.example.ui.theme.BackpackDarkTextMuted
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackPrimaryBrightBlue
import com.example.ui.theme.BackpackSkyAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CALL_EMOJI_OPTIONS = listOf("👏", "👍", "❤️", "🔥", "🎉", "😂", "😮", "🙌")

@Composable
fun FloatingReactionsOverlay(
    reactions: List<CallReactionUi>,
    modifier: Modifier = Modifier
) {
    if (reactions.isEmpty()) return
    Column(
        modifier = modifier.padding(end = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        reactions.takeLast(5).forEach { reaction ->
            key(reaction.id) {
                var appeared by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { appeared = true }
                val offsetY by animateFloatAsState(
                    targetValue = if (appeared) -12f else 18f,
                    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                    label = "reactionFloatY"
                )
                val alpha by animateFloatAsState(
                    targetValue = if (appeared) 1f else 0f,
                    animationSpec = tween(durationMillis = 280),
                    label = "reactionAlpha"
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = BackpackDarkSurface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.65f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier.graphicsLayer {
                        translationY = offsetY
                        this.alpha = alpha
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(text = reaction.emoji, fontSize = 18.sp)
                        Text(
                            text = reaction.senderName,
                            color = BackpackDarkTextMain,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 130.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun IncomingChatToastOverlay(
    message: CallChatMessage?,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 },
        modifier = modifier
    ) {
        message?.let { msg ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = BackpackDarkSurface.copy(alpha = 0.95f),
                border = BorderStroke(1.2.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.75f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .clickable(onClick = onOpenChat)
                    .testTag("live_call_chat_toast")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(BackpackPrimaryBlue.copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ChatBubble,
                            contentDescription = "New message",
                            tint = BackpackSkyAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = msg.senderName,
                            color = BackpackSkyAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = msg.text,
                            color = BackpackDarkTextMain,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Reply",
                        color = BackpackPrimaryBrightBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun EmojiReactionPickerBar(
    visible: Boolean,
    isHandRaised: Boolean = false,
    onToggleHandRaise: (() -> Unit)? = null,
    onSelectEmoji: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.92f),
        exit = fadeOut(tween(150)),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = BackpackDarkSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, BackpackPrimaryBlue.copy(alpha = 0.65f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("live_call_emoji_picker")
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onToggleHandRaise != null) {
                    Surface(
                        onClick = {
                            onToggleHandRaise()
                            onDismiss()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (isHandRaised) Color(0xFFF59E0B) else BackpackPrimaryBlue.copy(alpha = 0.25f),
                        border = BorderStroke(
                            1.dp,
                            if (isHandRaised) Color(0xFFFDE68A) else BackpackPrimaryBrightBlue.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_call_picker_hand_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(text = "✋", fontSize = 16.sp)
                            Text(
                                text = if (isHandRaised) "Lower" else "Raise",
                                color = if (isHandRaised) Color(0xFF0F172A) else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(26.dp)
                            .background(BackpackDarkBorder)
                    )
                }
                CALL_EMOJI_OPTIONS.forEachIndexed { idx, emoji ->
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                onSelectEmoji(emoji)
                                onDismiss()
                            }
                            .testTag("live_call_emoji_btn_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = emoji, fontSize = 22.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveCallChatSheet(
    messages: List<CallChatMessage>,
    onSendMessage: (String) -> Unit,
    onSendReaction: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.US) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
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
                .heightIn(min = 380.dp, max = 560.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(BackpackPrimaryBlue.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ChatBubble,
                            contentDescription = null,
                            tint = BackpackSkyAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Live Event Messages",
                            color = BackpackDarkTextMain,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Visible to everyone in this Backpack session",
                            color = BackpackDarkTextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("live_call_chat_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close messages",
                        tint = BackpackDarkTextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = BackpackDarkBorder.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(10.dp))

            // Messages List
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    if (msg.isSystem) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = BackpackDarkCardNested,
                                border = BorderStroke(1.dp, BackpackPrimaryBlue.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = msg.text,
                                    color = BackpackDarkTextMuted,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    } else {
                        val align = if (msg.isLocal) Alignment.End else Alignment.Start
                        val bubbleBg = if (msg.isLocal) BackpackPrimaryBlue else BackpackDarkSurface
                        val bubbleBorder = if (msg.isLocal) {
                            BorderStroke(1.dp, BackpackPrimaryBrightBlue.copy(alpha = 0.8f))
                        } else {
                            BorderStroke(1.dp, BackpackDarkBorder)
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = align
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (msg.isLocal) "${msg.senderName} (You)" else msg.senderName,
                                    color = if (msg.isLocal) BackpackSkyAccent else BackpackDarkTextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val roleBadge = msg.senderRole?.takeIf {
                                    it.equals("Host", ignoreCase = true) ||
                                        it.equals("Moderator", ignoreCase = true) ||
                                        it.equals("Speaker", ignoreCase = true) ||
                                        it.equals("Instructor", ignoreCase = true)
                                }
                                if (roleBadge != null) {
                                    Surface(
                                        color = if (roleBadge.equals("Host", ignoreCase = true)) {
                                            BackpackPrimaryBrightBlue.copy(alpha = 0.22f)
                                        } else {
                                            BackpackDarkCardNested
                                        },
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = if (roleBadge.equals("Moderator", ignoreCase = true)) "Mod" else roleBadge,
                                            color = BackpackSkyAccent,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = timeFormatter.format(Date(msg.timestampMs)),
                                    color = BackpackDarkTextMuted.copy(alpha = 0.75f),
                                    fontSize = 10.sp
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 14.dp,
                                    topEnd = 14.dp,
                                    bottomStart = if (msg.isLocal) 14.dp else 4.dp,
                                    bottomEnd = if (msg.isLocal) 4.dp else 14.dp
                                ),
                                color = bubbleBg,
                                border = bubbleBorder,
                                modifier = Modifier.widthIn(max = 290.dp)
                            ) {
                                Text(
                                    text = msg.text,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick Emoji Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CALL_EMOJI_OPTIONS.take(6).forEach { emoji ->
                    Surface(
                        onClick = { onSendReaction(emoji) },
                        shape = RoundedCornerShape(999.dp),
                        color = BackpackDarkSurface,
                        border = BorderStroke(1.dp, BackpackDarkBorder),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = emoji, fontSize = 16.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Input Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = {
                        Text(
                            text = "Write a message to everyone...",
                            color = BackpackDarkTextMuted,
                            fontSize = 13.sp
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = BackpackDarkTextMain,
                        unfocusedTextColor = BackpackDarkTextMain,
                        focusedBorderColor = BackpackPrimaryBrightBlue,
                        unfocusedBorderColor = BackpackDarkBorder,
                        focusedContainerColor = BackpackDarkSurface,
                        unfocusedContainerColor = BackpackDarkSurface,
                        cursorColor = BackpackSkyAccent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (draft.isNotBlank()) {
                                onSendMessage(draft)
                                draft = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("live_call_chat_input")
                )

                val canSend = draft.isNotBlank()
                Surface(
                    onClick = {
                        if (canSend) {
                            onSendMessage(draft)
                            draft = ""
                        }
                    },
                    shape = CircleShape,
                    color = if (canSend) BackpackPrimaryBrightBlue else BackpackDarkSurface,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("live_call_chat_send_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send message",
                            tint = if (canSend) Color.White else BackpackDarkTextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
