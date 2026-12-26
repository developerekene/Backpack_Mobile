package com.example.data.repository

import android.util.Log
import com.example.data.model.LiveClassHelpers
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class LiveKitTokenResponse(
    val token: String,
    val wsUrl: String,
    val canonicalRoomName: String? = null
)

data class BreakoutCallerPayload(
    val room: String,
    val courseId: String? = null,
    val eventId: String? = null,
    val role: String,
    val isHost: Boolean,
    val isGuestSpeaker: Boolean = false,
    val identity: String,
    val userId: String,
    val email: String? = null,
    val displayName: String,
    val participantKey: String? = null
)

data class BreakoutParticipantPayload(
    val participantKey: String,
    val identity: String,
    val userId: String? = null,
    val email: String? = null,
    val displayName: String,
    val isHost: Boolean = false,
    val isModerator: Boolean = false
)

data class BreakoutLateJoinResult(
    val action: String, // "stay_in_main" | "route"
    val roomId: String? = null,
    val roomName: String? = null,
    val livekitRoomName: String? = null,
    val autoMove: Boolean = false
)

/**
 * Connects directly to Backpack's production KeySafe LiveKit & Breakout gateway
 * (https://keysafe-ntia.onrender.com) with Firebase ID token authentication and
 * Render cold-start retry, matching the Web v0.3.0 client 1:1.
 */
object LiveKitTokenClient {

    private const val TAG = "LiveKitTokenClient"
    private const val PROD_BACKEND_URL = "https://keysafe-ntia.onrender.com"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private suspend fun fetchFirebaseIdToken(): String? {
        return runCatching {
            val user = Firebase.auth.currentUser ?: return null
            user.getIdToken(false).await()?.token?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun Request.Builder.withOptionalBearer(idToken: String?): Request.Builder {
        if (!idToken.isNullOrBlank()) {
            header("Authorization", "Bearer $idToken")
        }
        return this
    }

    private fun JSONObject.putCallerFields(caller: BreakoutCallerPayload): JSONObject {
        val normRoom = LiveClassHelpers.normalizeLiveRoomName(caller.room, caller.courseId)
        put("room", normRoom)
        if (!caller.courseId.isNullOrBlank()) put("courseId", caller.courseId)
        if (!caller.eventId.isNullOrBlank()) put("eventId", caller.eventId)
        put("role", caller.role)
        put("isHost", caller.isHost)
        if (caller.isGuestSpeaker) put("isGuestSpeaker", true)
        put("identity", caller.identity)
        if (caller.userId.isNotBlank()) {
            put("userId", caller.userId)
            put("rawUserId", caller.userId)
        }
        if (!caller.email.isNullOrBlank()) put("email", caller.email.trim().lowercase())
        put("displayName", caller.displayName)
        if (!caller.participantKey.isNullOrBlank()) put("participantKey", caller.participantKey)
        return this
    }

    private suspend fun postBreakoutAction(
        endpoint: String,
        payload: JSONObject,
        defaultError: String
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val idToken = fetchFirebaseIdToken()
        var lastErr = defaultError
        for (attempt in 0..1) {
            try {
                val request = Request.Builder()
                    .url("$PROD_BACKEND_URL$endpoint")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .withOptionalBearer(idToken)
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (response.code in listOf(502, 503, 504) && attempt == 0) {
                        delay(2500)
                        return@use
                    }
                    val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                    if (!response.isSuccessful || json?.optBoolean("success", false) != true) {
                        val err = json?.optString("error")?.trim()?.ifBlank { null }
                            ?: json?.optString("detail")?.trim()?.ifBlank { null }
                            ?: "$defaultError (${response.code})"
                        return@withContext Result.failure(IllegalStateException(err))
                    }
                    return@withContext Result.success(json)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Breakout $endpoint attempt $attempt failed", e)
                lastErr = e.message ?: defaultError
                if (attempt == 0) delay(1500)
            }
        }
        Result.failure(IllegalStateException(lastErr))
    }

    suspend fun fetchToken(
        roomName: String,
        participantIdentity: String,
        participantName: String,
        userId: String,
        role: String,
        isHost: Boolean,
        courseId: String? = null,
        eventId: String? = null
    ): Result<LiveKitTokenResponse> = withContext(Dispatchers.IO) {
        val idToken = fetchFirebaseIdToken()
        val normRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId)
        val payload = JSONObject().apply {
            put("room", normRoom)
            put("roomName", normRoom)
            put("identity", participantIdentity)
            put("participantName", participantName)
            put("name", participantName)
            put("userId", userId)
            put("rawUserId", userId)
            put("role", role)
            put("isHost", isHost)
            put("canPublish", true)
            put("canPublishData", true)
            put("canSubscribe", true)
            if (!courseId.isNullOrBlank()) put("courseId", courseId)
            if (!eventId.isNullOrBlank()) put("eventId", eventId)
        }.toString()

        var lastError = "Unable to connect to live call server."
        for (attempt in 0..1) {
            try {
                val request = Request.Builder()
                    .url("$PROD_BACKEND_URL/api/livekit/token")
                    .post(payload.toRequestBody(JSON_MEDIA))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .withOptionalBearer(idToken)
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (response.code in listOf(502, 503, 504) && attempt == 0) {
                        Log.w(TAG, "Backend waking up (${response.code}), retrying in 3s...")
                        delay(3000)
                        return@use
                    }

                    val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                    if (!response.isSuccessful) {
                        val status = json?.optString("status").orEmpty()
                        val rawErrMsg = json?.optString("error").orEmpty()
                            .ifBlank { json?.optString("detail").orEmpty() }
                        val errMsg = rawErrMsg.replace(Regex("livekit", RegexOption.IGNORE_CASE), "live session")
                        val friendly = when {
                            status == "INACTIVE_STUDENT_REJECTED" || errMsg.contains("Students cannot start", ignoreCase = true) ->
                                "Only the host can start this live event. Please wait until the host starts the session."
                            status == "ENDED" || errMsg.contains("ended", ignoreCase = true) ->
                                "This live event has been ended by the host."
                            errMsg.isNotBlank() -> errMsg
                            else -> "Live event server returned HTTP ${response.code}."
                        }
                        return@withContext Result.failure(IllegalStateException(friendly))
                    }

                    val token = json?.optString("token").orEmpty()
                    val wsUrl = json?.optString("livekitUrl").orEmpty()
                        .ifBlank { json?.optString("wsUrl").orEmpty() }
                    val canonical = json?.optString("roomName")?.ifBlank { null }

                    if (token.isBlank() || wsUrl.isBlank()) {
                        return@withContext Result.failure(
                            IllegalStateException("Live call token or server URL was missing from response.")
                        )
                    }
                    return@withContext Result.success(
                        LiveKitTokenResponse(token = token, wsUrl = wsUrl, canonicalRoomName = canonical)
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "LiveKit token attempt $attempt failed", e)
                lastError = e.message ?: "Network error connecting to live call server."
                if (attempt == 0) {
                    delay(2000)
                }
            }
        }
        Result.failure(IllegalStateException(lastError))
    }

    suspend fun endRoomOnServer(roomName: String, courseId: String? = null) = withContext(Dispatchers.IO) {
        val idToken = fetchFirebaseIdToken()
        runCatching {
            val normRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId)
            val payload = JSONObject().apply {
                put("room", normRoom)
                put("roomName", normRoom)
                if (!courseId.isNullOrBlank()) put("courseId", courseId)
            }.toString()
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/livekit/end-room")
                .post(payload.toRequestBody(JSON_MEDIA))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .withOptionalBearer(idToken)
                .build()
            client.newCall(request).execute().close()
        }
    }

    suspend fun fetchBreakoutState(
        roomName: String,
        courseId: String? = null,
        eventId: String? = null
    ): JSONObject? = withContext(Dispatchers.IO) {
        val idToken = fetchFirebaseIdToken()
        runCatching {
            val normRoom = LiveClassHelpers.normalizeLiveRoomName(roomName, courseId)
            val params = buildString {
                append("room=").append(URLEncoder.encode(normRoom, "UTF-8"))
                if (!courseId.isNullOrBlank()) {
                    append("&courseId=").append(URLEncoder.encode(courseId, "UTF-8"))
                }
                if (!eventId.isNullOrBlank()) {
                    append("&eventId=").append(URLEncoder.encode(eventId, "UTF-8"))
                }
            }
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/breakout/state?$params")
                .get()
                .header("Accept", "application/json")
                .withOptionalBearer(idToken)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                val json = JSONObject(body)
                if (json.optBoolean("success", false)) json.optJSONObject("breakout") else null
            }
        }.getOrNull()
    }

    suspend fun startBreakoutRound(
        caller: BreakoutCallerPayload,
        roomCount: Int,
        mode: String, // "auto_shuffle" | "manual" | "self_select" | "pre_assigned"
        autoMove: Boolean,
        durationMinutes: Int?,
        roomNames: Map<String, String>,
        manualAssignments: Map<String, String>,
        participants: List<BreakoutParticipantPayload>
    ): Result<JSONObject> {
        val namesJson = JSONObject()
        roomNames.forEach { (k, v) ->
            if (v.trim().isNotBlank()) namesJson.put(k, v.trim())
        }
        val manualJson = JSONObject()
        manualAssignments.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) manualJson.put(k, v)
        }
        val participantsArr = JSONArray()
        participants.forEach { p ->
            participantsArr.put(
                JSONObject().apply {
                    put("participantKey", p.participantKey)
                    put("identity", p.identity)
                    if (!p.userId.isNullOrBlank()) put("userId", p.userId)
                    if (!p.email.isNullOrBlank()) put("email", p.email)
                    put("displayName", p.displayName)
                    put("isHost", p.isHost)
                    put("isModerator", p.isModerator)
                }
            )
        }

        val payload = JSONObject()
            .putCallerFields(caller)
            .apply {
                put("roomCount", roomCount.coerceIn(1, 20))
                put("mode", mode)
                put("autoMove", autoMove)
                if (durationMinutes != null && durationMinutes > 0) {
                    put("durationMinutes", durationMinutes)
                    put("durationSeconds", durationMinutes * 60)
                } else {
                    put("durationMinutes", JSONObject.NULL)
                }
                put("roomNames", namesJson)
                put("manualAssignments", manualJson)
                put("participants", participantsArr)
            }

        return postBreakoutAction(
            endpoint = "/api/breakout/start",
            payload = payload,
            defaultError = "Could not start breakout rooms."
        ).mapCatching { json ->
            json.optJSONObject("breakout")
                ?: throw IllegalStateException("Server did not return updated breakout state.")
        }
    }

    suspend fun assignBreakoutParticipant(
        caller: BreakoutCallerPayload,
        targetParticipantKey: String,
        targetIdentity: String?,
        targetUserId: String?,
        targetEmail: String?,
        targetDisplayName: String?,
        targetRoomId: String
    ): Result<JSONObject> {
        val payload = JSONObject()
            .putCallerFields(caller)
            .apply {
                put("targetParticipantKey", targetParticipantKey)
                if (!targetIdentity.isNullOrBlank()) put("targetIdentity", targetIdentity)
                if (!targetUserId.isNullOrBlank()) put("targetUserId", targetUserId)
                if (!targetEmail.isNullOrBlank()) put("targetEmail", targetEmail)
                if (!targetDisplayName.isNullOrBlank()) put("targetDisplayName", targetDisplayName)
                put("targetRoomId", targetRoomId)
            }

        return postBreakoutAction(
            endpoint = "/api/breakout/assign",
            payload = payload,
            defaultError = "Could not assign participant to breakout room."
        ).mapCatching { json ->
            json.optJSONObject("breakout")
                ?: throw IllegalStateException("Server did not return updated breakout state.")
        }
    }

    suspend fun updateBreakoutManager(
        caller: BreakoutCallerPayload,
        action: String, // "grant" | "revoke"
        persistence: String = "persistent", // "persistent" | "single_round"
        targetParticipantKey: String,
        targetIdentity: String?,
        targetUserId: String?,
        targetEmail: String?,
        targetDisplayName: String?
    ): Result<JSONObject> {
        val payload = JSONObject()
            .putCallerFields(caller)
            .apply {
                put("action", action)
                put("persistence", persistence)
                put("targetParticipantKey", targetParticipantKey)
                if (!targetIdentity.isNullOrBlank()) put("targetIdentity", targetIdentity)
                if (!targetUserId.isNullOrBlank()) put("targetUserId", targetUserId)
                if (!targetEmail.isNullOrBlank()) put("targetEmail", targetEmail)
                if (!targetDisplayName.isNullOrBlank()) put("targetDisplayName", targetDisplayName)
            }

        return postBreakoutAction(
            endpoint = "/api/breakout/managers",
            payload = payload,
            defaultError = "Could not update breakout manager."
        ).mapCatching { json ->
            json.optJSONObject("breakout")
                ?: throw IllegalStateException("Server did not return updated breakout state.")
        }
    }

    suspend fun sendBreakoutBroadcast(
        caller: BreakoutCallerPayload,
        message: String
    ): Result<JSONObject> {
        val payload = JSONObject()
            .putCallerFields(caller)
            .apply {
                put("senderName", caller.displayName)
                put("message", message.trim())
            }

        return postBreakoutAction(
            endpoint = "/api/breakout/broadcast",
            payload = payload,
            defaultError = "Could not send broadcast message."
        ).mapCatching { json ->
            json.optJSONObject("breakout")
                ?: throw IllegalStateException("Server did not return updated breakout state.")
        }
    }

    suspend fun closeBreakoutRooms(
        caller: BreakoutCallerPayload
    ): Result<JSONObject> {
        val payload = JSONObject().putCallerFields(caller)
        return postBreakoutAction(
            endpoint = "/api/breakout/close",
            payload = payload,
            defaultError = "Could not close breakout rooms."
        ).mapCatching { json ->
            json.optJSONObject("breakout")
                ?: throw IllegalStateException("Server did not return updated breakout state.")
        }
    }

    suspend fun checkBreakoutLateJoin(
        caller: BreakoutCallerPayload
    ): BreakoutLateJoinResult? = withContext(Dispatchers.IO) {
        val payload = JSONObject().putCallerFields(caller)
        postBreakoutAction(
            endpoint = "/api/breakout/late-join",
            payload = payload,
            defaultError = "Late join check failed."
        ).getOrNull()?.let { json ->
            val roomObj = json.optJSONObject("room")
            BreakoutLateJoinResult(
                action = json.optString("action", "stay_in_main"),
                roomId = json.optString("roomId").ifBlank { roomObj?.optString("id").orEmpty() }.ifBlank { null },
                roomName = roomObj?.optString("name")?.ifBlank { null },
                livekitRoomName = roomObj?.optString("livekitRoomName")?.ifBlank { null },
                autoMove = json.optBoolean("autoMove", false)
            )
        }
    }

    suspend fun requestBreakoutRoomToken(
        mainRoomName: String,
        targetRoomId: String,
        participantIdentity: String,
        participantName: String,
        userId: String,
        role: String,
        isHost: Boolean,
        courseId: String? = null,
        eventId: String? = null,
        email: String? = null,
        participantKey: String? = null
    ): Result<LiveKitTokenResponse> = withContext(Dispatchers.IO) {
        val idToken = fetchFirebaseIdToken()
        runCatching {
            val normRoom = LiveClassHelpers.normalizeLiveRoomName(mainRoomName, courseId)
            val payload = JSONObject().apply {
                put("room", normRoom)
                put("targetRoomId", targetRoomId)
                put("identity", participantIdentity)
                put("displayName", participantName)
                put("participantName", participantName)
                put("userId", userId)
                put("rawUserId", userId)
                if (!email.isNullOrBlank()) put("email", email.trim().lowercase())
                if (!participantKey.isNullOrBlank()) put("participantKey", participantKey)
                put("role", role)
                put("isHost", isHost)
                if (!courseId.isNullOrBlank()) put("courseId", courseId)
                if (!eventId.isNullOrBlank()) put("eventId", eventId)
            }.toString()
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/breakout/token")
                .post(payload.toRequestBody(JSON_MEDIA))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .withOptionalBearer(idToken)
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull()
                if (!response.isSuccessful || json?.optBoolean("success", false) != true) {
                    val err = json?.optString("error").orEmpty().ifBlank { "Unable to join breakout room." }
                    throw IllegalStateException(err)
                }
                val token = json.optString("token").orEmpty()
                val wsUrl = json.optString("livekitUrl").orEmpty().ifBlank { json.optString("wsUrl").orEmpty() }
                val lkRoomName = json.optString("livekitRoomName").ifBlank { null }
                if (token.isBlank() || wsUrl.isBlank()) {
                    throw IllegalStateException("Breakout room credentials were missing.")
                }
                LiveKitTokenResponse(token = token, wsUrl = wsUrl, canonicalRoomName = lkRoomName)
            }
        }
    }

    suspend fun notifyLeaveBreakoutRoom(
        mainRoomName: String,
        participantIdentity: String,
        participantName: String,
        userId: String,
        role: String,
        isHost: Boolean,
        courseId: String? = null,
        eventId: String? = null,
        email: String? = null,
        participantKey: String? = null
    ) = withContext(Dispatchers.IO) {
        val idToken = fetchFirebaseIdToken()
        runCatching {
            val normRoom = LiveClassHelpers.normalizeLiveRoomName(mainRoomName, courseId)
            val payload = JSONObject().apply {
                put("room", normRoom)
                put("identity", participantIdentity)
                put("displayName", participantName)
                put("userId", userId)
                put("rawUserId", userId)
                if (!email.isNullOrBlank()) put("email", email.trim().lowercase())
                if (!participantKey.isNullOrBlank()) put("participantKey", participantKey)
                put("role", role)
                put("isHost", isHost)
                if (!courseId.isNullOrBlank()) put("courseId", courseId)
                if (!eventId.isNullOrBlank()) put("eventId", eventId)
            }.toString()
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/breakout/leave-room")
                .post(payload.toRequestBody(JSON_MEDIA))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .withOptionalBearer(idToken)
                .build()
            client.newCall(request).execute().close()
        }
    }
}
