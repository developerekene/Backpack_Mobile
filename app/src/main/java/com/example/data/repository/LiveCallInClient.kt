package com.example.data.repository

import android.util.Log
import com.example.data.model.LiveClassHelpers
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class DirectoryUser(
    val id: String,
    val name: String,
    val email: String = "",
    val role: String = "student"
)

data class LiveCallInRecord(
    val id: String,
    val room: String,
    val courseId: String? = null,
    val eventId: String? = null,
    val sessionTitle: String = "Live Session",
    val isEventCall: Boolean = false,
    val joinUrl: String = "",
    val note: String? = null,
    val targetUserId: String,
    val targetName: String,
    val targetEmail: String? = null,
    val targetRole: String? = null,
    val callerId: String = "",
    val callerName: String = "Host",
    val callerRole: String = "host", // "host" | "moderator"
    val status: String = "ringing", // "ringing" | "accepted" | "declined" | "cancelled" | "missed"
    val createdAt: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + LiveCallInClient.CALL_IN_RING_TTL_MS,
    val respondedAt: Long? = null
)

data class CallInCandidate(
    val id: String,
    val name: String,
    val email: String = "",
    val role: String = "student",
    val inPrimaryGroup: Boolean = false,
    val groupLabel: String? = null
)

data class RankedCallInCandidate(
    val candidate: CallInCandidate,
    val isAlreadyInCall: Boolean
)

/**
 * Exact Web v0.3.0 parity client for Backpack Live Call-In (`src/lib/liveCallIn.ts`).
 * Uses the exact same KeySafe backend (`/api/webrtc/call-in` endpoints) and Firestore mirror
 * (`webrtc_rooms/{roomKey}/call_ins/{callInId}`) so hosts and attendees seamlessly
 * ring across Web and Android as a single unified platform.
 */
object LiveCallInClient {

    private const val TAG = "LiveCallInClient"
    private const val PROD_BACKEND_URL = "https://keysafe-ntia.onrender.com"
    const val CALL_IN_RING_TTL_MS = 45_000L
    private const val HIDDEN_ADMIN_EMAIL = "ekenehq@gmail.com"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val sseClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Never timeout long-lived SSE stream
        .writeTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val firestore by lazy { Firebase.firestore }

    private val _serverWaitingRoomAdmissions = MutableSharedFlow<ServerWaitingRoomAdmittedPayload>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val serverWaitingRoomAdmissions: SharedFlow<ServerWaitingRoomAdmittedPayload> =
        _serverWaitingRoomAdmissions.asSharedFlow()

    private val _serverWaitingRoomEnded = MutableSharedFlow<ServerWaitingRoomEndedPayload>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val serverWaitingRoomEnded: SharedFlow<ServerWaitingRoomEndedPayload> =
        _serverWaitingRoomEnded.asSharedFlow()

    private fun normalizeStr(value: String?): String = value?.trim()?.lowercase().orEmpty()

    private fun safeRoomDocKey(roomName: String, courseId: String? = null, eventId: String? = null): String {
        val normalized = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        return normalized.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(120).ifBlank { "default_room" }
    }

    private fun urlEncode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)

    private suspend fun fetchFirebaseIdToken(): String? = runCatching {
        Firebase.auth.currentUser?.getIdToken(false)?.await()?.token?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun Request.Builder.withOptionalBearer(idToken: String?): Request.Builder {
        if (!idToken.isNullOrBlank()) {
            header("Authorization", "Bearer $idToken")
        }
        return this
    }

    fun isCallInStillRinging(record: LiveCallInRecord, nowMs: Long = System.currentTimeMillis()): Boolean {
        return record.status == "ringing" && record.expiresAt > nowMs
    }

    fun filterAndRankCallInCandidates(
        candidates: List<CallInCandidate>,
        query: String,
        scope: String, // "primary" | "all"
        excludeUserId: String? = null,
        connectedIdentifiers: Set<String> = emptySet()
    ): List<RankedCallInCandidate> {
        val cleanQuery = normalizeStr(query)
        val normalizedConnected = connectedIdentifiers
            .map { normalizeStr(it) }
            .filter { it.isNotBlank() }
            .toSet()

        val seenIds = HashSet<String>()
        val result = ArrayList<RankedCallInCandidate>()

        for (candidate in candidates) {
            val id = candidate.id.trim()
            if (id.isBlank() || !seenIds.add(id)) continue
            if (!excludeUserId.isNullOrBlank() && id == excludeUserId) continue

            val roleLower = normalizeStr(candidate.role)
            val emailLower = normalizeStr(candidate.email)
            if (roleLower == "super_admin" || emailLower == HIDDEN_ADMIN_EMAIL) continue

            if (scope == "primary" && !candidate.inPrimaryGroup) continue

            if (cleanQuery.isNotBlank()) {
                val haystack = "${normalizeStr(candidate.name)} $emailLower $roleLower ${normalizeStr(candidate.groupLabel)}"
                if (!haystack.contains(cleanQuery)) continue
            }

            val idNorm = normalizeStr(id)
            val nameNorm = normalizeStr(candidate.name)
            val isAlreadyInCall = normalizedConnected.contains(idNorm) ||
                (emailLower.isNotBlank() && normalizedConnected.contains(emailLower)) ||
                (nameNorm.isNotBlank() && normalizedConnected.contains(nameNorm))

            result.add(RankedCallInCandidate(candidate = candidate, isAlreadyInCall = isAlreadyInCall))
        }

        return result.sortedWith(
            compareBy<RankedCallInCandidate>(
                { if (it.isAlreadyInCall) 1 else 0 },
                { if (it.candidate.inPrimaryGroup) 0 else 1 },
                { it.candidate.name.lowercase() }
            )
        )
    }

    private fun parseCallInJson(obj: JSONObject?): LiveCallInRecord? {
        if (obj == null) return null
        val id = obj.optString("id").trim()
        val room = obj.optString("room").trim()
        val targetUserId = obj.optString("targetUserId").trim()
        if (id.isBlank() || room.isBlank() || targetUserId.isBlank()) return null

        val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
        val expiresAt = obj.optLong("expiresAt", createdAt + CALL_IN_RING_TTL_MS)
        val rawStatus = obj.optString("status", "ringing").trim().lowercase()
        val effectiveStatus = if (rawStatus == "ringing" && expiresAt <= System.currentTimeMillis()) "missed" else rawStatus

        return LiveCallInRecord(
            id = id,
            room = room,
            courseId = obj.optString("courseId").trim().ifBlank { null },
            eventId = obj.optString("eventId").trim().ifBlank { null },
            sessionTitle = obj.optString("sessionTitle", "Live Session").trim().ifBlank { "Live Session" },
            isEventCall = obj.optBoolean("isEventCall", false),
            joinUrl = obj.optString("joinUrl").trim(),
            note = obj.optString("note").trim().ifBlank { null },
            targetUserId = targetUserId,
            targetName = obj.optString("targetName", "Participant").trim().ifBlank { "Participant" },
            targetEmail = obj.optString("targetEmail").trim().ifBlank { null },
            targetRole = obj.optString("targetRole").trim().ifBlank { null },
            callerId = obj.optString("callerId").trim(),
            callerName = obj.optString("callerName", "Host").trim().ifBlank { "Host" },
            callerRole = obj.optString("callerRole", "host").trim().ifBlank { "host" },
            status = effectiveStatus,
            createdAt = createdAt,
            expiresAt = expiresAt,
            respondedAt = if (obj.has("respondedAt") && !obj.isNull("respondedAt")) obj.optLong("respondedAt") else null
        )
    }

    private fun parseCallInMap(docId: String, map: Map<String, Any?>?): LiveCallInRecord? {
        if (map == null) return null
        val id = (map["id"] as? String)?.trim().orEmpty().ifBlank { docId }
        val room = (map["room"] as? String)?.trim().orEmpty()
        val targetUserId = (map["targetUserId"] as? String)?.trim().orEmpty()
        if (id.isBlank() || room.isBlank() || targetUserId.isBlank()) return null

        val createdAt = (map["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
        val expiresAt = (map["expiresAt"] as? Number)?.toLong() ?: (createdAt + CALL_IN_RING_TTL_MS)
        val rawStatus = (map["status"] as? String)?.trim()?.lowercase().orEmpty().ifBlank { "ringing" }
        val effectiveStatus = if (rawStatus == "ringing" && expiresAt <= System.currentTimeMillis()) "missed" else rawStatus

        return LiveCallInRecord(
            id = id,
            room = room,
            courseId = (map["courseId"] as? String)?.trim()?.ifBlank { null },
            eventId = (map["eventId"] as? String)?.trim()?.ifBlank { null },
            sessionTitle = (map["sessionTitle"] as? String)?.trim()?.ifBlank { null } ?: "Live Session",
            isEventCall = (map["isEventCall"] as? Boolean) ?: false,
            joinUrl = (map["joinUrl"] as? String)?.trim().orEmpty(),
            note = (map["note"] as? String)?.trim()?.ifBlank { null },
            targetUserId = targetUserId,
            targetName = (map["targetName"] as? String)?.trim()?.ifBlank { null } ?: "Participant",
            targetEmail = (map["targetEmail"] as? String)?.trim()?.ifBlank { null },
            targetRole = (map["targetRole"] as? String)?.trim()?.ifBlank { null },
            callerId = (map["callerId"] as? String)?.trim().orEmpty(),
            callerName = (map["callerName"] as? String)?.trim()?.ifBlank { null } ?: "Host",
            callerRole = (map["callerRole"] as? String)?.trim()?.ifBlank { null } ?: "host",
            status = effectiveStatus,
            createdAt = createdAt,
            expiresAt = expiresAt,
            respondedAt = (map["respondedAt"] as? Number)?.toLong()
        )
    }

    private fun parseCallInArray(arr: JSONArray?): List<LiveCallInRecord> {
        if (arr == null) return emptyList()
        val out = ArrayList<LiveCallInRecord>(arr.length())
        for (i in 0 until arr.length()) {
            parseCallInJson(arr.optJSONObject(i))?.let { out.add(it) }
        }
        return out.sortedByDescending { it.createdAt }
    }

    private suspend fun mirrorCallInToFirestore(record: LiveCallInRecord) {
        runCatching {
            val roomDocKey = safeRoomDocKey(record.room, record.courseId, record.eventId)
            val payload = hashMapOf<String, Any>(
                "id" to record.id,
                "room" to record.room,
                "sessionTitle" to record.sessionTitle,
                "isEventCall" to record.isEventCall,
                "joinUrl" to record.joinUrl,
                "targetUserId" to record.targetUserId,
                "targetName" to record.targetName,
                "callerId" to record.callerId,
                "callerName" to record.callerName,
                "callerRole" to record.callerRole,
                "status" to record.status,
                "createdAt" to record.createdAt,
                "expiresAt" to record.expiresAt,
                "updatedAt" to System.currentTimeMillis()
            )
            record.courseId?.let { payload["courseId"] = it }
            record.eventId?.let { payload["eventId"] = it }
            record.note?.let { payload["note"] = it }
            record.targetEmail?.let { payload["targetEmail"] = it }
            record.targetRole?.let { payload["targetRole"] = it }
            record.respondedAt?.let { payload["respondedAt"] = it }

            firestore.collection("webrtc_rooms")
                .document(roomDocKey)
                .collection("call_ins")
                .document(record.id)
                .set(payload, SetOptions.merge())
                .await()
        }
    }

    suspend fun initiateLiveCallIn(
        roomName: String,
        sessionTitle: String,
        isEventCall: Boolean,
        targetUserId: String,
        targetName: String,
        targetEmail: String? = null,
        targetRole: String? = null,
        callerId: String,
        callerName: String,
        callerRole: String,
        isHost: Boolean,
        isModerator: Boolean,
        courseId: String? = null,
        eventId: String? = null,
        note: String? = null
    ): Result<Pair<LiveCallInRecord, List<LiveCallInRecord>>> = withContext(Dispatchers.IO) {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        val now = System.currentTimeMillis()
        val callInId = "callin_${now}_${UUID.randomUUID().toString().replace("-", "").take(6)}"
        val cleanNote = note?.trim()?.take(160)?.ifBlank { null }
        val joinUrl = when {
            !eventId.isNullOrBlank() ->
                "/live/${urlEncode(cleanRoom)}?eventId=${urlEncode(eventId)}&callInId=${urlEncode(callInId)}"
            !courseId.isNullOrBlank() ->
                "/live/${urlEncode(cleanRoom)}?courseId=${urlEncode(courseId)}&callInId=${urlEncode(callInId)}"
            else ->
                "/live/${urlEncode(cleanRoom)}?callInId=${urlEncode(callInId)}"
        }

        val bodyJson = JSONObject().apply {
            put("id", callInId)
            put("room", cleanRoom)
            put("roomName", cleanRoom)
            if (!courseId.isNullOrBlank()) put("courseId", courseId)
            if (!eventId.isNullOrBlank()) put("eventId", eventId)
            put("sessionTitle", sessionTitle.ifBlank { "Live Session" })
            put("isEventCall", isEventCall)
            put("joinUrl", joinUrl)
            if (cleanNote != null) put("note", cleanNote)
            put("targetUserId", targetUserId)
            put("targetName", targetName.ifBlank { "Participant" })
            if (!targetEmail.isNullOrBlank()) put("targetEmail", targetEmail)
            if (!targetRole.isNullOrBlank()) put("targetRole", targetRole)
            put("callerName", callerName.ifBlank { "Host" })
            put("role", callerRole.ifBlank { if (isHost) "instructor" else "student" })
            put("isHost", isHost)
            put("isModerator", isModerator)
            if (callerId.isNotBlank()) put("senderId", callerId)
        }

        val idToken = fetchFirebaseIdToken()
        var lastError = "Failed to initiate live call-in."
        for (attempt in 0..1) {
            try {
                val request = Request.Builder()
                    .url("$PROD_BACKEND_URL/api/webrtc/call-in")
                    .post(bodyJson.toString().toRequestBody(JSON_MEDIA))
                    .header("Accept", "application/json")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .withOptionalBearer(idToken)
                    .build()

                apiClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    val json = runCatching { JSONObject(raw) }.getOrNull()
                    if (response.isSuccessful && json?.optBoolean("success", false) == true) {
                        val serverRecord = parseCallInJson(json.optJSONObject("callIn"))
                            ?: LiveCallInRecord(
                                id = callInId,
                                room = cleanRoom,
                                courseId = courseId,
                                eventId = eventId,
                                sessionTitle = sessionTitle,
                                isEventCall = isEventCall,
                                joinUrl = joinUrl,
                                note = cleanNote,
                                targetUserId = targetUserId,
                                targetName = targetName,
                                targetEmail = targetEmail,
                                targetRole = targetRole,
                                callerId = callerId,
                                callerName = callerName,
                                callerRole = if (isHost) "host" else "moderator",
                                status = "ringing",
                                createdAt = now,
                                expiresAt = now + CALL_IN_RING_TTL_MS
                            )
                        val callIns = parseCallInArray(json.optJSONArray("callIns"))
                        mirrorCallInToFirestore(serverRecord)
                        return@withContext Result.success(serverRecord to callIns)
                    } else {
                        lastError = json?.optString("error")?.ifBlank { null }
                            ?: "Call-in failed (${response.code})"
                        if (response.code in 400..499) {
                            return@withContext Result.failure(IllegalStateException(lastError))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "initiateLiveCallIn attempt $attempt error: ${e.message}")
                lastError = e.message ?: lastError
            }
            if (attempt == 0) delay(900L)
        }

        // Fallback: mirror directly to Firestore so mobile/web listeners still receive the ring
        val fallbackRecord = LiveCallInRecord(
            id = callInId,
            room = cleanRoom,
            courseId = courseId,
            eventId = eventId,
            sessionTitle = sessionTitle.ifBlank { "Live Session" },
            isEventCall = isEventCall,
            joinUrl = joinUrl,
            note = cleanNote,
            targetUserId = targetUserId,
            targetName = targetName.ifBlank { "Participant" },
            targetEmail = targetEmail,
            targetRole = targetRole,
            callerId = callerId,
            callerName = callerName.ifBlank { "Host" },
            callerRole = if (isHost) "host" else "moderator",
            status = "ringing",
            createdAt = now,
            expiresAt = now + CALL_IN_RING_TTL_MS
        )
        mirrorCallInToFirestore(fallbackRecord)
        Result.failure(IllegalStateException(lastError))
    }

    suspend fun fetchRoomCallIns(
        roomName: String,
        courseId: String? = null,
        eventId: String? = null
    ): List<LiveCallInRecord> = withContext(Dispatchers.IO) {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        val params = buildString {
            append("room=").append(urlEncode(cleanRoom))
            if (!courseId.isNullOrBlank()) append("&courseId=").append(urlEncode(courseId))
            if (!eventId.isNullOrBlank()) append("&eventId=").append(urlEncode(eventId))
        }
        val idToken = fetchFirebaseIdToken()
        val backendList = runCatching {
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/webrtc/call-in/room?$params")
                .get()
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .withOptionalBearer(idToken)
                .build()
            apiClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                parseCallInArray(json.optJSONArray("callIns"))
            }
        }.getOrNull()

        if (backendList != null) return@withContext backendList

        // Firestore fallback
        runCatching {
            val roomDocKey = safeRoomDocKey(cleanRoom, courseId, eventId)
            val snap = firestore.collection("webrtc_rooms")
                .document(roomDocKey)
                .collection("call_ins")
                .get()
                .await()
            snap.documents.mapNotNull { doc -> parseCallInMap(doc.id, doc.data) }
                .sortedByDescending { it.createdAt }
        }.getOrDefault(emptyList())
    }

    suspend fun respondToLiveCallIn(
        callInId: String,
        roomName: String,
        status: String, // "accepted" | "declined" | "cancelled"
        courseId: String? = null,
        eventId: String? = null,
        isHost: Boolean = false,
        isModerator: Boolean = false,
        senderId: String? = null
    ): Result<List<LiveCallInRecord>> = withContext(Dispatchers.IO) {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        val now = System.currentTimeMillis()

        // Mirror status update to Firestore immediately for instant cross-device state
        runCatching {
            val roomDocKey = safeRoomDocKey(cleanRoom, courseId, eventId)
            firestore.collection("webrtc_rooms")
                .document(roomDocKey)
                .collection("call_ins")
                .document(callInId)
                .set(
                    mapOf(
                        "status" to status,
                        "respondedAt" to now,
                        "updatedAt" to now
                    ),
                    SetOptions.merge()
                )
                .await()
        }

        val bodyJson = JSONObject().apply {
            put("callInId", callInId)
            put("room", cleanRoom)
            if (!courseId.isNullOrBlank()) put("courseId", courseId)
            if (!eventId.isNullOrBlank()) put("eventId", eventId)
            put("status", status)
            put("isHost", isHost)
            put("isModerator", isModerator)
            if (!senderId.isNullOrBlank()) put("senderId", senderId)
        }

        val idToken = fetchFirebaseIdToken()
        runCatching {
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/webrtc/call-in/respond")
                .post(bodyJson.toString().toRequestBody(JSON_MEDIA))
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .withOptionalBearer(idToken)
                .build()
            apiClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (resp.isSuccessful && json?.optBoolean("success", false) == true) {
                    Result.success(parseCallInArray(json.optJSONArray("callIns")))
                } else {
                    val err = json?.optString("error")?.ifBlank { null }
                        ?: "Could not update call-in status (${resp.code})"
                    Result.failure(IllegalStateException(err))
                }
            }
        }.getOrElse { Result.failure(it) }
    }

    suspend fun fetchPendingIncomingCallIns(): List<LiveCallInRecord> = withContext(Dispatchers.IO) {
        val idToken = fetchFirebaseIdToken() ?: return@withContext emptyList()
        runCatching {
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/webrtc/call-in/pending")
                .get()
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .withOptionalBearer(idToken)
                .build()
            apiClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val json = JSONObject(resp.body?.string().orEmpty())
                parseCallInArray(json.optJSONArray("callIns"))
                    .filter { isCallInStillRinging(it) }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Real-time incoming call-in observer combining:
     * 1) KeySafe SSE stream (`/api/webrtc/call-in/stream`) for sub-second Web ↔ Android delivery
     * 2) Initial & fallback `/api/webrtc/call-in/pending` checks
     * 3) Firestore `collectionGroup("call_ins")` fallback listener (safe if index is unavailable)
     * 4) Automatic 2-second TTL expiry pruner
     */
    fun observeIncomingCallIns(userId: String, userEmail: String?): Flow<List<LiveCallInRecord>> = callbackFlow {
        val cleanUid = userId.trim()
        if (cleanUid.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val activeById = ConcurrentHashMap<String, LiveCallInRecord>()

        fun emitActive() {
            val now = System.currentTimeMillis()
            val iter = activeById.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (!isCallInStillRinging(entry.value, now)) {
                    iter.remove()
                }
            }
            val sorted = activeById.values.sortedByDescending { it.createdAt }
            trySend(sorted)
        }

        fun applyIncomingList(records: List<LiveCallInRecord>, replace: Boolean) {
            val now = System.currentTimeMillis()
            if (replace) {
                activeById.clear()
            }
            for (rec in records) {
                if (isCallInStillRinging(rec, now)) {
                    activeById[rec.id] = rec
                } else {
                    activeById.remove(rec.id)
                }
            }
            emitActive()
        }

        fun applySingleRecord(rec: LiveCallInRecord) {
            if (isCallInStillRinging(rec)) {
                activeById[rec.id] = rec
            } else {
                activeById.remove(rec.id)
            }
            emitActive()
        }

        // 1. Initial pending check
        launch(Dispatchers.IO) {
            val initial = fetchPendingIncomingCallIns()
            if (initial.isNotEmpty()) {
                applyIncomingList(initial, replace = false)
            }
        }

        // 2. Real-time OkHttp SSE Stream with resilient auto-reconnect
        var activeSseCall: Call? = null
        val sseJob = launch(Dispatchers.IO) {
            var backoffMs = 2_000L
            while (isActive) {
                try {
                    val qs = buildString {
                        append("userId=").append(urlEncode(cleanUid))
                        if (!userEmail.isNullOrBlank()) {
                            append("&email=").append(urlEncode(userEmail.trim()))
                        }
                    }
                    val idToken = fetchFirebaseIdToken()
                    val request = Request.Builder()
                        .url("$PROD_BACKEND_URL/api/webrtc/call-in/stream?$qs")
                        .get()
                        .header("Accept", "text/event-stream")
                        .header("Cache-Control", "no-cache")
                        .withOptionalBearer(idToken)
                        .build()

                    val call = sseClient.newCall(request)
                    activeSseCall = call
                    call.execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("SSE HTTP ${response.code}")
                        }
                        backoffMs = 2_000L
                        val bodyStream = response.body?.byteStream() ?: return@use
                        BufferedReader(InputStreamReader(bodyStream, Charsets.UTF_8)).use { reader ->
                            while (isActive) {
                                val line = reader.readLine() ?: break
                                if (!line.startsWith("data:")) continue
                                val payload = line.removePrefix("data:").trim()
                                if (payload.isBlank()) continue
                                runCatching {
                                    val json = JSONObject(payload)
                                    when (json.optString("type")) {
                                        "call-in-init" -> {
                                            val list = parseCallInArray(json.optJSONArray("callIns"))
                                            applyIncomingList(list, replace = true)
                                        }
                                        "incoming-call-in", "call-in-status" -> {
                                            parseCallInJson(json.optJSONObject("callIn"))?.let { rec ->
                                                applySingleRecord(rec)
                                            }
                                        }
                                        "waiting-room-admitted" -> {
                                            val admittedRoom = json.optString("room").trim()
                                            if (admittedRoom.isNotBlank()) {
                                                _serverWaitingRoomAdmissions.tryEmit(
                                                    ServerWaitingRoomAdmittedPayload(
                                                        room = admittedRoom,
                                                        courseId = json.optString("courseId").trim().ifBlank { null },
                                                        eventId = json.optString("eventId").trim().ifBlank { null },
                                                        admittedAt = json.optLong("admittedAt", System.currentTimeMillis())
                                                    )
                                                )
                                            }
                                        }
                                        "waiting-room-ended" -> {
                                            val endedRoom = json.optString("room").trim()
                                            if (endedRoom.isNotBlank()) {
                                                _serverWaitingRoomEnded.tryEmit(
                                                    ServerWaitingRoomEndedPayload(
                                                        room = endedRoom,
                                                        courseId = json.optString("courseId").trim().ifBlank { null },
                                                        eventId = json.optString("eventId").trim().ifBlank { null },
                                                        endedAt = json.optLong("endedAt", System.currentTimeMillis())
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (isActive) {
                        Log.d(TAG, "Call-in SSE reconnect scheduled (${e.message})")
                    }
                }
                if (!isActive) break
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(20_000L)
            }
        }

        // 3. Firestore collectionGroup fallback listener (non-fatal if index not provisioned)
        var firestoreReg: ListenerRegistration? = null
        runCatching {
            firestoreReg = firestore.collectionGroup("call_ins")
                .whereEqualTo("targetUserId", cleanUid)
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null) return@addSnapshotListener
                    val now = System.currentTimeMillis()
                    for (doc in snap.documents) {
                        val rec = parseCallInMap(doc.id, doc.data) ?: continue
                        if (isCallInStillRinging(rec, now)) {
                            activeById[rec.id] = rec
                        } else {
                            activeById.remove(rec.id)
                        }
                    }
                    emitActive()
                }
        }

        // 4. Periodic expiry pruner & light pending safety poll
        val housekeepingJob = launch(Dispatchers.IO) {
            var tick = 0
            while (isActive) {
                delay(2_000L)
                if (activeById.isNotEmpty()) {
                    emitActive()
                }
                tick++
                if (tick % 10 == 0) { // Every 20s safety poll in case SSE dropped during Render sleep
                    val pending = fetchPendingIncomingCallIns()
                    if (pending.isNotEmpty()) {
                        applyIncomingList(pending, replace = false)
                    }
                }
            }
        }

        awaitClose {
            sseJob.cancel()
            housekeepingJob.cancel()
            runCatching { activeSseCall?.cancel() }
            runCatching { firestoreReg?.remove() }
        }
    }

    // =========================================================================
    // SERVER WAITING ROOM API (Exact Web `webrtcSignaling.ts` Parity)
    // =========================================================================

    private fun parseServerWaitingRoomArray(arr: JSONArray?): List<ServerWaitingRoomEntry> {
        if (arr == null) return emptyList()
        val out = ArrayList<ServerWaitingRoomEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val uid = obj.optString("userId").trim().ifBlank { obj.optString("id").trim() }
            if (uid.isBlank()) continue
            out.add(
                ServerWaitingRoomEntry(
                    userId = uid,
                    name = obj.optString("name", "Participant").trim(),
                    email = obj.optString("email").trim().ifBlank { null },
                    role = obj.optString("role", "student").trim().ifBlank { "student" },
                    status = obj.optString("status", "waiting").trim().lowercase(),
                    sessionId = obj.optString("sessionId").trim().ifBlank { null },
                    requestedAt = if (obj.has("requestedAt") && !obj.isNull("requestedAt")) obj.optLong("requestedAt") else null,
                    admittedAt = if (obj.has("admittedAt") && !obj.isNull("admittedAt")) obj.optLong("admittedAt") else null
                )
            )
        }
        return out
    }

    suspend fun fetchServerWaitingRoomStatus(
        roomName: String,
        courseId: String? = null,
        eventId: String? = null
    ): ServerWaitingRoomResult = withContext(Dispatchers.IO) {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        val qs = buildString {
            append("room=").append(urlEncode(cleanRoom))
            if (!courseId.isNullOrBlank()) append("&courseId=").append(urlEncode(courseId))
            if (!eventId.isNullOrBlank()) append("&eventId=").append(urlEncode(eventId))
        }
        val idToken = fetchFirebaseIdToken()
        runCatching {
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/webrtc/waiting-room?$qs")
                .get()
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .withOptionalBearer(idToken)
                .build()
            apiClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use ServerWaitingRoomResult()
                val json = JSONObject(resp.body?.string().orEmpty())
                val waiting = parseServerWaitingRoomArray(json.optJSONArray("waiting"))
                val all = parseServerWaitingRoomArray(json.optJSONArray("all")).ifEmpty { waiting }
                val rawStatus = json.optString("roomStatus").trim().lowercase()
                val roomStatus = rawStatus.takeIf { it == "active" || it == "ended" || it == "waiting" }
                val callInSession = if (json.has("callInSession") && !json.isNull("callInSession")) {
                    json.optBoolean("callInSession", roomStatus == "active")
                } else {
                    roomStatus == "active"
                }
                ServerWaitingRoomResult(
                    waiting = waiting,
                    all = all,
                    roomStatus = roomStatus,
                    callInSession = callInSession
                )
            }
        }.getOrDefault(ServerWaitingRoomResult())
    }

    suspend fun fetchServerWaitingRoom(
        roomName: String,
        courseId: String? = null,
        eventId: String? = null
    ): List<ServerWaitingRoomEntry> {
        return fetchServerWaitingRoomStatus(roomName, courseId, eventId).all
    }

    /**
     * Exact Web `subscribeCloudRoomStatus` parity (`src/lib/liveSessionCloudSync.ts`):
     * observes `webrtc_rooms/{safeRoomDocKey}.status` in real time so floating waiting-room
     * admission popups dismiss immediately when the host ends the call.
     */
    fun observeCloudRoomStatus(
        roomName: String,
        courseId: String? = null,
        eventId: String? = null
    ): Flow<String?> = callbackFlow {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        if (cleanRoom.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val roomKey = safeRoomDocKey(cleanRoom, courseId, eventId)
        var reg: ListenerRegistration? = null
        runCatching {
            reg = firestore.collection("webrtc_rooms")
                .document(roomKey)
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
                    val status = (snap.getString("status") ?: "").trim().lowercase().ifBlank { null }
                    trySend(status)
                }
        }
        awaitClose {
            runCatching { reg?.remove() }
        }
    }

    suspend fun requestServerWaitingRoom(
        roomName: String,
        userId: String,
        name: String,
        email: String? = null,
        role: String = "student",
        courseId: String? = null,
        eventId: String? = null,
        sessionId: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        val body = JSONObject().apply {
            put("room", cleanRoom)
            if (!courseId.isNullOrBlank()) put("courseId", courseId)
            if (!eventId.isNullOrBlank()) put("eventId", eventId)
            put("userId", userId)
            put("name", name.ifBlank { "Participant" })
            if (!email.isNullOrBlank()) put("email", email)
            put("role", role.ifBlank { "student" })
            if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
        }
        val idToken = fetchFirebaseIdToken()
        runCatching {
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/webrtc/waiting-room/request")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .withOptionalBearer(idToken)
                .build()
            apiClient.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun admitServerWaitingRoom(
        roomName: String,
        courseId: String? = null,
        eventId: String? = null,
        targetUserId: String? = null,
        all: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        val body = JSONObject().apply {
            put("room", cleanRoom)
            if (!courseId.isNullOrBlank()) put("courseId", courseId)
            if (!eventId.isNullOrBlank()) put("eventId", eventId)
            if (!targetUserId.isNullOrBlank()) put("userId", targetUserId)
            put("all", all)
        }
        val idToken = fetchFirebaseIdToken()
        runCatching {
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/webrtc/waiting-room/admit")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .withOptionalBearer(idToken)
                .build()
            apiClient.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun rejectServerWaitingRoom(
        roomName: String,
        targetUserId: String,
        courseId: String? = null,
        eventId: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId ?: eventId)
        val body = JSONObject().apply {
            put("room", cleanRoom)
            if (!courseId.isNullOrBlank()) put("courseId", courseId)
            if (!eventId.isNullOrBlank()) put("eventId", eventId)
            put("userId", targetUserId)
        }
        val idToken = fetchFirebaseIdToken()
        runCatching {
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/webrtc/waiting-room/reject")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .withOptionalBearer(idToken)
                .build()
            apiClient.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }
}
