package com.example.ui.live

import io.livekit.android.room.track.VideoTrack

enum class StageLayoutMode(val label: String, val subtitle: String) {
    AUTO("Auto", "Smart stage focus"),
    GRID("Grid", "Equal tiles for everyone"),
    SPOTLIGHT("Spotlight", "Pin speaker with filmstrip")
}

enum class CallConnectionQuality {
    EXCELLENT,
    GOOD,
    POOR,
    LOST,
    UNKNOWN
}

data class RoomModeratorEntry(
    val id: String,
    val userId: String? = null,
    val displayName: String,
    val grantedAt: Long = System.currentTimeMillis(),
    val grantedBy: String? = null
)

data class CallCaptionEntry(
    val id: String,
    val identity: String,
    val speaker: String,
    val role: String = "Participant",
    val text: String,
    val isFinal: Boolean = true,
    val timestamp: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class BreakoutRoomUi(
    val id: String,
    val index: Int,
    val name: String,
    val livekitRoomName: String,
    val occupantCount: Int = 0,
    val assignedCount: Int = 0
)

data class BreakoutBroadcastUi(
    val id: String,
    val message: String,
    val senderName: String,
    val sentAt: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + 18_000L
)

data class BreakoutSessionUi(
    val mainRoom: String,
    val status: String = "idle", // "idle" | "active" | "closing"
    val roundNumber: Int = 0,
    val mode: String = "auto_shuffle",
    val rooms: List<BreakoutRoomUi> = emptyList(),
    val assignedRoomIdForMe: String? = null,
    val roundEndsAt: Long? = null,
    val closingEndsAt: Long? = null
) {
    val isActive: Boolean
        get() = (status == "active" || status == "closing") && rooms.isNotEmpty()
}

data class CallParticipantUi(
    val sid: String,
    val identity: String,
    val name: String,
    val isLocal: Boolean,
    val isSpeaking: Boolean,
    val isMicMuted: Boolean,
    val isHandRaised: Boolean = false,
    val handRaisedOrder: Long = Long.MAX_VALUE,
    val activeReaction: String? = null,
    val roleLabel: String? = null,
    val isHost: Boolean = false,
    val isModerator: Boolean = false,
    val connectionQuality: CallConnectionQuality = CallConnectionQuality.UNKNOWN,
    val cameraTrack: VideoTrack?,
    val screenShareTrack: VideoTrack?
)

data class CallChatMessage(
    val id: String,
    val senderIdentity: String,
    val senderName: String,
    val senderRole: String? = null,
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
