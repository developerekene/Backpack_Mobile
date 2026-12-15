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

data class CallParticipantUi(
    val sid: String,
    val identity: String,
    val name: String,
    val isLocal: Boolean,
    val isSpeaking: Boolean,
    val isMicMuted: Boolean,
    val cameraTrack: VideoTrack?,
    val screenShareTrack: VideoTrack?
)

sealed interface LiveCallUiState {
    data object Idle : LiveCallUiState
    data class Connecting(val statusText: String = "Connecting to live room...") : LiveCallUiState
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
    private var localIdentity: String = ""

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

    fun currentRoom(): Room? = room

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
            _statusBanner.value = "The host revoked screen sharing permission."
        }
    }

    fun joinSession(
        session: LiveCallSession,
        hasAudioPermission: Boolean,
        hasCameraPermission: Boolean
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

        val cleanBase = session.participantName
            .replace(Regex("[^\\w\\s.-]"), "")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(26)
            .ifBlank { "Participant" }
        val instanceTag = (System.currentTimeMillis() % 100000).toString()
        localIdentity = "$cleanBase - $instanceTag"
        recomputeCanShareScreen()

        viewModelScope.launch {
            val tokenResult = LiveKitTokenClient.fetchToken(
                roomName = session.roomName,
                participantIdentity = localIdentity,
                participantName = session.participantName.ifBlank { "Participant" },
                userId = session.userId,
                role = session.userRole,
                isHost = session.isHost,
                courseId = session.courseId,
                eventId = session.eventId
            )

            val tokenData = tokenResult.getOrElse { err ->
                _uiState.value = LiveCallUiState.Error(err.message ?: "Unable to join live call.")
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

                if (hasAudioPermission) {
                    runCatching { lkRoom.localParticipant.setMicrophoneEnabled(true) }
                        .onSuccess { _isMicEnabled.value = true }
                } else {
                    _isMicEnabled.value = false
                }

                if (hasCameraPermission) {
                    runCatching { lkRoom.localParticipant.setCameraEnabled(true) }
                        .onSuccess { _isCameraEnabled.value = true }
                } else {
                    _isCameraEnabled.value = false
                }

                _uiState.value = LiveCallUiState.Connected
                broadcastLocalProfile(lkRoom, session)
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
                        refreshParticipants()
                    }
                    is RoomEvent.DataReceived -> {
                        handleDataPacket(event.data, lkRoom)
                    }
                    is RoomEvent.ParticipantConnected -> {
                        // Sync current screen-share authorizations to newly joined participants (Web parity)
                        if (_session.value?.isHost == true && _authorizedScreenSharers.value.isNotEmpty()) {
                            publishScreenShareAuth(lkRoom, _authorizedScreenSharers.value, null, null)
                        }
                        refreshParticipants()
                    }
                    is RoomEvent.ParticipantDisconnected,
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
     * Speaks the exact Web LiveKit data channel protocol (`LiveKitCall.tsx`)
     * for cross-platform room ending, screen-share authorization, and host media moderation.
     */
    private fun handleDataPacket(bytes: ByteArray, lkRoom: Room) {
        val parsed = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull() ?: return
        val kind = parsed.optString("kind")
        val currentSession = _session.value ?: return
        val myLkIdentity = lkRoom.localParticipant.identity?.value ?: localIdentity

        when (kind) {
            "bp-room-ended" -> {
                leaveCall()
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
                    _statusBanner.value = "The host allowed you to share your screen."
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
                        _statusBanner.value = when {
                            muteAudio && turnOffVideo -> "The host muted your microphone and turned off your camera."
                            muteAudio -> "The host muted your microphone."
                            turnOffVideo -> "The host turned off your camera."
                            else -> _statusBanner.value
                        }
                        refreshParticipants()
                    }
                }
            }
            "bp-profile-request" -> {
                broadcastLocalProfile(lkRoom, currentSession)
            }
        }
    }

    private fun broadcastLocalProfile(lkRoom: Room, session: LiveCallSession) {
        viewModelScope.launch {
            runCatching {
                val payload = JSONObject().apply {
                    put("kind", "bp-profile")
                    put("identity", lkRoom.localParticipant.identity?.value ?: localIdentity)
                    put("displayName", session.participantName)
                    put("role", session.userRole)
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
                _statusBanner.value = "Muted all participants."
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
            .sortedBy { it.name?.lowercase() ?: it.identity?.value.orEmpty() }
            .forEach { remote ->
                list.add(buildParticipantUi(remote, isLocal = false))
            }
        _participants.value = list
    }

    private fun buildParticipantUi(participant: Participant, isLocal: Boolean): CallParticipantUi {
        val camPub = participant.getTrackPublication(Track.Source.CAMERA)
        val camTrack = if (camPub != null && !camPub.muted) camPub.track as? VideoTrack else null

        val screenPub = participant.getTrackPublication(Track.Source.SCREEN_SHARE)
        val screenTrack = if (screenPub != null && !screenPub.muted) screenPub.track as? VideoTrack else null

        val micPub = participant.getTrackPublication(Track.Source.MICROPHONE)
        val isMuted = micPub == null || micPub.muted

        val fallbackName = if (isLocal) {
            _session.value?.participantName?.ifBlank { null } ?: "You"
        } else {
            "Participant"
        }
        val displayName = participant.name?.ifBlank { null } ?: fallbackName

        return CallParticipantUi(
            sid = participant.sid.value.ifBlank { if (isLocal) "local" else participant.identity?.value.orEmpty() },
            identity = participant.identity?.value.orEmpty(),
            name = displayName,
            isLocal = isLocal,
            isSpeaking = participant.isSpeaking,
            isMicMuted = isMuted,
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
                    _statusBanner.value = "Unable to toggle microphone. Check audio permission."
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
                    _statusBanner.value = "Unable to toggle camera. Check camera permission."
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
            _statusBanner.value = "Only the host or authorized presenters can share their screen."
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
                _statusBanner.value = "Screen sharing could not be started: ${e.message ?: "Permission denied"}"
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
            // Broadcast Web-compatible bp-room-ended signal to all Web & Mobile participants first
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
        val oldRoom = room
        room = null
        _participants.value = emptyList()
        _isMicEnabled.value = false
        _isCameraEnabled.value = false
        _isScreenSharing.value = false
        _authorizedScreenSharers.value = emptySet()
        _canShareScreen.value = false
        _statusBanner.value = null
        ScreenShareForegroundService.stop(appContext)
        runCatching { oldRoom?.disconnect() }
        runCatching { oldRoom?.release() }
    }

    override fun onCleared() {
        super.onCleared()
        cleanupRoomInternal()
    }
}
