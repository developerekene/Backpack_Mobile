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
import io.livekit.android.room.participant.ConnectionQuality
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.DataPublishReliability
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.RemoteTrackPublication
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import io.livekit.android.room.track.screencapture.ScreenCaptureParams
import livekit.org.webrtc.Logging as WebRtcLogging
import com.google.firebase.Firebase
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class LiveCallViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val MAX_MODERATORS = 3
        private const val MAX_CAPTIONS_HISTORY = 120
    }

    private val appContext = application.applicationContext
    private val eventsRepository = EventsRepository(appContext)

    private val firestore by lazy { Firebase.firestore }
    private var cloudChatListener: ListenerRegistration? = null
    private var activeCloudChatRoomKey: String = ""
    private var initialCloudChatHydrated: Boolean = false
    private var lastRoomMetadataTouchMs: Long = 0L

    private var room: Room? = null
    private var roomEventsJob: Job? = null
    private var durationTimerJob: Job? = null
    private var toastClearJob: Job? = null
    private var statusBannerClearJob: Job? = null
    private var captionClearJob: Job? = null
    private var broadcastClearJob: Job? = null
    private var localIdentity: String = ""
    private var isChatOpen: Boolean = false
    private var lastAudioPermGranted: Boolean = false
    private var lastCameraPermGranted: Boolean = false

    private val remoteDisplayNames = mutableMapOf<String, String>()
    private val remoteRoleLabels = mutableMapOf<String, String>()
    private val participantReactions = mutableMapOf<String, String>()
    private val raisedHandOrderMap = mutableMapOf<String, Long>()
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

    // Web-parity stage, bandwidth, moderation, captions, and breakout state
    private val _stageLayoutMode = MutableStateFlow(StageLayoutMode.AUTO)
    val stageLayoutMode: StateFlow<StageLayoutMode> = _stageLayoutMode

    private val _pinnedParticipantIdentity = MutableStateFlow<String?>(null)
    val pinnedParticipantIdentity: StateFlow<String?> = _pinnedParticipantIdentity

    private val _isAudioOnlyMode = MutableStateFlow(false)
    val isAudioOnlyMode: StateFlow<Boolean> = _isAudioOnlyMode

    private val _localConnectionQuality = MutableStateFlow(CallConnectionQuality.UNKNOWN)
    val localConnectionQuality: StateFlow<CallConnectionQuality> = _localConnectionQuality

    private val _moderators = MutableStateFlow<List<RoomModeratorEntry>>(emptyList())
    val moderators: StateFlow<List<RoomModeratorEntry>> = _moderators

    private val _isLocalModerator = MutableStateFlow(false)
    val isLocalModerator: StateFlow<Boolean> = _isLocalModerator

    private val _canModerateCall = MutableStateFlow(false)
    val canModerateCall: StateFlow<Boolean> = _canModerateCall

    private val _captionsEnabled = MutableStateFlow(true)
    val captionsEnabled: StateFlow<Boolean> = _captionsEnabled

    private val _liveCaptions = MutableStateFlow<List<CallCaptionEntry>>(emptyList())
    val liveCaptions: StateFlow<List<CallCaptionEntry>> = _liveCaptions

    private val _activeCaption = MutableStateFlow<CallCaptionEntry?>(null)
    val activeCaption: StateFlow<CallCaptionEntry?> = _activeCaption

    private val _recordingPermissionMode = MutableStateFlow("none")
    val recordingPermissionMode: StateFlow<String> = _recordingPermissionMode

    private val _breakoutSession = MutableStateFlow<BreakoutSessionUi?>(null)
    val breakoutSession: StateFlow<BreakoutSessionUi?> = _breakoutSession

    private val _activeBreakoutRoom = MutableStateFlow<BreakoutRoomUi?>(null)
    val activeBreakoutRoom: StateFlow<BreakoutRoomUi?> = _activeBreakoutRoom

    private val _breakoutBroadcast = MutableStateFlow<BreakoutBroadcastUi?>(null)
    val breakoutBroadcast: StateFlow<BreakoutBroadcastUi?> = _breakoutBroadcast

    private val _isSwitchingBreakout = MutableStateFlow(false)
    val isSwitchingBreakout: StateFlow<Boolean> = _isSwitchingBreakout

    fun currentRoom(): Room? = room

    fun setChatOpen(open: Boolean) {
        isChatOpen = open
        if (open) {
            _unreadChatCount.value = 0
            _latestChatToast.value = null
        }
    }

    fun setStageLayoutMode(mode: StageLayoutMode) {
        _stageLayoutMode.value = mode
        if (mode == StageLayoutMode.GRID) {
            _pinnedParticipantIdentity.value = null
        }
    }

    fun togglePinParticipant(identity: String) {
        val current = _pinnedParticipantIdentity.value
        if (current == identity) {
            _pinnedParticipantIdentity.value = null
        } else {
            _pinnedParticipantIdentity.value = identity
            if (_stageLayoutMode.value == StageLayoutMode.GRID) {
                _stageLayoutMode.value = StageLayoutMode.SPOTLIGHT
            }
        }
    }

    fun clearPinnedParticipant() {
        _pinnedParticipantIdentity.value = null
    }

    fun toggleCaptionsEnabled() {
        val next = !_captionsEnabled.value
        _captionsEnabled.value = next
        if (!next) {
            _activeCaption.value = null
        }
        showTemporaryBanner(if (next) "Live captions turned on" else "Live captions hidden", 2200L)
    }

    fun dismissBreakoutBroadcast() {
        broadcastClearJob?.cancel()
        _breakoutBroadcast.value = null
    }

    /**
     * Web-parity Audio-Only Data Saver mode: turns off local camera and unsubscribes
     * remote camera tracks to save cellular data while preserving live audio, chat, polls, and reactions.
     */
    fun toggleAudioOnlyMode() {
        val next = !_isAudioOnlyMode.value
        _isAudioOnlyMode.value = next
        val lkRoom = room
        viewModelScope.launch {
            if (lkRoom != null) {
                if (next && _isCameraEnabled.value) {
                    runCatching { lkRoom.localParticipant.setCameraEnabled(false) }
                    _isCameraEnabled.value = false
                }
                applyAudioOnlySubscriptions(lkRoom, next)
                refreshParticipants()
            }
            showTemporaryBanner(
                if (next) "Audio-Only Data Saver on · Remote video paused"
                else "Video restored · Audio-Only Data Saver off",
                3000L
            )
        }
    }

    private fun applyAudioOnlySubscriptions(lkRoom: Room, audioOnly: Boolean) {
        lkRoom.remoteParticipants.values.forEach { remote ->
            val camPub = remote.getTrackPublication(Track.Source.CAMERA) as? RemoteTrackPublication
            if (camPub != null) {
                runCatching { camPub.setSubscribed(!audioOnly) }
            }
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

    private fun matchesModerator(entry: RoomModeratorEntry, identity: String?, userId: String?, displayName: String?): Boolean {
        val normId = identity?.trim()?.lowercase().orEmpty()
        val normUid = userId?.trim()?.lowercase().orEmpty()
        val normName = displayName?.trim()?.lowercase().orEmpty()
        val entryId = entry.id.trim().lowercase()
        val entryUid = entry.userId?.trim()?.lowercase().orEmpty()
        val entryName = entry.displayName.trim().lowercase()
        if (normId.isNotBlank() && (entryId == normId || (entryUid.isNotBlank() && entryUid == normId))) return true
        if (normUid.isNotBlank() && (entryUid == normUid || entryId == normUid)) return true
        if (normName.isNotBlank() && entryName.isNotBlank() && entryName == normName) return true
        return false
    }

    private fun recomputePermissions() {
        val currentSession = _session.value
        if (currentSession == null) {
            _isLocalModerator.value = false
            _canModerateCall.value = false
            _canShareScreen.value = false
            return
        }
        val myLkId = room?.localParticipant?.identity?.value ?: localIdentity
        val myName = resolveLocalDisplayName()
        val isMod = _moderators.value.any { matchesModerator(it, myLkId, currentSession.userId, myName) }
        _isLocalModerator.value = isMod
        _canModerateCall.value = currentSession.isHost || isMod

        val isSpeaker = currentSession.userRole == "guest_speaker" || currentSession.userRole == "speaker"
        val authSet = _authorizedScreenSharers.value
        val allowed = currentSession.isHost ||
            isMod ||
            isSpeaker ||
            (myLkId.isNotBlank() && myLkId in authSet) ||
            (localIdentity.isNotBlank() && localIdentity in authSet) ||
            (currentSession.userId.isNotBlank() && currentSession.userId in authSet)
        _canShareScreen.value = allowed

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
        if (_session.value?.roomName == session.roomName &&
            _activeBreakoutRoom.value == null &&
            _uiState.value is LiveCallUiState.Connected
        ) {
            return
        }
        cleanupRoomInternal()
        lastAudioPermGranted = hasAudioPermission
        lastCameraPermGranted = hasCameraPermission
        _session.value = session
        _authorizedScreenSharers.value = emptySet()
        _moderators.value = emptyList()
        _activeBreakoutRoom.value = null
        _breakoutSession.value = null
        _breakoutBroadcast.value = null
        _pinnedParticipantIdentity.value = null
        _stageLayoutMode.value = StageLayoutMode.AUTO
        _isAudioOnlyMode.value = false
        _liveCaptions.value = emptyList()
        _activeCaption.value = null
        _uiState.value = LiveCallUiState.Connecting("Connecting to ${session.title}...")
        _elapsedSeconds.value = 0L
        _statusBanner.value = null
        _chatMessages.value = listOf(
            CallChatMessage(
                id = "sys_welcome_${System.currentTimeMillis()}",
                senderIdentity = "system",
                senderName = "Backpack Live",
                text = "Connected to \"${session.title}\". Live chat, reactions, polls, captions, and hand raising are active.",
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
        recomputePermissions()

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

            connectToLiveKitRoom(
                wsUrl = tokenData.wsUrl,
                token = tokenData.token,
                session = session,
                hasAudioPermission = hasAudioPermission,
                hasCameraPermission = hasCameraPermission,
                joinWithMicOn = joinWithMicOn,
                joinWithCamOn = joinWithCamOn,
                resetTimer = true
            )
            // Poll initial breakout room state in background (matches Web)
            refreshBreakoutState()
        }
    }

    private suspend fun connectToLiveKitRoom(
        wsUrl: String,
        token: String,
        session: LiveCallSession,
        hasAudioPermission: Boolean,
        hasCameraPermission: Boolean,
        joinWithMicOn: Boolean,
        joinWithCamOn: Boolean,
        resetTimer: Boolean
    ) {
        try {
            LiveKit.enableWebRTCLogging = false
            val lkRoom = LiveKit.create(appContext)
            runCatching {
                WebRtcLogging.enableLogToDebugOutput(WebRtcLogging.Severity.LS_NONE)
            }
            room = lkRoom
            observeRoomEvents(lkRoom)

            _uiState.value = LiveCallUiState.Connecting(
                _activeBreakoutRoom.value?.let { "Joining ${it.name}..." } ?: "Joining live session..."
            )
            lkRoom.connect(url = wsUrl, token = token)

            applySpeakerRouting(_isSpeakerOn.value)

            if (hasAudioPermission && joinWithMicOn) {
                runCatching { lkRoom.localParticipant.setMicrophoneEnabled(true) }
                    .onSuccess { _isMicEnabled.value = true }
            } else {
                _isMicEnabled.value = false
            }

            if (hasCameraPermission && joinWithCamOn && !_isAudioOnlyMode.value) {
                runCatching { lkRoom.localParticipant.setCameraEnabled(true) }
                    .onSuccess { _isCameraEnabled.value = true }
            } else {
                _isCameraEnabled.value = false
            }

            if (_isAudioOnlyMode.value) {
                applyAudioOnlySubscriptions(lkRoom, true)
            }

            parseRoomMetadata(lkRoom.metadata)
            _localConnectionQuality.value = mapConnectionQuality(lkRoom.localParticipant.connectionQuality)
            _uiState.value = LiveCallUiState.Connected
            syncLocalLiveKitProfileAndHand(lkRoom, session, _isHandRaised.value)
            broadcastLocalProfile(lkRoom, session)
            requestRemoteProfiles(lkRoom)
            lkRoom.remoteParticipants.values.forEach { syncRemoteParticipantMetadataAndAttributes(it) }
            startCloudRoomChatSync(
                rawRoomName = _activeBreakoutRoom.value?.livekitRoomName?.ifBlank { null } ?: session.roomName,
                courseId = session.courseId
            )
            refreshParticipants()
            if (resetTimer) {
                startDurationTimer()
            }
        } catch (e: Exception) {
            Log.e("LiveCallViewModel", "Live event connection failed", e)
            disconnectRoomOnly()
            val safeMsg = (e.message ?: "Failed to connect to live session.")
                .replace(Regex("livekit", RegexOption.IGNORE_CASE), "live session")
            _uiState.value = LiveCallUiState.Error(safeMsg)
        }
    }

    fun refreshBreakoutState() {
        val currentSession = _session.value ?: return
        viewModelScope.launch {
            val raw = LiveKitTokenClient.fetchBreakoutState(
                roomName = currentSession.roomName,
                courseId = currentSession.courseId,
                eventId = currentSession.eventId
            )
            if (raw != null) {
                parseBreakoutStateJson(raw)
            }
        }
    }

    fun joinBreakoutRoom(targetRoom: BreakoutRoomUi) {
        val currentSession = _session.value ?: return
        if (_isSwitchingBreakout.value) return
        val wasMicOn = _isMicEnabled.value
        val wasCamOn = _isCameraEnabled.value
        viewModelScope.launch {
            _isSwitchingBreakout.value = true
            try {
                val res = LiveKitTokenClient.requestBreakoutRoomToken(
                    mainRoomName = currentSession.roomName,
                    targetRoomId = targetRoom.id,
                    participantIdentity = localIdentity,
                    participantName = resolveLocalDisplayName(),
                    userId = currentSession.userId,
                    role = currentSession.userRole,
                    isHost = currentSession.isHost,
                    courseId = currentSession.courseId,
                    eventId = currentSession.eventId
                )
                val tokenData = res.getOrElse { err ->
                    showTemporaryBanner(err.message ?: "Could not join ${targetRoom.name}")
                    return@launch
                }
                if (_isScreenSharing.value) {
                    stopScreenShare()
                }
                disconnectRoomOnly()
                _activeBreakoutRoom.value = targetRoom
                _pinnedParticipantIdentity.value = null
                connectToLiveKitRoom(
                    wsUrl = tokenData.wsUrl,
                    token = tokenData.token,
                    session = currentSession,
                    hasAudioPermission = lastAudioPermGranted,
                    hasCameraPermission = lastCameraPermGranted,
                    joinWithMicOn = wasMicOn,
                    joinWithCamOn = wasCamOn,
                    resetTimer = false
                )
                showTemporaryBanner("Joined ${targetRoom.name}")
            } finally {
                _isSwitchingBreakout.value = false
            }
        }
    }

    fun returnToMainRoom() {
        val currentSession = _session.value ?: return
        if (_activeBreakoutRoom.value == null || _isSwitchingBreakout.value) return
        val wasMicOn = _isMicEnabled.value
        val wasCamOn = _isCameraEnabled.value
        viewModelScope.launch {
            _isSwitchingBreakout.value = true
            try {
                LiveKitTokenClient.notifyLeaveBreakoutRoom(
                    mainRoomName = currentSession.roomName,
                    participantIdentity = localIdentity,
                    participantName = resolveLocalDisplayName(),
                    userId = currentSession.userId,
                    role = currentSession.userRole,
                    isHost = currentSession.isHost,
                    courseId = currentSession.courseId,
                    eventId = currentSession.eventId
                )
                val tokenResult = LiveKitTokenClient.fetchToken(
                    roomName = currentSession.roomName,
                    participantIdentity = localIdentity,
                    participantName = resolveLocalDisplayName(),
                    userId = currentSession.userId,
                    role = currentSession.userRole,
                    isHost = currentSession.isHost,
                    courseId = currentSession.courseId,
                    eventId = currentSession.eventId
                )
                val tokenData = tokenResult.getOrElse { err ->
                    showTemporaryBanner(err.message ?: "Could not return to main room.")
                    return@launch
                }
                if (_isScreenSharing.value) {
                    stopScreenShare()
                }
                disconnectRoomOnly()
                _activeBreakoutRoom.value = null
                _pinnedParticipantIdentity.value = null
                connectToLiveKitRoom(
                    wsUrl = tokenData.wsUrl,
                    token = tokenData.token,
                    session = currentSession,
                    hasAudioPermission = lastAudioPermGranted,
                    hasCameraPermission = lastCameraPermGranted,
                    joinWithMicOn = wasMicOn,
                    joinWithCamOn = wasCamOn,
                    resetTimer = false
                )
                showTemporaryBanner("Returned to main room")
                refreshBreakoutState()
            } finally {
                _isSwitchingBreakout.value = false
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
                        if (!_isSwitchingBreakout.value && _uiState.value is LiveCallUiState.Connected) {
                            _uiState.value = LiveCallUiState.Ended
                        }
                    }
                    is RoomEvent.Reconnecting -> {
                        _statusBanner.value = "Connection unstable. Reconnecting..."
                    }
                    is RoomEvent.Reconnected -> {
                        _statusBanner.value = null
                        _session.value?.let {
                            syncLocalLiveKitProfileAndHand(lkRoom, it, _isHandRaised.value)
                            broadcastLocalProfile(lkRoom, it)
                        }
                        requestRemoteProfiles(lkRoom)
                        lkRoom.remoteParticipants.values.forEach { syncRemoteParticipantMetadataAndAttributes(it) }
                        if (_isAudioOnlyMode.value) {
                            applyAudioOnlySubscriptions(lkRoom, true)
                        }
                        refreshParticipants()
                    }
                    is RoomEvent.RoomMetadataChanged -> {
                        parseRoomMetadata(event.newMetadata)
                    }
                    is RoomEvent.ConnectionQualityChanged -> {
                        if (event.participant == lkRoom.localParticipant) {
                            _localConnectionQuality.value = mapConnectionQuality(event.quality)
                        }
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
                        syncRemoteParticipantMetadataAndAttributes(event.participant)
                        _session.value?.let {
                            syncLocalLiveKitProfileAndHand(lkRoom, it, _isHandRaised.value)
                            broadcastLocalProfile(lkRoom, it)
                        }
                        if (_isHandRaised.value) {
                            publishHandRaiseState(lkRoom, true)
                        }
                        if (_session.value?.isHost == true) {
                            if (_authorizedScreenSharers.value.isNotEmpty()) {
                                publishScreenShareAuth(lkRoom, _authorizedScreenSharers.value, null, null)
                            }
                            if (_moderators.value.isNotEmpty()) {
                                publishModeratorsSync(lkRoom, _moderators.value)
                            }
                        }
                        refreshParticipants()
                    }
                    is RoomEvent.ParticipantDisconnected -> {
                        val disconnectedId = event.participant.identity?.value.orEmpty()
                        if (disconnectedId.isNotBlank()) {
                            _raisedHands.value = _raisedHands.value - disconnectedId
                            raisedHandOrderMap.remove(disconnectedId)
                            participantReactions.remove(disconnectedId)
                            if (_pinnedParticipantIdentity.value == disconnectedId) {
                                _pinnedParticipantIdentity.value = null
                            }
                        }
                        refreshParticipants()
                    }
                    is RoomEvent.TrackPublished -> {
                        if (_isAudioOnlyMode.value && event.publication.source == Track.Source.CAMERA) {
                            (event.publication as? RemoteTrackPublication)?.let { pub ->
                                runCatching { pub.setSubscribed(false) }
                            }
                        }
                        refreshParticipants()
                    }
                    is RoomEvent.ParticipantAttributesChanged -> {
                        syncRemoteParticipantMetadataAndAttributes(event.participant)
                        refreshParticipants()
                    }
                    is RoomEvent.ParticipantMetadataChanged -> {
                        syncRemoteParticipantMetadataAndAttributes(event.participant)
                        refreshParticipants()
                    }
                    is RoomEvent.ParticipantNameChanged,
                    is RoomEvent.TrackSubscribed,
                    is RoomEvent.TrackUnsubscribed,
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

    private fun parseRoomMetadata(metadata: String?) {
        if (metadata.isNullOrBlank()) return
        val parsed = runCatching { JSONObject(metadata) }.getOrNull() ?: return
        parsed.optJSONArray("moderators")?.let { arr ->
            parseModeratorsArray(arr)
        }
        val recMode = parsed.optString("recordingPermissionMode").trim()
        if (recMode in listOf("none", "moderators", "all")) {
            _recordingPermissionMode.value = recMode
        }
        parsed.optJSONObject("breakoutState")?.let { breakoutJson ->
            parseBreakoutStateJson(breakoutJson)
        }
    }

    private fun parseModeratorsArray(arr: JSONArray) {
        val list = mutableListOf<RoomModeratorEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val displayName = obj.optString("displayName").trim().ifBlank { cleanIdentityToName(id) }
            if (id.isNotBlank() || displayName.isNotBlank()) {
                list.add(
                    RoomModeratorEntry(
                        id = id.ifBlank { displayName },
                        userId = obj.optString("userId").trim().ifBlank { null },
                        displayName = displayName.ifBlank { "Moderator" },
                        grantedAt = obj.optLong("grantedAt", System.currentTimeMillis()),
                        grantedBy = obj.optString("grantedBy").trim().ifBlank { null }
                    )
                )
            }
        }
        val wasMod = _isLocalModerator.value
        _moderators.value = list.take(MAX_MODERATORS)
        recomputePermissions()
        val nowMod = _isLocalModerator.value
        if (!wasMod && nowMod && _session.value?.isHost != true) {
            showTemporaryBanner("The host assigned you as a Moderator for this session.")
        } else if (wasMod && !nowMod && _session.value?.isHost != true) {
            showTemporaryBanner("Your moderator permissions were removed by the host.")
        }
        refreshParticipants()
    }

    private fun parseBreakoutStateJson(json: JSONObject) {
        val status = json.optString("status", "idle").trim()
        val mainRoom = json.optString("mainRoom").ifBlank { _session.value?.roomName.orEmpty() }
        val roundNumber = json.optInt("roundNumber", 0)
        val mode = json.optString("mode", "auto_shuffle")
        val roomsArr = json.optJSONArray("rooms") ?: JSONArray()
        val roomsList = mutableListOf<BreakoutRoomUi>()
        for (i in 0 until roomsArr.length()) {
            val r = roomsArr.optJSONObject(i) ?: continue
            val id = r.optString("id").trim()
            val name = r.optString("name").trim().ifBlank { "Room ${i + 1}" }
            val lkName = r.optString("livekitRoomName").trim()
            if (id.isNotBlank()) {
                roomsList.add(
                    BreakoutRoomUi(
                        id = id,
                        index = r.optInt("index", i + 1),
                        name = name,
                        livekitRoomName = lkName,
                        occupantCount = r.optInt("occupantCount", 0),
                        assignedCount = r.optInt("assignedCount", 0)
                    )
                )
            }
        }

        val assignments = json.optJSONObject("assignments")
        val myUid = _session.value?.userId.orEmpty()
        val myLkId = room?.localParticipant?.identity?.value ?: localIdentity
        val assignedRoomId = assignments?.let { map ->
            listOf(myUid, myLkId, localIdentity)
                .filter { it.isNotBlank() }
                .firstNotNullOfOrNull { key -> map.optString(key).trim().ifBlank { null } }
        }

        val roundEndsAt = if (json.has("roundEndsAt") && !json.isNull("roundEndsAt")) {
            json.optLong("roundEndsAt", 0L).takeIf { it > 0L }
        } else null
        val closingEndsAt = if (json.has("closingEndsAt") && !json.isNull("closingEndsAt")) {
            json.optLong("closingEndsAt", 0L).takeIf { it > 0L }
        } else null

        val prevActive = _breakoutSession.value?.isActive == true
        val parsed = BreakoutSessionUi(
            mainRoom = mainRoom,
            status = status,
            roundNumber = roundNumber,
            mode = mode,
            rooms = roomsList,
            assignedRoomIdForMe = assignedRoomId,
            roundEndsAt = roundEndsAt,
            closingEndsAt = closingEndsAt
        )
        _breakoutSession.value = parsed

        json.optJSONObject("activeBroadcast")?.let { bc ->
            showBreakoutBroadcastJson(bc)
        }

        if (!prevActive && parsed.isActive) {
            showTemporaryBanner("Breakout rooms are open (${roomsList.size} rooms). Open Options to join.")
        } else if (status == "closing" && _activeBreakoutRoom.value != null) {
            showTemporaryBanner("Breakout rooms are closing soon. Return to the main room.")
        } else if (status == "idle" && _activeBreakoutRoom.value != null) {
            returnToMainRoom()
        }
    }

    private fun showBreakoutBroadcastJson(bc: JSONObject) {
        val message = bc.optString("message").trim()
        if (message.isBlank()) return
        val banner = BreakoutBroadcastUi(
            id = bc.optString("id").ifBlank { UUID.randomUUID().toString() },
            message = message,
            senderName = bc.optString("senderName").ifBlank { "Host" },
            sentAt = bc.optLong("sentAt", System.currentTimeMillis()),
            expiresAt = bc.optLong("expiresAt", System.currentTimeMillis() + 18_000L)
        )
        _breakoutBroadcast.value = banner
        broadcastClearJob?.cancel()
        broadcastClearJob = viewModelScope.launch {
            val remaining = (banner.expiresAt - System.currentTimeMillis()).coerceIn(6_000L, 25_000L)
            delay(remaining)
            if (_breakoutBroadcast.value?.id == banner.id) {
                _breakoutBroadcast.value = null
            }
        }
    }

    /**
     * Full cross-platform parity with Backpack Web `LiveKitCall.tsx`:
     * Handles `lk-chat`/`lk.chat`, `bp-chat`, `bp-hand-state`, `bp-hand-raise`, `bp-lower-hand`,
     * `bp-reaction`, `bp-caption`, `bp-moderators-sync`, `bp-screenshare-auth`, `bp-recording-auth`,
     * `bp-host-media-control`, `bp-breakout-state`, `bp-breakout-broadcast`, `bp-breakout-deleted`,
     * `bp-profile`, `bp-profile-request`, and `bp-room-ended`.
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

        // 1. LiveKit Chat topic ("lk-chat" / "lk.chat")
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
                    senderRole = parsedChat?.optString("role")?.trim()?.ifBlank { null },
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
                val role = parsed.optString("role").trim()
                if (id.isNotBlank() && name.isNotBlank() && !name.equals("Participant", ignoreCase = true)) {
                    remoteDisplayNames[id] = name
                }
                if (id.isNotBlank() && role.isNotBlank()) {
                    remoteRoleLabels[id] = role
                }
                refreshParticipants()
            }
            "bp-profile-request" -> {
                broadcastLocalProfile(lkRoom, currentSession)
            }
            "bp-chat", "chat", "chat-message" -> {
                val text = parsed.optString("text").ifBlank { parsed.optString("message") }.trim()
                if (text.isBlank()) return
                val id = parsed.optString("id").ifBlank {
                    "${senderIdentity}_${text.hashCode()}_${System.currentTimeMillis() / 2000L}"
                }
                val ts = parsed.optLong("createdAt", 0L).takeIf { it > 0L }
                    ?: parsed.optLong("timestamp", 0L).takeIf { it > 0L }
                    ?: System.currentTimeMillis()
                val explicitName = parsed.optString("sender").trim()
                    .ifBlank { parsed.optString("senderName").trim() }
                    .ifBlank { parsed.optString("displayName").trim() }
                val idKey = parsed.optString("senderId").trim()
                    .ifBlank { parsed.optString("identity").trim() }
                    .ifBlank { senderIdentity }
                val role = parsed.optString("role").trim().ifBlank { null }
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
                        senderRole = role,
                        text = text,
                        timestampMs = ts,
                        isLocal = idKey == myLkIdentity
                    )
                )
            }
            "bp-hand-state", "bp-hand-raise", "hand-raise", "raise-hand" -> {
                val targetId = parsed.optString("identity").trim().ifBlank { senderIdentity }
                val name = parsed.optString("displayName").trim()
                    .ifBlank { parsed.optString("name").trim() }
                if (targetId.isNotBlank() && name.isNotBlank()) {
                    remoteDisplayNames[targetId] = name
                }
                val raised = when {
                    parsed.has("handRaised") -> parsed.optBoolean("handRaised", false)
                    parsed.has("raised") -> parsed.optBoolean("raised", false)
                    else -> true
                }
                if (targetId.isNotBlank()) {
                    if (raised) {
                        _raisedHands.value = _raisedHands.value + targetId
                        raisedHandOrderMap.putIfAbsent(targetId, System.currentTimeMillis())
                    } else {
                        _raisedHands.value = _raisedHands.value - targetId
                        raisedHandOrderMap.remove(targetId)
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
            "bp-lower-hand" -> {
                val applyToAll = parsed.optBoolean("applyToAll", false)
                val targetId = parsed.optString("targetIdentity").trim()
                val senderId = parsed.optString("senderIdentity").trim().ifBlank { senderIdentity }
                val actorLabel = if (parsed.optString("senderRole").equals("Moderator", ignoreCase = true)) {
                    "A moderator"
                } else {
                    "The host"
                }
                if (applyToAll) {
                    val hadMyHandUp = _isHandRaised.value && senderId != myLkIdentity
                    _raisedHands.value = emptySet()
                    raisedHandOrderMap.clear()
                    if (senderId != myLkIdentity) {
                        _isHandRaised.value = false
                        syncLocalLiveKitProfileAndHand(lkRoom, currentSession, false)
                    }
                    if (hadMyHandUp) {
                        showTemporaryBanner("$actorLabel lowered all raised hands.")
                    }
                } else if (targetId.isNotBlank()) {
                    _raisedHands.value = _raisedHands.value - targetId
                    raisedHandOrderMap.remove(targetId)
                    if (targetId == myLkIdentity && senderId != myLkIdentity) {
                        _isHandRaised.value = false
                        syncLocalLiveKitProfileAndHand(lkRoom, currentSession, false)
                        showTemporaryBanner("$actorLabel lowered your hand.")
                    }
                }
                refreshParticipants()
            }
            "bp-reaction", "reaction", "emoji" -> {
                val emoji = parsed.optString("emoji").trim()
                if (emoji.isBlank()) return
                val targetId = parsed.optString("identity").trim().ifBlank { senderIdentity }
                val name = parsed.optString("senderName").trim()
                    .ifBlank { parsed.optString("displayName").trim() }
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
            "bp-caption" -> {
                val text = parsed.optString("text").trim()
                if (text.isBlank()) return
                val captionId = parsed.optString("id").ifBlank { UUID.randomUUID().toString() }
                val id = parsed.optString("identity").trim().ifBlank { senderIdentity }
                val speaker = parsed.optString("speaker").trim().ifBlank {
                    sender?.let { resolveParticipantDisplayName(it, isLocal = false) }
                        ?: cleanIdentityToName(id).ifBlank { "Speaker" }
                }
                val role = parsed.optString("role").trim().ifBlank { "Participant" }
                val isFinal = parsed.optBoolean("isFinal", true)
                val timestamp = parsed.optString("timestamp").trim().ifBlank {
                    SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                }
                val entry = CallCaptionEntry(
                    id = captionId,
                    identity = id,
                    speaker = speaker,
                    role = role,
                    text = text,
                    isFinal = isFinal,
                    timestamp = timestamp
                )
                handleIncomingCaption(entry)
            }
            "bp-moderators-sync" -> {
                parsed.optJSONArray("moderators")?.let { parseModeratorsArray(it) }
            }
            "bp-recording-auth" -> {
                val mode = parsed.optString("mode").trim()
                if (mode in listOf("none", "moderators", "all")) {
                    _recordingPermissionMode.value = mode
                }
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
                recomputePermissions()
                if (targetId == myLkIdentity && parsed.optBoolean("allowed", false)) {
                    showTemporaryBanner("The host allowed you to share your screen.")
                }
            }
            "bp-host-media-control" -> {
                val senderIsHost = parsed.optBoolean("senderIsHost", true)
                val isExempt = currentSession.isHost || (!senderIsHost && _canModerateCall.value && parsed.optBoolean("applyToAll", false))
                if (isExempt) return
                val applyToAll = parsed.optBoolean("applyToAll", false)
                val targetId = parsed.optString("targetIdentity").trim()
                if (applyToAll || targetId == myLkIdentity) {
                    val actorLabel = if (parsed.optString("senderRole").equals("Moderator", ignoreCase = true)) {
                        "A moderator"
                    } else {
                        "The host"
                    }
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
                            muteAudio && turnOffVideo -> "$actorLabel muted your mic and turned off your camera."
                            muteAudio -> "$actorLabel muted your microphone."
                            turnOffVideo -> "$actorLabel turned off your camera."
                            else -> null
                        }
                        if (notice != null) showTemporaryBanner(notice)
                        refreshParticipants()
                    }
                }
            }
            "bp-breakout-state" -> {
                parsed.optJSONObject("breakout")?.let { parseBreakoutStateJson(it) }
            }
            "bp-breakout-broadcast" -> {
                parsed.optJSONObject("broadcast")?.let { showBreakoutBroadcastJson(it) }
            }
            "bp-breakout-deleted" -> {
                _breakoutSession.value = null
                _breakoutBroadcast.value = null
                if (_activeBreakoutRoom.value != null) {
                    returnToMainRoom()
                }
            }
            else -> {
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

    private fun handleIncomingCaption(entry: CallCaptionEntry) {
        if (_captionsEnabled.value) {
            _activeCaption.value = entry
            captionClearJob?.cancel()
            captionClearJob = viewModelScope.launch {
                delay(5500L)
                if (_activeCaption.value?.id == entry.id) {
                    _activeCaption.value = null
                }
            }
        }
        val current = _liveCaptions.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == entry.id }
        if (existingIdx >= 0) {
            current[existingIdx] = entry
        } else {
            current.add(entry)
        }
        _liveCaptions.value = current.takeLast(MAX_CAPTIONS_HISTORY)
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

    private fun resolveLocalRoleLabel(): String {
        val currentSession = _session.value ?: return "Participant"
        return when {
            currentSession.isHost -> "Host"
            _isLocalModerator.value -> "Moderator"
            currentSession.userRole == "guest_speaker" || currentSession.userRole == "speaker" -> "Speaker"
            currentSession.userRole.equals("instructor", ignoreCase = true) -> "Instructor"
            else -> "Participant"
        }
    }

    private fun sanitizeLiveRoomName(name: String?): String {
        val raw = (name ?: "backpack-live-class")
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9-]"), "-")
            .replace(Regex("-+"), "-")
            .replace(Regex("^-+|-+$"), "")
        return raw.ifBlank { "backpack-live-class" }
    }

    private fun normalizeLiveRoomName(rawName: String?, courseId: String?): String {
        if (!courseId.isNullOrBlank() &&
            (rawName.isNullOrBlank() || rawName == "backpack-live-class" || rawName == "backpack-public-classroom")
        ) {
            val cleanCourse = sanitizeLiveRoomName(courseId)
            return sanitizeLiveRoomName("course-backpack-$cleanCourse")
        }
        val base = sanitizeLiveRoomName(
            rawName?.ifBlank { null } ?: if (!courseId.isNullOrBlank()) "course-backpack-$courseId" else "backpack-live-class"
        )
        if (base.startsWith("course-backpack-")) {
            val sessionIdx = base.indexOf("-session-")
            if (sessionIdx > "course-backpack-".length) {
                return base.substring(0, sessionIdx)
            }
        }
        return base
    }

    private fun getSafeRoomDocKey(roomName: String?, courseId: String?): String {
        val normalized = normalizeLiveRoomName(roomName, courseId)
        val safe = normalized.replace(Regex("[/#?\\[\\]*]+"), "_").take(120)
        return safe.ifBlank { "default_room" }
    }

    private fun getSafeCloudDocId(rawId: String?, prefix: String): String {
        val cleaned = rawId.orEmpty().trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(100)
        if (cleaned.isNotBlank()) return cleaned
        return "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
    }

    private fun startCloudRoomChatSync(rawRoomName: String?, courseId: String?) {
        val roomKey = getSafeRoomDocKey(rawRoomName, courseId)
        if (roomKey == activeCloudChatRoomKey && cloudChatListener != null) return
        stopCloudRoomChatSync()
        activeCloudChatRoomKey = roomKey
        initialCloudChatHydrated = false

        runCatching {
            cloudChatListener = firestore
                .collection("webrtc_rooms")
                .document(roomKey)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(150)
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null) return@addSnapshotListener
                    val myLkId = room?.localParticipant?.identity?.value ?: localIdentity
                    val myUid = _session.value?.userId.orEmpty()
                    val isInitialBatch = !initialCloudChatHydrated
                    initialCloudChatHydrated = true

                    val incoming = snap.documents.mapNotNull { doc ->
                        val text = (doc.getString("text") ?: "").trim()
                        if (text.isBlank()) return@mapNotNull null
                        val id = (doc.getString("id") ?: doc.id).trim().ifBlank { doc.id }
                        val sender = (doc.getString("sender") ?: "Participant").trim().ifBlank { "Participant" }
                        val senderId = (doc.getString("senderId") ?: "").trim()
                        val role = doc.getString("role")?.trim()?.ifBlank { null }
                        val createdAt = (doc.get("createdAt") as? Number)?.toLong() ?: System.currentTimeMillis()
                        val isSys = doc.getBoolean("isSystem") ?: false
                        val isLocalMsg = (senderId.isNotBlank() && (senderId == myLkId || senderId == localIdentity || (myUid.isNotBlank() && senderId == myUid)))
                        CallChatMessage(
                            id = id,
                            senderIdentity = senderId.ifBlank { sender },
                            senderName = sender,
                            senderRole = role,
                            text = text,
                            timestampMs = createdAt,
                            isLocal = isLocalMsg,
                            isSystem = isSys
                        )
                    }

                    if (incoming.isEmpty()) return@addSnapshotListener
                    var changed = false
                    val merged = _chatMessages.value.toMutableList()
                    for (msg in incoming) {
                        if (seenChatIds.add(msg.id)) {
                            merged.add(msg)
                            changed = true
                            if (!isInitialBatch && !isChatOpen && !msg.isLocal && !msg.isSystem) {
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
                    }
                    if (changed) {
                        _chatMessages.value = merged.sortedBy { it.timestampMs }
                    }
                }
        }.onFailure { e ->
            Log.w("LiveCallViewModel", "Cloud room chat listener failed", e)
        }
    }

    private fun stopCloudRoomChatSync() {
        runCatching { cloudChatListener?.remove() }
        cloudChatListener = null
        activeCloudChatRoomKey = ""
        initialCloudChatHydrated = false
    }

    private fun saveChatToCloudRoom(
        msgId: String,
        senderName: String,
        senderId: String,
        roleLabel: String,
        text: String,
        timeStr: String,
        createdAt: Long
    ) {
        val currentSession = _session.value ?: return
        val rawRoom = _activeBreakoutRoom.value?.livekitRoomName?.ifBlank { null } ?: currentSession.roomName
        val roomKey = getSafeRoomDocKey(rawRoom, currentSession.courseId)
        val docId = getSafeCloudDocId(msgId, "msg")
        val payload = hashMapOf<String, Any?>(
            "id" to docId,
            "sender" to senderName.take(120),
            "senderId" to senderId.take(120),
            "role" to roleLabel.take(60),
            "text" to text.take(2000),
            "time" to timeStr.take(32),
            "createdAt" to createdAt,
            "isSystem" to false,
            "courseId" to currentSession.courseId?.ifBlank { null },
            "eventId" to currentSession.eventId?.ifBlank { null }
        )
        runCatching {
            firestore.collection("webrtc_rooms")
                .document(roomKey)
                .collection("messages")
                .document(docId)
                .set(payload, SetOptions.merge())

            val now = System.currentTimeMillis()
            if (now - lastRoomMetadataTouchMs > 15_000L) {
                lastRoomMetadataTouchMs = now
                firestore.collection("webrtc_rooms")
                    .document(roomKey)
                    .set(
                        hashMapOf(
                            "roomName" to normalizeLiveRoomName(rawRoom, currentSession.courseId),
                            "courseId" to currentSession.courseId?.ifBlank { null },
                            "eventId" to currentSession.eventId?.ifBlank { null },
                            "lastActivityAt" to now
                        ),
                        SetOptions.merge()
                    )
            }
        }.onFailure { e ->
            Log.w("LiveCallViewModel", "Failed to persist live room chat message", e)
        }
    }

    private fun syncLocalLiveKitProfileAndHand(lkRoom: Room, session: LiveCallSession, raised: Boolean) {
        val displayName = resolveLocalDisplayName().take(80)
        val role = resolveLocalRoleLabel().take(40)
        val isSpeaker = session.userRole == "guest_speaker" || session.userRole == "speaker"
        val attrs = mapOf(
            "bp_name" to displayName,
            "bp_role" to role,
            "bp_speaker" to if (isSpeaker) "1" else "0",
            "bp_guest" to "0",
            "bp_orient" to "portrait",
            "bp_hand" to if (raised) "1" else "0"
        )
        val metaJson = JSONObject().apply {
            put("displayName", displayName)
            put("role", role)
            put("isHost", session.isHost)
            put("isGuestSpeaker", isSpeaker)
            put("isGuest", false)
            put("cameraOrientation", "portrait")
            put("handRaised", raised)
        }.toString()

        viewModelScope.launch {
            runCatching { lkRoom.localParticipant.updateAttributes(attrs) }
            runCatching { lkRoom.localParticipant.updateMetadata(metaJson) }
        }
    }

    private fun syncRemoteParticipantMetadataAndAttributes(participant: Participant) {
        val identity = participant.identity?.value.orEmpty()
        if (identity.isBlank()) return
        val myLkId = room?.localParticipant?.identity?.value ?: localIdentity
        if (identity == myLkId) return

        val attrs = participant.attributes
        val attrName = attrs["bp_name"]?.trim()?.takeIf { it.isNotBlank() && !it.equals("Participant", ignoreCase = true) }
        if (attrName != null) remoteDisplayNames[identity] = attrName
        val attrRole = attrs["bp_role"]?.trim()?.takeIf { it.isNotBlank() }
        if (attrRole != null) remoteRoleLabels[identity] = attrRole

        var resolvedHand: Boolean? = when (attrs["bp_hand"]) {
            "1" -> true
            "0" -> false
            else -> null
        }
        if (resolvedHand == null && !participant.metadata.isNullOrBlank()) {
            val json = runCatching { JSONObject(participant.metadata!!) }.getOrNull()
            if (json != null && json.has("handRaised")) {
                resolvedHand = json.optBoolean("handRaised", false)
            }
            val metaName = json?.optString("displayName")?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("Participant", ignoreCase = true) }
            if (metaName != null) remoteDisplayNames[identity] = metaName
            val metaRole = json?.optString("role")?.trim()?.takeIf { it.isNotBlank() }
            if (metaRole != null) remoteRoleLabels[identity] = metaRole
        }

        if (resolvedHand != null) {
            val wasRaised = identity in _raisedHands.value
            if (resolvedHand && !wasRaised) {
                _raisedHands.value = _raisedHands.value + identity
                raisedHandOrderMap.putIfAbsent(identity, System.currentTimeMillis())
            } else if (!resolvedHand && wasRaised) {
                _raisedHands.value = _raisedHands.value - identity
                raisedHandOrderMap.remove(identity)
            }
        }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isBlank()) return
        val lkRoom = room ?: return
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        val myName = resolveLocalDisplayName()
        val roleLabel = resolveLocalRoleLabel()
        val now = System.currentTimeMillis()
        val msgId = "bpchat_${now}_${UUID.randomUUID().toString().take(6)}"
        val timeStr = SimpleDateFormat("h:mm a", Locale.US).format(Date(now))

        val localMsg = CallChatMessage(
            id = msgId,
            senderIdentity = myId,
            senderName = myName,
            senderRole = roleLabel,
            text = text,
            timestampMs = now,
            isLocal = true
        )
        seenChatIds.add(msgId)
        _chatMessages.value = _chatMessages.value + localMsg

        // 1. Persist to Web's exact Firestore path (`webrtc_rooms/{safeRoomKey}/messages/{docId}`)
        saveChatToCloudRoom(
            msgId = msgId,
            senderName = myName,
            senderId = myId,
            roleLabel = roleLabel,
            text = text,
            timeStr = timeStr,
            createdAt = now
        )

        viewModelScope.launch {
            runCatching {
                // 2. Real-time Backpack Web LiveKit DataChannel protocol (`bp-chat`)
                val bpChatPayload = JSONObject().apply {
                    put("kind", "bp-chat")
                    put("id", msgId)
                    put("sender", myName)
                    put("senderId", myId)
                    put("role", roleLabel)
                    put("text", text)
                    put("time", timeStr)
                    put("createdAt", now)
                }.toString().toByteArray(Charsets.UTF_8)
                lkRoom.localParticipant.publishData(
                    data = bpChatPayload,
                    reliability = DataPublishReliability.RELIABLE
                )
            }.onFailure { err ->
                Log.w("LiveCallViewModel", "Failed to publish chat message over data channel", err)
            }
        }
    }

    fun toggleHandRaise() {
        val lkRoom = room ?: return
        val next = !_isHandRaised.value
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        _isHandRaised.value = next
        if (next) {
            _raisedHands.value = _raisedHands.value + myId
            raisedHandOrderMap.putIfAbsent(myId, System.currentTimeMillis())
        } else {
            _raisedHands.value = _raisedHands.value - myId
            raisedHandOrderMap.remove(myId)
        }
        refreshParticipants()
        _session.value?.let { syncLocalLiveKitProfileAndHand(lkRoom, it, next) }
        publishHandRaiseState(lkRoom, next)
        showTemporaryBanner(if (next) "✋ You raised your hand" else "You lowered your hand", 2500L)
    }

    private fun publishHandRaiseState(lkRoom: Room, raised: Boolean) {
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        val myName = resolveLocalDisplayName()
        val roleLabel = resolveLocalRoleLabel()
        viewModelScope.launch {
            runCatching {
                // Exact Backpack Web protocol (`bp-hand-state`)
                val payload = JSONObject().apply {
                    put("kind", "bp-hand-state")
                    put("identity", myId)
                    put("displayName", myName)
                    put("role", roleLabel)
                    put("handRaised", raised)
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
        val reactionId = "rx_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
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
                // Exact Backpack Web protocol (`bp-reaction` with `senderName`)
                val payload = JSONObject().apply {
                    put("kind", "bp-reaction")
                    put("id", reactionId)
                    put("identity", myId)
                    put("senderName", myName)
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
                    put("role", resolveLocalRoleLabel())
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

    private fun publishModeratorsSync(lkRoom: Room, list: List<RoomModeratorEntry>) {
        viewModelScope.launch {
            runCatching {
                val arr = JSONArray()
                list.forEach { mod ->
                    arr.put(
                        JSONObject().apply {
                            put("id", mod.id)
                            if (!mod.userId.isNullOrBlank()) put("userId", mod.userId)
                            put("displayName", mod.displayName)
                            put("grantedAt", mod.grantedAt)
                            if (!mod.grantedBy.isNullOrBlank()) put("grantedBy", mod.grantedBy)
                        }
                    )
                }
                val json = JSONObject().apply {
                    put("kind", "bp-moderators-sync")
                    put("moderators", arr)
                }
                lkRoom.localParticipant.publishData(
                    json.toString().toByteArray(Charsets.UTF_8),
                    DataPublishReliability.RELIABLE
                )
            }
        }
    }

    // Host & Moderator actions (full Web LiveKitParticipantsPanel parity)
    fun toggleParticipantScreenShareAuth(targetIdentity: String, allow: Boolean) {
        val lkRoom = room ?: return
        if (!_canModerateCall.value) return
        val next = _authorizedScreenSharers.value.toMutableSet()
        if (allow) next.add(targetIdentity) else next.remove(targetIdentity)
        _authorizedScreenSharers.value = next
        publishScreenShareAuth(lkRoom, next, targetIdentity, allow)
    }

    fun toggleParticipantModerator(target: CallParticipantUi) {
        val lkRoom = room ?: return
        if (_session.value?.isHost != true || target.isLocal) return
        val current = _moderators.value.toMutableList()
        val existingIdx = current.indexOfFirst { matchesModerator(it, target.identity, null, target.name) }
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            showTemporaryBanner("Removed ${target.name} as Moderator.")
        } else {
            if (current.size >= MAX_MODERATORS) {
                showTemporaryBanner("Maximum $MAX_MODERATORS moderators reached.")
                return
            }
            current.add(
                RoomModeratorEntry(
                    id = target.identity,
                    displayName = target.name,
                    grantedAt = System.currentTimeMillis(),
                    grantedBy = resolveLocalDisplayName()
                )
            )
            showTemporaryBanner("${target.name} is now a Moderator.")
        }
        _moderators.value = current
        publishModeratorsSync(lkRoom, current)
        refreshParticipants()
    }

    fun muteParticipant(targetIdentity: String) {
        val lkRoom = room ?: return
        if (!_canModerateCall.value) return
        val isHost = _session.value?.isHost == true
        viewModelScope.launch {
            runCatching {
                val json = JSONObject().apply {
                    put("kind", "bp-host-media-control")
                    put("targetIdentity", targetIdentity)
                    put("muteAudio", true)
                    put("senderIsHost", isHost)
                    put("senderRole", if (isHost) "Host" else "Moderator")
                }
                lkRoom.localParticipant.publishData(
                    json.toString().toByteArray(Charsets.UTF_8),
                    DataPublishReliability.RELIABLE
                )
            }
        }
    }

    fun turnOffParticipantCamera(targetIdentity: String) {
        val lkRoom = room ?: return
        if (!_canModerateCall.value) return
        val isHost = _session.value?.isHost == true
        viewModelScope.launch {
            runCatching {
                val json = JSONObject().apply {
                    put("kind", "bp-host-media-control")
                    put("targetIdentity", targetIdentity)
                    put("turnOffVideo", true)
                    put("senderIsHost", isHost)
                    put("senderRole", if (isHost) "Host" else "Moderator")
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
        if (!_canModerateCall.value) return
        val isHost = _session.value?.isHost == true
        viewModelScope.launch {
            runCatching {
                val json = JSONObject().apply {
                    put("kind", "bp-host-media-control")
                    put("applyToAll", true)
                    put("muteAudio", true)
                    put("senderIsHost", isHost)
                    put("senderRole", if (isHost) "Host" else "Moderator")
                }
                lkRoom.localParticipant.publishData(
                    json.toString().toByteArray(Charsets.UTF_8),
                    DataPublishReliability.RELIABLE
                )
                showTemporaryBanner("Muted all participants.")
            }
        }
    }

    fun lowerParticipantHand(targetIdentity: String) {
        val lkRoom = room ?: return
        if (!_canModerateCall.value) return
        val isHost = _session.value?.isHost == true
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        _raisedHands.value = _raisedHands.value - targetIdentity
        raisedHandOrderMap.remove(targetIdentity)
        if (targetIdentity == myId) _isHandRaised.value = false
        refreshParticipants()
        viewModelScope.launch {
            runCatching {
                val json = JSONObject().apply {
                    put("kind", "bp-lower-hand")
                    put("targetIdentity", targetIdentity)
                    put("applyToAll", false)
                    put("senderIdentity", myId)
                    put("senderName", resolveLocalDisplayName())
                    put("senderRole", if (isHost) "Host" else "Moderator")
                }
                lkRoom.localParticipant.publishData(
                    json.toString().toByteArray(Charsets.UTF_8),
                    DataPublishReliability.RELIABLE
                )
            }
        }
    }

    fun lowerAllHands() {
        val lkRoom = room ?: return
        if (!_canModerateCall.value) return
        val isHost = _session.value?.isHost == true
        val myId = lkRoom.localParticipant.identity?.value ?: localIdentity
        _raisedHands.value = emptySet()
        raisedHandOrderMap.clear()
        _isHandRaised.value = false
        refreshParticipants()
        viewModelScope.launch {
            runCatching {
                val json = JSONObject().apply {
                    put("kind", "bp-lower-hand")
                    put("targetIdentity", JSONObject.NULL)
                    put("applyToAll", true)
                    put("senderIdentity", myId)
                    put("senderName", resolveLocalDisplayName())
                    put("senderRole", if (isHost) "Host" else "Moderator")
                }
                lkRoom.localParticipant.publishData(
                    json.toString().toByteArray(Charsets.UTF_8),
                    DataPublishReliability.RELIABLE
                )
                showTemporaryBanner("Lowered all raised hands.")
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
                    .thenBy { raisedHandOrderMap[it.identity?.value] ?: Long.MAX_VALUE }
                    .thenByDescending { it.isSpeaking }
                    .thenBy { resolveParticipantDisplayName(it, isLocal = false).lowercase() }
            )
            .forEach { remote ->
                list.add(buildParticipantUi(remote, isLocal = false))
            }
        _participants.value = list
    }

    private fun mapConnectionQuality(quality: ConnectionQuality): CallConnectionQuality {
        return when (quality) {
            ConnectionQuality.EXCELLENT -> CallConnectionQuality.EXCELLENT
            ConnectionQuality.GOOD -> CallConnectionQuality.GOOD
            ConnectionQuality.POOR -> CallConnectionQuality.POOR
            ConnectionQuality.LOST -> CallConnectionQuality.LOST
            ConnectionQuality.UNKNOWN -> CallConnectionQuality.UNKNOWN
        }
    }

    private fun cleanIdentityToName(identity: String): String {
        val trimmed = identity.trim()
        if (trimmed.isBlank()) return ""
        val strippedDash = trimmed.replace(Regex("\\s*-\\s*\\d{3,6}$"), "").trim()
        if (strippedDash.isNotBlank() && !strippedDash.equals("Participant", ignoreCase = true)) {
            if (strippedDash.contains("@")) {
                return strippedDash.substringBefore("@")
            }
            return strippedDash
        }
        return ""
    }

    private fun extractMetaField(metadata: String?, vararg keys: String): String? {
        if (metadata.isNullOrBlank()) return null
        val json = runCatching { JSONObject(metadata) }.getOrNull() ?: return null
        return keys.firstNotNullOfOrNull { key ->
            json.optString(key).trim().takeIf { it.isNotBlank() }
        }
    }

    private fun extractIsHostFromMeta(metadata: String?): Boolean {
        if (metadata.isNullOrBlank()) return false
        val json = runCatching { JSONObject(metadata) }.getOrNull() ?: return false
        return json.optBoolean("isHost", false) ||
            json.optString("role").equals("host", ignoreCase = true)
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

        val fromMeta = extractMetaField(participant.metadata, "displayName", "name", "userName", "fullName")
            ?.takeIf { !it.equals("Participant", ignoreCase = true) }
        if (fromMeta != null) return fromMeta

        val fromIdentity = cleanIdentityToName(identity)
        if (fromIdentity.isNotBlank()) return fromIdentity

        return "Guest"
    }

    private fun buildParticipantUi(participant: Participant, isLocal: Boolean): CallParticipantUi {
        val camPub = participant.getTrackPublication(Track.Source.CAMERA)
        val camTrack = if (!_isAudioOnlyMode.value && camPub != null && !camPub.muted) {
            camPub.track as? VideoTrack
        } else null

        val screenPub = participant.getTrackPublication(Track.Source.SCREEN_SHARE)
        val screenTrack = if (screenPub != null && !screenPub.muted) screenPub.track as? VideoTrack else null

        val micPub = participant.getTrackPublication(Track.Source.MICROPHONE)
        val isMuted = micPub == null || micPub.muted

        val identity = participant.identity?.value.orEmpty()
        val displayName = resolveParticipantDisplayName(participant, isLocal)
        val handRaised = if (isLocal) _isHandRaised.value else identity in _raisedHands.value

        val isParticipantHost = if (isLocal) {
            _session.value?.isHost == true
        } else {
            extractIsHostFromMeta(participant.metadata) ||
                remoteRoleLabels[identity].equals("Host", ignoreCase = true)
        }
        val isParticipantMod = if (isLocal) {
            _isLocalModerator.value
        } else {
            _moderators.value.any { matchesModerator(it, identity, null, displayName) }
        }
        val rawRole = if (isLocal) {
            resolveLocalRoleLabel()
        } else {
            when {
                isParticipantHost -> "Host"
                isParticipantMod -> "Mod"
                else -> remoteRoleLabels[identity]
                    ?: extractMetaField(participant.metadata, "role")
                        ?.replace("_", " ")
                        ?.replaceFirstChar { it.uppercase() }
            }
        }
        val badgeRole = when {
            isParticipantHost -> "Host"
            isParticipantMod -> "Mod"
            rawRole.equals("guest speaker", ignoreCase = true) || rawRole.equals("speaker", ignoreCase = true) -> "Speaker"
            rawRole.equals("instructor", ignoreCase = true) -> "Instructor"
            else -> null
        }

        return CallParticipantUi(
            sid = participant.sid.value.ifBlank { if (isLocal) "local" else identity },
            identity = identity,
            name = displayName,
            isLocal = isLocal,
            isSpeaking = participant.isSpeaking,
            isMicMuted = isMuted,
            isHandRaised = handRaised,
            handRaisedOrder = raisedHandOrderMap[identity] ?: Long.MAX_VALUE,
            activeReaction = participantReactions[identity],
            roleLabel = badgeRole,
            isHost = isParticipantHost,
            isModerator = isParticipantMod,
            connectionQuality = mapConnectionQuality(participant.connectionQuality),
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
        if (_isAudioOnlyMode.value) {
            showTemporaryBanner("Turn off Audio-Only Data Saver to enable your camera.")
            return
        }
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
        val currentSession = _session.value
        if (_activeBreakoutRoom.value != null && currentSession != null) {
            viewModelScope.launch {
                LiveKitTokenClient.notifyLeaveBreakoutRoom(
                    mainRoomName = currentSession.roomName,
                    participantIdentity = localIdentity,
                    participantName = resolveLocalDisplayName(),
                    userId = currentSession.userId,
                    role = currentSession.userRole,
                    isHost = currentSession.isHost,
                    courseId = currentSession.courseId,
                    eventId = currentSession.eventId
                )
            }
        }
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

    private fun disconnectRoomOnly() {
        roomEventsJob?.cancel()
        roomEventsJob = null
        val oldRoom = room
        room = null
        _participants.value = emptyList()
        _isScreenSharing.value = false
        ScreenShareForegroundService.stop(appContext)
        runCatching { oldRoom?.disconnect() }
        runCatching { oldRoom?.release() }
    }

    private fun cleanupRoomInternal() {
        stopCloudRoomChatSync()
        durationTimerJob?.cancel()
        durationTimerJob = null
        toastClearJob?.cancel()
        toastClearJob = null
        statusBannerClearJob?.cancel()
        statusBannerClearJob = null
        captionClearJob?.cancel()
        captionClearJob = null
        broadcastClearJob?.cancel()
        broadcastClearJob = null
        disconnectRoomOnly()
        isChatOpen = false
        remoteDisplayNames.clear()
        remoteRoleLabels.clear()
        participantReactions.clear()
        raisedHandOrderMap.clear()
        seenChatIds.clear()
        _isMicEnabled.value = false
        _isCameraEnabled.value = false
        _authorizedScreenSharers.value = emptySet()
        _canShareScreen.value = false
        _moderators.value = emptyList()
        _isLocalModerator.value = false
        _canModerateCall.value = false
        _statusBanner.value = null
        _chatMessages.value = emptyList()
        _unreadChatCount.value = 0
        _latestChatToast.value = null
        _isHandRaised.value = false
        _raisedHands.value = emptySet()
        _activeReactions.value = emptyList()
        _pinnedParticipantIdentity.value = null
        _stageLayoutMode.value = StageLayoutMode.AUTO
        _isAudioOnlyMode.value = false
        _localConnectionQuality.value = CallConnectionQuality.UNKNOWN
        _liveCaptions.value = emptyList()
        _activeCaption.value = null
        _recordingPermissionMode.value = "none"
        _breakoutSession.value = null
        _activeBreakoutRoom.value = null
        _breakoutBroadcast.value = null
        _isSwitchingBreakout.value = false
    }

    override fun onCleared() {
        super.onCleared()
        cleanupRoomInternal()
    }
}
