package com.example.ui.live

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AppEvent
import com.example.data.model.LiveCallSession
import com.example.data.repository.EventsRepository
import com.example.data.repository.LiveKitTokenClient
import com.example.util.ScreenShareForegroundService
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.DataPublishReliability
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import io.livekit.android.room.track.screencapture.ScreenCaptureParams
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CallParticipantUi(
    val sid: String,
    val identity: String,
    val name: String,
    val isLocal: Boolean,
    val isSpeaking: Boolean,
    val isMicMuted: Boolean,
    val isHandRaised: Boolean = false,
    val activeReaction: String? = null,
    val cameraTrack: VideoTrack?,
    val screenShareTrack: VideoTrack?
)

data class CallChatMessage(
    val id: String,
    val senderIdentity: String,
    val senderName: String,
    val text: String,
    val timestampMs: Long,
    val isLocal: Boolean,
    val isSystem: Boolean = false
)

data class CallReactionUi(
    val id: String,
    val senderIdentity: String,
    val senderName: String,
    val emoji: String,
    val timestampMs: Long
)

sealed interface LiveCallUiState {
    data object Idle : LiveCallUiState
    data class Connecting(val statusText: String = "Connecting to live event...") : LiveCallUiState
    data object Connected : LiveCallUiState
    data class Error(val message: String) : LiveCallUiState
    data object Ended : LiveCallUiState
}

class LiveCallViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val eventsRepository = EventsRepository(appContext)

    private var room: Room? = null
    private var roomEventsJob: Job? = null
    private var durationTimerJob: Job? = null
    private var toastClearJob: Job? = null
    private var statusBannerClearJob: Job? = null
    private var localIdentity: String = ""
    private var isChatOpen: Boolean = false

    private val remoteDisplayNames = mutableMapOf<String, String>()
    private val participantReactions = mutableMapOf<String, String>()
    private val seenChatIds = LinkedHashSet<String>()

    private val _session = MutableStateFlow<LiveCallSession?>(null)
    val session: StateFlow<LiveCallSession?> = _session

    private val _uiState = MutableStateFlow<LiveCallUiState>(LiveCallUiState.Idle)
    val uiState: StateFlow<LiveCallUiState> = _uiState

    private val _participants = MutableStateFlow<List<CallParticipantUi>>(emptyList())
    val participants: StateFlow<List<CallParticipantUi>> = _participants

    private val _isMicEnabled = MutableStateFlow(false)
    val isMicEnabled: StateFlow<Boolean> = _isMicEnabled

    private val _isCameraEnabled = MutableStateFlow(false)
    val isCameraEnabled: StateFlow<Boolean> = _isCameraEnabled

    private val _isScreenSharing = MutableStateFlow(false)
    val isScreenSharing: StateFlow<Boolean> = _isScreenSharing

    private val _authorizedScreenSharers = MutableStateFlow<Set<String>>(emptySet())
    val authorizedScreenSharers: StateFlow<Set<String>> = _authorizedScreenSharers

    private val _canShareScreen = MutableStateFlow(false)
    val canShareScreen: StateFlow<Boolean> = _canShareScreen

    private val _isSpeakerOn = MutableStateFlow(true)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn

    private val _elapsedSeconds = MutableStateFlow(0L)
    val elapsedSeconds: StateFlow<Long> = _elapsedSeconds

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner

    private val _chatMessages = MutableStateFlow<List<CallChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<CallChatMessage>> = _chatMessages

    private val _unreadChatCount = MutableStateFlow(0)
    val unreadChatCount: StateFlow<Int> = _unreadChatCount

    private val _latestChatToast = MutableStateFlow<CallChatMessage?>(null)
    val latestChatToast: StateFlow<CallChatMessage?> = _latestChatToast

    private val _isHandRaised = MutableStateFlow(false)
    val isHandRaised: StateFlow<Boolean> = _isHandRaised

    private val _raisedHands = MutableStateFlow<Set<String>>(emptySet())
    val raisedHands: StateFlow<Set<String>> = _raisedHands

    private val _activeReactions = MutableStateFlow<List<CallReactionUi>>(emptyList())
    val activeReactions: StateFlow<List<CallReactionUi>> = _activeReactions

    fun currentRoom(): Room? = room

    fun setChatOpen(open: Boolean) {
        isChatOpen = open
        if (open) {
            _unreadChatCount.value = 0
            _latestChatToast.value = null
        }
    }

    private fun showTemporaryBanner(message: String, durationMs: Long = 3500L) {
        _statusBanner.value = message
        statusBannerClearJob?.cancel()
        statusBannerClearJob = viewModelScope.launch {
            delay(durationMs)
            if (_statusBanner.value == message && !_isScreenSharing.value) {
                _statusBanner.value = null
            }
        }
    }

    private fun recomputeCanShareScreen() {
        val currentSession = _session.value
        if (currentSession == null) {
            _canShareScreen.value = false
            return
        }
        val isSpeaker = currentSession.userRole == "guest_speaker" || currentSession.userRole == "speaker"
        val authSet = _authorizedScreenSharers.value
        val allowed = currentSession.isHost ||
            isSpeaker ||
            (localIdentity.isNotBlank() && localIdentity in authSet) ||
            (currentSession.userId.isNotBlank() && currentSession.userId in authSet)
        _canShareScreen.value = allowed

        // Web parity: immediately stop screen share if permission is revoked mid-call
        if (!allowed && _isScreenSharing.value) {
            stopScreenShare()
            showTemporaryBanner("The host revoked screen sharing permission.")
        }
    }

    fun joinSession(
        session: LiveCallSession,
        hasAudioPermission: Boolean,
        hasCameraPermission: Boolean,
        joinWithMicOn: Boolean = true,
        joinWithCamOn: Boolean = true
    ) {
        if (_session.value?.roomName == session.roomName && _uiState.value is LiveCallUiState.Connected) {
            return
        }
        cleanupRoomInternal()
        _session.value = session
        _authorizedScreenSharers.value = emptySet()
        _uiState.value = LiveCallUiState.Connecting("Connecting to ${session.title}...")
        _elapsedSeconds.value = 0L
        _statusBanner.value = null
        _chatMessages.value = listOf(
            CallChatMessage(
                id = "sys_welcome_${System.currentTimeMillis()}",
                senderIdentity = "system",
                senderName = "Backpack Live",
                text = "Connected to \"${session.title}\". Live chat, reactions, and hand raising are active.",
                timestampMs = System.currentTimeMillis(),
                isLocal = false,
                isSystem = true
            )
        )
        _unreadChatCount.value = 0
        _latestChatToast.value = null

        val resolvedDisplayName = session.participantName.trim()
            .takeIf { it.isNotBlank() && !it.equals("Participant", ignoreCase = true) }
            ?: "Backpack User"
        val cleanBase = resolvedDisplayName
            .replace(Regex("[^\\w\\s.-]"), "")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(26)
            .ifBlank { "Backpack User" }
        val instanceTag = (System.currentTimeMillis() % 100000).toString()
        localIdentity = "$cleanBase - $instanceTag"
        recomputeCanShareScreen()

        viewModelScope.launch {
            val tokenResult = LiveKitTokenClient.fetchToken(
                roomName = session.roomName,
                participantIdentity = localIdentity,
                participantName = resolvedDisplayName,
                userId = session.userId,
                role = session.userRole,
                isHost = session.isHost,
                courseId = session.courseId,
                eventId = session.eventId
            )

            val tokenData = tokenResult.getOrElse { err ->
                _uiState.value = LiveCallUiState.Error(err.message ?: "Unable to join live event.")
                return@launch
            }

            try {
                val lkRoom = LiveKit.create(appContext)
                room = lkRoom
                observeRoomEvents(lkRoom)

                _uiState.value = LiveCallUiState.Connecting("Joining live event room...")
                lkRoom.connect(url = tokenData.wsUrl, token = tokenData.token)

                applySpeakerRouting(true)
                _isSpeakerOn.value = true

                if (hasAudioPermission && joinWithMicOn) {
                    runCatching { lkRoom.localParticipant.setMicrophoneEnabled(true) }
                        .onSuccess { _isMicEnabled.value = true }
                } else {
                    _isMicEnabled.value = false
                }

                if (hasCameraPermission && joinWithCamOn) {
                    runCatching { lkRoom.localParticipant.setCameraEnabled(true) }
                        .onSuccess { _isCameraEnabled.value = true }
                } else {
                    _isCameraEnabled.value = false
                }

                _uiState.value = LiveCallUiState.Connected
                broadcastLocalProfile(lkRoom, session)
                requestRemoteProfiles(lkRoom)
                refreshParticipants()
                startDurationTimer()
            } catch (e: Exception) {
                Log.e("LiveCallViewModel", "Live event connection failed", e)
                cleanupRoomInternal()
                val safeMsg = (e.message ?: "Failed to connect to live event.")
                    .replace(Regex("livekit", RegexOption.IGNORE_CASE), "live event")
                _uiState.value = LiveCallUiState.Error(safeMsg)
            }
        }
    }

    private fun observeRoomEvents(lkRoom: Room) {
        roomEventsJob?.cancel()
        roomEventsJob = viewModelScope.launch {
            lkRoom.events.collect { event ->
                when (event) {
                    is RoomEvent.Disconnected -> {
                        ScreenShareForegroundService.stop(appContext)
                        _isScreenSharing.value = false
                        if (_uiState.value is LiveCallUiState.Connected) {
                            _uiState.value = LiveCallUiState.Ended
                        }
                    }
                    is RoomEvent.Reconnecting -> {
                        _statusBanner.value = "Connection unstable. Reconnecting..."
                    }
                    is RoomEvent.Reconnected -> {
                        _statusBanner.value = null
                        _session.value?.let { broadcastLocalProfile(lkRoom, it) }
                        requestRemoteProfiles(lkRoom)
                        refreshParticipants()
                    }
                    is RoomEvent.DataReceived -> {
                        handleDataPacket(
                            bytes = event.data,
                            sender = event.participant,
                            topic = event.topic,
                            lkRoom = lkRoom
                        )
                    }
                    is RoomEvent.ParticipantConnected -> {
                        // Sync current profile, hand state, and screen-share authorizations to newly joined participants
                        _session.value?.let { broadcastLocalProfile(lkRoom, it) }
                        if (_isHandRaised.value) {
                            publishHandRaiseState(lkRoom, true)
                        }
                        if (_session.value?.isHost == true && _authorizedScreenSharers.value.isNotEmpty()) {
                            publishScreenShareAuth(lkRoom, _authorizedScreenSharers.value, null, null)
                        }
                        refreshParticipants()
                    }
                    is RoomEvent.ParticipantDisconnected -> {
                        val disconnectedId = event.participant.identity?.value.orEmpty()
                        if (disconnectedId.isNotBlank()) {
                            _raisedHands.value = _raisedHands.value - disconnectedId
                            participantReactions.remove(disconnectedId)
                        }
                        refreshParticipants()
                    }
                    is RoomEvent.ParticipantNameChanged,
                    is RoomEvent.ParticipantMetadataChanged,
                    is RoomEvent.TrackSubscribed,
                    is RoomEvent.TrackUnsubscribed,
                    is RoomEvent.TrackPublished,
                    is RoomEvent.TrackUnpublished,
                    is RoomEvent.TrackMuted,
                    is RoomEvent.TrackUnmuted,
                    is RoomEvent.ActiveSpeakersChanged -> {
                        refreshParticipants()
                    }
                    else -> Unit
                }
            }
        }
    }

    /**
     * Speaks both the official Web LiveKit Chat protocol (`lk-chat` / `lk.chat`)
     * and Backpack's cross-platform data channel protocol (`bp-profile`, `bp-chat`,
     * `bp-reaction`, `bp-hand-raise`, `bp-screenshare-auth`, `bp-host-media-control`, `bp-room-ended`).
     */
    private fun handleDataPacket(
        bytes: ByteArray,
        sender: Participant?,
        topic: String?,
        lkRoom: Room
    ) {
        val rawText = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()?.trim() ?: return
        val currentSession = _session.value ?: return
        val myLkIdentity = lkRoom.localParticipant.identity?.value ?: localIdentity
        val senderIdentity = sender?.identity?.value.orEmpty()

        // 1. Official LiveKit Web <VideoConference /> Chat topic ("lk-chat" / "lk.chat")
        if (topic.equals("lk-chat", ignoreCase = true) || topic.equals("lk.chat", ignoreCase = true)) {
            val parsedChat = runCatching { JSONObject(rawText) }.getOrNull()
            val text = parsedChat?.optString("message")?.ifBlank { null }
                ?: parsedChat?.optString("text")?.ifBlank { null }
                ?: rawText
            if (text.isBlank()) return
            val msgId = parsedChat?.optString("id")?.ifBlank { null }
                ?: "${senderIdentity}_${text.hashCode()}_${System.currentTimeMillis() / 2000L}"
            val ts = parsedChat?.optLong("timestamp", 0L)?.takeIf { it > 0L } ?: System.currentTimeMillis()
            val explicitName = parsedChat?.optString("senderName")?.ifBlank { null }
                ?: parsedChat?.optString("sender")?.ifBlank { null }
            if (!explicitName.isNullOrBlank() && senderIdentity.isNotBlank()) {
                remoteDisplayNames[senderIdentity] = explicitName
            }
            val resolvedSender = explicitName
                ?: sender?.let { resolveParticipantDisplayName(it, isLocal = false) }
                ?: cleanIdentityToName(senderIdentity).ifBlank { "Attendee" }
            appendIncomingChatMessage(
                CallChatMessage(
                    id = msgId,
                    senderIdentity = senderIdentity,
                    senderName = resolvedSender,
                    text = text,
                    timestampMs = ts,
                    isLocal = senderIdentity == myLkIdentity
                )
            )
            return
        }

        val parsed = runCatching { JSONObject(rawText) }.getOrNull() ?: return
        val kind = parsed.optString("kind").ifBlank { parsed.optString("type") }

        when (kind) {
            "bp-room-ended" -> {
                leaveCall()
            }
            "bp-profile" -> {
                val id = parsed.optString("identity").trim().ifBlank { senderIdentity }
                val name = parsed.optString("displayName").trim()
                    .ifBlank { parsed.optString("name").trim() }
                if (id.isNotBlank() && name.isNotBlank() && !name.equals("Participant", ignoreCase = true)) {
                    remoteDisplayNames[id] = name
                    refreshParticipants()
                }
            }
            "bp-profile-request" -> {
                broadcastLocalProfile(lkRoom, currentSession)
            }
            "bp-chat", "chat", "chat-message" -> {
                val text = parsed.optString("message").ifBlank { parsed.optString("text") }.trim()
                if (text.isBlank()) return
                val id = parsed.optString("id").ifBlank {
                    "${senderIdentity}_${text.hashCode()}_${System.currentTimeMillis() / 2000L}"
                }
                val ts = parsed.optLong("timestamp", 0L).takeIf { it > 0L } ?: System.currentTimeMillis()
                val explicitName = parsed.optString("senderName").trim()
                    .ifBlank { parsed.optString("displayName").trim() }
                    .ifBlank { parsed.optString("sender").trim() }
                val idKey = parsed.optString("identity").trim().ifBlank { senderIdentity }
                if (explicitName.isNotBlank() && idKey.isNotBlank()) {
                    remoteDisplayNames[idKey] = explicitName
                }
                val resolvedSender = explicitName.ifBlank {
                    sender?.let { resolveParticipantDisplayName(it, isLocal = false) }
                        ?: cleanIdentityToName(idKey).ifBlank { "Attendee" }
                }
                appendIncomingChatMessage(
                    CallChatMessage(
                        id = id,
                        senderIdentity = idKey,
                        senderName = resolvedSender,
                        text = text,
                        timestampMs = ts,
                        isLocal = idKey == myLkIdentity
                    )
                )
            }
            "bp-hand-raise", "hand-raise", "raise-hand" -> {
                val targetId = parsed.optString("identity").trim().ifBlank { senderIdentity }
                val name = parsed.optString("displayName").trim()
                    .ifBlank { parsed.optString("name").trim() }
                if (targetId.isNotBlank() && name.isNotBlank()) {
                    remoteDisplayNames[targetId] = name
                }
                val raised = parsed.optBoolean("raised", parsed.optBoolean("handRaised", true))
                if (targetId.isNotBlank()) {
                    _raisedHands.value = if (raised) {
                        _raisedHands.value + targetId
                    } else {
                        _raisedHands.value - targetId
                    }
                    if (targetId == myLkIdentity) {
                        _isHandRaised.value = raised
                    } else if (raised) {
                        val display = name.ifBlank {
                            sender?.let { resolveParticipantDisplayName(it, isLocal = false) }
                                ?: cleanIdentityToName(targetId).ifBlank { "Someone" }
                        }
                        showTemporaryBanner("✋ $display raised their hand")
                    }
                    refreshParticipants()
                }
            }
            "bp-reaction", "reaction", "emoji" -> {
                val emoji = parsed.optString("emoji").trim()
                if (emoji.isBlank()) return
                val targetId = parsed.optString("identity").trim().ifBlank { senderIdentity }
                val name = parsed.optString("displayName").trim()
                    .ifBlank { parsed.optString("name").trim() }
                if (targetId.isNotBlank() && name.isNotBlank()) {
                    remoteDisplayNames[targetId] = name
                }
                val resolvedName = name.ifBlank {
                    sender?.let { resolveParticipantDisplayName(it, isLocal = false) }
                        ?: cleanIdentityToName(targetId).ifBlank { "Attendee" }
                }
                val reactionId = parsed.optString("id").ifBlank { UUID.randomUUID().toString() }
                showReactionBurst(
                    CallReactionUi(
                        id = reactionId,
                        senderIdentity = targetId,
                        senderName = resolvedName,
                        emoji = emoji,
                        timestampMs = System.currentTimeMillis()
                    )
                )
            }
            "bp-screenshare-auth" -> {
                val nextSet = _authorizedScreenSharers.value.toMutableSet()
                val arr = parsed.optJSONArray("authorizedIds")
                if (arr != null) {
                    nextSet.clear()
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i).trim()
                        if (id.isNotBlank()) nextSet.add(id)
                    }
                }
                val targetId = parsed.optString("targetIdentity").trim()
                if (targetId.isNotBlank() && parsed.has("allowed")) {
                    if (parsed.optBoolean("allowed")) nextSet.add(targetId) else nextSet.remove(targetId)
                }
                _authorizedScreenSharers.value = nextSet
                recomputeCanShareScreen()
                if (targetId == myLkIdentity && parsed.optBoolean("allowed", false)) {
                    showTemporaryBanner("The host allowed you to share your screen.")
                }
            }
            "bp-host-media-control" -> {
                if (currentSession.isHost) return
                val applyToAll = parsed.optBoolean("applyToAll", false)
                val targetId = parsed.optString("targetIdentity").trim()
                if (applyToAll || targetId == myLkIdentity) {
                    val muteAudio = parsed.optBoolean("muteAudio", false)
                    val turnOffVideo = parsed.optBoolean("turnOffVideo", false)
                    viewModelScope.launch {
                        if (muteAudio) {
                            runCatching { lkRoom.localParticipant.setMicrophoneEnabled(false) }
                            _isMicEnabled.value = false
                        }
                        if (turnOffVideo) {
                            runCatching { lkRoom.localParticipant.setCameraEnabled(false) }
                            _isCameraEnabled.value = false
                        }
                        val notice = when {
                            muteAudio && turnOffVideo -> "The host muted your microphone and turned off your camera."
                            muteAudio -> "The host muted your microphone."
                            turnOffVideo -> "The host turned off your camera."
                            else -> null
                        }
                        if (notice != null) showTemporaryBanner(notice)
                        refreshParticipants()
                    }
                }
            }
            else -> {
                // Fallback: some LiveKit clients send {"id": "...", "timestamp": ..., "message": "..."} without a topic
                val fallbackMsg = parsed.optString("message").trim()
                if (fallbackMsg.isNotBlank() && parsed.has("timestamp")) {
                    val msgId = parsed.optString("id").ifBlank {
                        "${senderIdentity}_${fallbackMsg.hashCode()}_${System.currentTimeMillis() / 2000L}"
                    }
                    val resolvedSender = sender?.let { resolveParticipantDisplayName(it, isLocal = false) }
                        ?: cleanIdentityToName(senderIdentity).ifBlank { "Attendee" }
                    appendIncomingChatMessage(
                        CallChatMessage(
                            id = msgId,
                            senderIdentity = senderIdentity,
                            senderName = resolvedSender,
                            text = fallbackMsg,
                            timestampMs = parsed.optLong("timestamp", System.currentTimeMillis()),
                            isLocal = senderIdentity == myLkIdentity
                        )
                    )
                }
            }
        }
    }

    private fun appendIncomingChatMessage(msg: CallChatMessage) {
        if (!seenChatIds.add(msg.id)) return
        _chatMessages.value = _chatMessages.value + msg
        if (!isChatOpen && !msg.isLocal && !msg.isSystem) {
            _unreadChatCount.value = _unreadChatCount.value + 1
            _latestChatToast.value = msg
            toastClearJob?.cancel()
            toastClearJob = viewModelScope.launch {
                delay(4500L)
                if (_latestChatToast.value?.id == msg.id) {
                    _latestChatToast.value = null
                }
            }
        }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isBlank()) return
        val lkRoom = room ?: return
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        val myName = resolveLocalDisplayName()
        val now = System.currentTimeMillis()
        val msgId = UUID.randomUUID().toString()

        val localMsg = CallChatMessage(
            id = msgId,
            senderIdentity = myId,
            senderName = myName,
            text = text,
            timestampMs = now,
            isLocal = true
        )
        seenChatIds.add(msgId)
        _chatMessages.value = _chatMessages.value + localMsg

        viewModelScope.launch {
            runCatching {
                // Official LiveKit Web <VideoConference /> chat packet on "lk-chat" topic
                val lkChatPayload = JSONObject().apply {
                    put("id", msgId)
                    put("timestamp", now)
                    put("message", text)
                    put("senderName", myName)
                }.toString().toByteArray(Charsets.UTF_8)

                lkRoom.localParticipant.publishData(
                    data = lkChatPayload,
                    reliability = DataPublishReliability.RELIABLE,
                    topic = "lk-chat"
                )
            }.onFailure { err ->
                Log.w("LiveCallViewModel", "Failed to publish chat message", err)
                showTemporaryBanner("Could not deliver message. Check connection.")
            }
        }
    }

    fun toggleHandRaise() {
        val lkRoom = room ?: return
        val next = !_isHandRaised.value
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        _isHandRaised.value = next
        _raisedHands.value = if (next) _raisedHands.value + myId else _raisedHands.value - myId
        refreshParticipants()
        publishHandRaiseState(lkRoom, next)
        showTemporaryBanner(if (next) "✋ You raised your hand" else "You lowered your hand", 2500L)
    }

    private fun publishHandRaiseState(lkRoom: Room, raised: Boolean) {
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        val myName = resolveLocalDisplayName()
        viewModelScope.launch {
            runCatching {
                val payload = JSONObject().apply {
                    put("kind", "bp-hand-raise")
                    put("identity", myId)
                    put("displayName", myName)
                    put("raised", raised)
                    put("timestamp", System.currentTimeMillis())
                }.toString().toByteArray(Charsets.UTF_8)
                lkRoom.localParticipant.publishData(payload, DataPublishReliability.RELIABLE)
            }
        }
    }

    fun sendReaction(emoji: String) {
        val lkRoom = room ?: return
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        val myName = resolveLocalDisplayName()
        val reactionId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        showReactionBurst(
            CallReactionUi(
                id = reactionId,
                senderIdentity = myId,
                senderName = myName,
                emoji = emoji,
                timestampMs = now
            )
        )

        viewModelScope.launch {
            runCatching {
                val payload = JSONObject().apply {
                    put("kind", "bp-reaction")
                    put("id", reactionId)
                    put("identity", myId)
                    put("displayName", myName)
                    put("emoji", emoji)
                    put("timestamp", now)
                }.toString().toByteArray(Charsets.UTF_8)
                lkRoom.localParticipant.publishData(payload, DataPublishReliability.RELIABLE)
            }
        }
    }

    private fun showReactionBurst(reaction: CallReactionUi) {
        _activeReactions.value = (_activeReactions.value + reaction).takeLast(8)
        if (reaction.senderIdentity.isNotBlank()) {
            participantReactions[reaction.senderIdentity] = reaction.emoji
            refreshParticipants()
        }
        viewModelScope.launch {
            delay(3400L)
            _activeReactions.value = _activeReactions.value.filterNot { it.id == reaction.id }
            if (reaction.senderIdentity.isNotBlank() && participantReactions[reaction.senderIdentity] == reaction.emoji) {
                participantReactions.remove(reaction.senderIdentity)
                refreshParticipants()
            }
        }
    }

    private fun resolveLocalDisplayName(): String {
        val sessionName = _session.value?.participantName?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("Participant", ignoreCase = true) }
        val roomName = room?.localParticipant?.name?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("Participant", ignoreCase = true) }
        return sessionName ?: roomName ?: cleanIdentityToName(localIdentity).ifBlank { "You" }
    }

    private fun broadcastLocalProfile(lkRoom: Room, session: LiveCallSession) {
        val displayName = resolveLocalDisplayName()
        viewModelScope.launch {
            runCatching {
                val payload = JSONObject().apply {
                    put("kind", "bp-profile")
                    put("identity", lkRoom.localParticipant.identity?.value ?: localIdentity)
                    put("displayName", displayName)
                    put("role", session.userRole)
                }.toString().toByteArray(Charsets.UTF_8)
                lkRoom.localParticipant.publishData(payload, DataPublishReliability.RELIABLE)
            }
        }
    }

    private fun requestRemoteProfiles(lkRoom: Room) {
        viewModelScope.launch {
            runCatching {
                val payload = JSONObject().apply {
                    put("kind", "bp-profile-request")
                }.toString().toByteArray(Charsets.UTF_8)
                lkRoom.localParticipant.publishData(payload, DataPublishReliability.RELIABLE)
            }
        }
    }

    private fun publishScreenShareAuth(
        lkRoom: Room,
        authorizedIds: Set<String>,
        targetIdentity: String?,
        allowed: Boolean?
    ) {
        viewModelScope.launch {
            runCatching {
                val json = JSONObject().apply {
                    put("kind", "bp-screenshare-auth")
                    put("authorizedIds", JSONArray(authorizedIds.toList()))
                    if (!targetIdentity.isNullOrBlank()) put("targetIdentity", targetIdentity)
                    if (allowed != null) put("allowed", allowed)
                }
                lkRoom.localParticipant.publishData(
                    json.toString().toByteArray(Charsets.UTF_8),
                    DataPublishReliability.RELIABLE
                )
            }
        }
    }

    // Host moderation actions (identical to Web LiveKitParticipantsPanel)
    fun toggleParticipantScreenShareAuth(targetIdentity: String, allow: Boolean) {
        val lkRoom = room ?: return
        if (_session.value?.isHost != true) return
        val next = _authorizedScreenSharers.value.toMutableSet()
        if (allow) next.add(targetIdentity) else next.remove(targetIdentity)
        _authorizedScreenSharers.value = next
        publishScreenShareAuth(lkRoom, next, targetIdentity, allow)
    }

    fun muteParticipant(targetIdentity: String) {
        val lkRoom = room ?: return
        if (_session.value?.isHost != true) return
        viewModelScope.launch {
            runCatching {
                val json = JSONObject().apply {
                    put("kind", "bp-host-media-control")
                    put("targetIdentity", targetIdentity)
                    put("muteAudio", true)
                }
                lkRoom.localParticipant.publishData(
                    json.toString().toByteArray(Charsets.UTF_8),
                    DataPublishReliability.RELIABLE
                )
            }
        }
    }

    fun muteAllParticipants() {
        val lkRoom = room ?: return
        if (_session.value?.isHost != true) return
        viewModelScope.launch {
            runCatching {
                val json = JSONObject().apply {
                    put("kind", "bp-host-media-control")
                    put("applyToAll", true)
                    put("muteAudio", true)
                }
                lkRoom.localParticipant.publishData(
                    json.toString().toByteArray(Charsets.UTF_8),
                    DataPublishReliability.RELIABLE
                )
                showTemporaryBanner("Muted all participants.")
            }
        }
    }

    private fun startDurationTimer() {
        durationTimerJob?.cancel()
        durationTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                _elapsedSeconds.value = _elapsedSeconds.value + 1L
            }
        }
    }

    private fun refreshParticipants() {
        val lkRoom = room ?: run {
            _participants.value = emptyList()
            return
        }
        val list = mutableListOf<CallParticipantUi>()
        list.add(buildParticipantUi(lkRoom.localParticipant, isLocal = true))
        lkRoom.remoteParticipants.values
            .sortedWith(
                compareByDescending<Participant> { it.identity?.value in _raisedHands.value }
                    .thenBy { resolveParticipantDisplayName(it, isLocal = false).lowercase() }
            )
            .forEach { remote ->
                list.add(buildParticipantUi(remote, isLocal = false))
            }
        _participants.value = list
    }

    private fun cleanIdentityToName(identity: String): String {
        val trimmed = identity.trim()
        if (trimmed.isBlank()) return ""
        // Strip trailing instance suffix such as "Ekene Nwosu - 48291" or "Ekene_48291"
        val strippedDash = trimmed.replace(Regex("\\s*-\\s*\\d{3,6}$"), "").trim()
        if (strippedDash.isNotBlank() && !strippedDash.equals("Participant", ignoreCase = true)) {
            if (strippedDash.contains("@")) {
                return strippedDash.substringBefore("@")
            }
            return strippedDash
        }
        return ""
    }

    private fun extractNameFromMetadata(metadata: String?): String? {
        if (metadata.isNullOrBlank()) return null
        val json = runCatching { JSONObject(metadata) }.getOrNull() ?: return null
        return listOf("displayName", "name", "userName", "fullName")
            .firstNotNullOfOrNull { key ->
                json.optString(key).trim().takeIf { it.isNotBlank() && !it.equals("Participant", ignoreCase = true) }
            }
    }

    private fun resolveParticipantDisplayName(participant: Participant, isLocal: Boolean): String {
        val identity = participant.identity?.value.orEmpty()
        if (isLocal) {
            return resolveLocalDisplayName()
        }
        val fromProfilePacket = remoteDisplayNames[identity]?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("Participant", ignoreCase = true) }
        if (fromProfilePacket != null) return fromProfilePacket

        val fromLkName = participant.name?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("Participant", ignoreCase = true) }
        if (fromLkName != null) return fromLkName

        val fromMeta = extractNameFromMetadata(participant.metadata)
        if (fromMeta != null) return fromMeta

        val fromIdentity = cleanIdentityToName(identity)
        if (fromIdentity.isNotBlank()) return fromIdentity

        return "Guest"
    }

    private fun buildParticipantUi(participant: Participant, isLocal: Boolean): CallParticipantUi {
        val camPub = participant.getTrackPublication(Track.Source.CAMERA)
        val camTrack = if (camPub != null && !camPub.muted) camPub.track as? VideoTrack else null

        val screenPub = participant.getTrackPublication(Track.Source.SCREEN_SHARE)
        val screenTrack = if (screenPub != null && !screenPub.muted) screenPub.track as? VideoTrack else null

        val micPub = participant.getTrackPublication(Track.Source.MICROPHONE)
        val isMuted = micPub == null || micPub.muted

        val identity = participant.identity?.value.orEmpty()
        val displayName = resolveParticipantDisplayName(participant, isLocal)
        val handRaised = if (isLocal) _isHandRaised.value else identity in _raisedHands.value

        return CallParticipantUi(
            sid = participant.sid.value.ifBlank { if (isLocal) "local" else identity },
            identity = identity,
            name = displayName,
            isLocal = isLocal,
            isSpeaking = participant.isSpeaking,
            isMicMuted = isMuted,
            isHandRaised = handRaised,
            activeReaction = participantReactions[identity],
            cameraTrack = camTrack,
            screenShareTrack = screenTrack
        )
    }

    fun toggleMicrophone() {
        val lkRoom = room ?: return
        val next = !_isMicEnabled.value
        viewModelScope.launch {
            runCatching { lkRoom.localParticipant.setMicrophoneEnabled(next) }
                .onSuccess {
                    _isMicEnabled.value = next
                    refreshParticipants()
                }
                .onFailure {
                    showTemporaryBanner("Unable to toggle microphone. Check audio permission.")
                }
        }
    }

    fun toggleCamera() {
        val lkRoom = room ?: return
        val next = !_isCameraEnabled.value
        viewModelScope.launch {
            runCatching { lkRoom.localParticipant.setCameraEnabled(next) }
                .onSuccess {
                    _isCameraEnabled.value = next
                    refreshParticipants()
                }
                .onFailure {
                    showTemporaryBanner("Unable to toggle camera. Check camera permission.")
                }
        }
    }

    fun flipCamera() {
        val lkRoom = room ?: return
        val localVideoTrack = lkRoom.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
            ?: return
        runCatching { localVideoTrack.switchCamera() }
    }

    fun toggleSpeaker() {
        val next = !_isSpeakerOn.value
        applySpeakerRouting(next)
        _isSpeakerOn.value = next
    }

    private fun applySpeakerRouting(speakerOn: Boolean) {
        runCatching {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = speakerOn
        }
    }

    /**
     * Starts actual Android screen sharing ONLY when authorized by Web role rules
     * (Host, Guest Speaker, or explicitly granted via `bp-screenshare-auth`).
     */
    fun startScreenShare(mediaProjectionResultData: Intent) {
        val lkRoom = room ?: return
        if (!_canShareScreen.value) {
            showTemporaryBanner("Only the host or authorized presenters can share their screen.")
            return
        }
        val title = _session.value?.title ?: "Live Event"
        viewModelScope.launch {
            try {
                ScreenShareForegroundService.start(appContext, title)
                delay(180L)
                lkRoom.localParticipant.setScreenShareEnabled(
                    enabled = true,
                    screenCaptureParams = ScreenCaptureParams(
                        mediaProjectionPermissionResultData = mediaProjectionResultData,
                        onStop = {
                            viewModelScope.launch {
                                stopScreenShare()
                            }
                        }
                    )
                )
                _isScreenSharing.value = true
                _statusBanner.value = "You are sharing your screen"
                refreshParticipants()
            } catch (e: Exception) {
                Log.e("LiveCallViewModel", "Failed to start screen sharing", e)
                ScreenShareForegroundService.stop(appContext)
                _isScreenSharing.value = false
                showTemporaryBanner("Screen sharing could not be started: ${e.message ?: "Permission denied"}")
            }
        }
    }

    fun stopScreenShare() {
        val lkRoom = room
        viewModelScope.launch {
            runCatching {
                lkRoom?.localParticipant?.setScreenShareEnabled(false)
            }
            ScreenShareForegroundService.stop(appContext)
            _isScreenSharing.value = false
            if (_statusBanner.value == "You are sharing your screen") {
                _statusBanner.value = null
            }
            refreshParticipants()
        }
    }

    fun leaveCall() {
        cleanupRoomInternal()
        _uiState.value = LiveCallUiState.Ended
    }

    fun endCallForAll(activeEvent: AppEvent? = null, scheduleOwnerDocId: String? = null) {
        val currentSession = _session.value
        val lkRoom = room
        viewModelScope.launch {
            if (lkRoom != null && currentSession?.isHost == true) {
                runCatching {
                    val packet = JSONObject().put("kind", "bp-room-ended").toString().toByteArray(Charsets.UTF_8)
                    lkRoom.localParticipant.publishData(packet, DataPublishReliability.RELIABLE)
                    delay(120L)
                }
            }
            cleanupRoomInternal()
            _uiState.value = LiveCallUiState.Ended
            if (activeEvent != null) {
                eventsRepository.endEventLiveSession(activeEvent)
            } else if (!currentSession?.courseId.isNullOrBlank()) {
                eventsRepository.endCourseLiveClass(
                    courseId = currentSession!!.courseId!!,
                    scheduleEventId = currentSession.scheduleEventId,
                    ownerDocId = scheduleOwnerDocId
                )
            } else if (currentSession != null) {
                LiveKitTokenClient.endRoomOnServer(currentSession.roomName, currentSession.courseId)
            }
        }
    }

    fun resetState() {
        cleanupRoomInternal()
        _session.value = null
        _uiState.value = LiveCallUiState.Idle
    }

    private fun cleanupRoomInternal() {
        durationTimerJob?.cancel()
        durationTimerJob = null
        roomEventsJob?.cancel()
        roomEventsJob = null
        toastClearJob?.cancel()
        toastClearJob = null
        statusBannerClearJob?.cancel()
        statusBannerClearJob = null
        val oldRoom = room
        room = null
        isChatOpen = false
        remoteDisplayNames.clear()
        participantReactions.clear()
        seenChatIds.clear()
        _participants.value = emptyList()
        _isMicEnabled.value = false
        _isCameraEnabled.value = false
        _isScreenSharing.value = false
        _authorizedScreenSharers.value = emptySet()
        _canShareScreen.value = false
        _statusBanner.value = null
        _chatMessages.value = emptyList()
        _unreadChatCount.value = 0
        _latestChatToast.value = null
        _isHandRaised.value = false
        _raisedHands.value = emptySet()
        _activeReactions.value = emptyList()
        ScreenShareForegroundService.stop(appContext)
        runCatching { oldRoom?.disconnect() }
        runCatching { oldRoom?.release() }
    }

    override fun onCleared() {
        super.onCleared()
        cleanupRoomInternal()
    }
}
