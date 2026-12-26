package com.example.data.repository

import android.content.Context
import com.example.data.model.LiveClassHelpers
import org.json.JSONArray
import org.json.JSONObject

data class PendingWaitingRoomEntry(
    val room: String,
    val title: String,
    val courseId: String? = null,
    val eventId: String? = null,
    val sessionId: String? = null,
    val isEvent: Boolean = true,
    val requestedAt: Long = System.currentTimeMillis()
)

data class ServerWaitingRoomAdmittedPayload(
    val room: String,
    val courseId: String? = null,
    val eventId: String? = null,
    val admittedAt: Long = System.currentTimeMillis()
)

data class ServerWaitingRoomEndedPayload(
    val room: String,
    val courseId: String? = null,
    val eventId: String? = null,
    val endedAt: Long = System.currentTimeMillis()
)

data class ServerWaitingRoomEntry(
    val userId: String,
    val name: String = "",
    val email: String? = null,
    val role: String = "student",
    val status: String = "waiting", // "waiting" | "admitted" | "rejected"
    val sessionId: String? = null,
    val requestedAt: Long? = null,
    val admittedAt: Long? = null
)

data class ServerWaitingRoomResult(
    val waiting: List<ServerWaitingRoomEntry> = emptyList(),
    val all: List<ServerWaitingRoomEntry> = emptyList(),
    val roomStatus: String? = null, // "active" | "ended" | "waiting"
    val callInSession: Boolean = false
)

data class WaitingRoomAdmittedAlert(
    val id: String,
    val room: String,
    val title: String,
    val courseId: String? = null,
    val eventId: String? = null,
    val sessionId: String? = null,
    val isEvent: Boolean = true,
    val admittedAt: Long = System.currentTimeMillis()
)

/**
 * Exact Android port of Web `src/lib/waitingRoomWatcher.ts`.
 * Tracks live event / live class waiting rooms the user has requested to join on this device
 * (6-hour TTL) and evaluates suppression rules so the floating "Accepted From Waiting Room"
 * popup only appears when the user is NOT already inside that call.
 */
object WaitingRoomWatcher {
    private const val PREFS_NAME = "bp_pending_waiting_rooms_v1"
    private const val KEY_ENTRIES = "entries"
    const val PENDING_WAITING_ROOM_TTL_MS = 6L * 60L * 60L * 1000L

    fun normalizeRoom(room: String?, fallbackId: String? = null): String {
        val normalized = LiveClassHelpers.normalizeLiveRoomName(room, fallbackId)
        return normalized.trim().lowercase()
    }

    fun readPendingWaitingRooms(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): List<PendingWaitingRoomEntry> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        val parsed = runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<PendingWaitingRoomEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val room = obj.optString("room").trim()
                if (room.isBlank()) continue
                val requestedAt = obj.optLong("requestedAt", 0L)
                if (requestedAt <= 0L || (nowMs - requestedAt) > PENDING_WAITING_ROOM_TTL_MS) continue
                list.add(
                    PendingWaitingRoomEntry(
                        room = room,
                        title = obj.optString("title", "Live Session").ifBlank { "Live Session" },
                        courseId = obj.optString("courseId").trim().ifBlank { null },
                        eventId = obj.optString("eventId").trim().ifBlank { null },
                        sessionId = obj.optString("sessionId").trim().ifBlank { null },
                        isEvent = obj.optBoolean("isEvent", true),
                        requestedAt = requestedAt
                    )
                )
            }
            list
        }.getOrDefault(emptyList())

        return parsed.sortedByDescending { it.requestedAt }
    }

    private fun writePendingWaitingRooms(context: Context, entries: List<PendingWaitingRoomEntry>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray()
        entries.take(25).forEach { e ->
            arr.put(JSONObject().apply {
                put("room", e.room)
                put("title", e.title)
                if (!e.courseId.isNullOrBlank()) put("courseId", e.courseId)
                if (!e.eventId.isNullOrBlank()) put("eventId", e.eventId)
                if (!e.sessionId.isNullOrBlank()) put("sessionId", e.sessionId)
                put("isEvent", e.isEvent)
                put("requestedAt", e.requestedAt)
            })
        }
        prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }

    fun recordPendingWaitingRoom(
        context: Context,
        room: String,
        title: String,
        courseId: String? = null,
        eventId: String? = null,
        sessionId: String? = null,
        isEvent: Boolean = true
    ) {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(room, courseId ?: eventId)
        if (cleanRoom.isBlank()) return
        val keyNorm = normalizeRoom(cleanRoom, courseId ?: eventId)
        val existing = readPendingWaitingRooms(context)
            .filterNot { normalizeRoom(it.room, it.courseId ?: it.eventId) == keyNorm }
        val entry = PendingWaitingRoomEntry(
            room = cleanRoom,
            title = title.trim().ifBlank { "Live Session" },
            courseId = courseId?.trim()?.ifBlank { null },
            eventId = eventId?.trim()?.ifBlank { null },
            sessionId = sessionId?.trim()?.ifBlank { null },
            isEvent = isEvent,
            requestedAt = System.currentTimeMillis()
        )
        writePendingWaitingRooms(context, listOf(entry) + existing)
    }

    fun clearPendingWaitingRoom(
        context: Context,
        room: String? = null,
        eventId: String? = null,
        courseId: String? = null
    ) {
        val targetRoomNorm = room?.takeIf { it.isNotBlank() }?.let { normalizeRoom(it, courseId ?: eventId) }
        val existing = readPendingWaitingRooms(context)
        val filtered = existing.filterNot { entry ->
            val entryRoomNorm = normalizeRoom(entry.room, entry.courseId ?: entry.eventId)
            (targetRoomNorm != null && entryRoomNorm == targetRoomNorm) ||
                (!eventId.isNullOrBlank() && entry.eventId == eventId) ||
                (!courseId.isNullOrBlank() && entry.courseId == courseId && targetRoomNorm == null)
        }
        if (filtered.size != existing.size) {
            writePendingWaitingRooms(context, filtered)
        }
    }

    /**
     * Exact Web `shouldDisplayAcceptedWaitingRoomAlert` suppression check:
     * Strictly requires the call to be actively in session, and suppresses the popup
     * if the alert was already dismissed/handled or if the user is currently connected
     * to that room (full-screen or minimized in In-App PiP).
     */
    fun shouldDisplayAcceptedWaitingRoomAlert(
        alert: WaitingRoomAdmittedAlert,
        isCallInSession: Boolean = true,
        dismissedKeys: Set<String>,
        activeCallRoom: String?,
        activeCallEventId: String?,
        activeCallCourseId: String?
    ): Boolean {
        if (alert.room.isBlank()) return false
        if (!isCallInSession) return false
        if (alert.id in dismissedKeys) return false
        val alertRoomNorm = normalizeRoom(alert.room, alert.courseId ?: alert.eventId)
        if (!activeCallRoom.isNullOrBlank()) {
            val activeNorm = normalizeRoom(activeCallRoom, activeCallCourseId ?: activeCallEventId)
            if (activeNorm.isNotBlank() && activeNorm == alertRoomNorm) {
                return false
            }
        }
        if (!alert.eventId.isNullOrBlank() && !activeCallEventId.isNullOrBlank() && alert.eventId == activeCallEventId) {
            return false
        }
        return true
    }
}
