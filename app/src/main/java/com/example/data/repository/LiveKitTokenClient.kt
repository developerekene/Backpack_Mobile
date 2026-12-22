package com.example.data.repository

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class LiveKitTokenResponse(
    val token: String,
    val wsUrl: String,
    val canonicalRoomName: String? = null
)

/**
 * Connects directly to Backpack's production KeySafe LiveKit gateway
 * (https://keysafe-ntia.onrender.com/api/livekit/token) with Render cold-start retry,
 * matching the web client so mobile and web users share the exact same LiveKit rooms.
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
        val payload = JSONObject().apply {
            put("room", roomName)
            put("roomName", roomName)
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
        runCatching {
            val payload = JSONObject().apply {
                put("room", roomName)
                put("roomName", roomName)
                if (!courseId.isNullOrBlank()) put("courseId", courseId)
            }.toString()
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/livekit/end-room")
                .post(payload.toRequestBody(JSON_MEDIA))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().close()
        }
    }

    suspend fun fetchBreakoutState(
        roomName: String,
        courseId: String? = null,
        eventId: String? = null
    ): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val params = buildString {
                append("room=").append(java.net.URLEncoder.encode(roomName, "UTF-8"))
                if (!courseId.isNullOrBlank()) {
                    append("&courseId=").append(java.net.URLEncoder.encode(courseId, "UTF-8"))
                }
                if (!eventId.isNullOrBlank()) {
                    append("&eventId=").append(java.net.URLEncoder.encode(eventId, "UTF-8"))
                }
            }
            val request = Request.Builder()
                .url("$PROD_BACKEND_URL/api/breakout/state?$params")
                .get()
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                val json = JSONObject(body)
                if (json.optBoolean("success", false)) json.optJSONObject("breakout") else null
            }
        }.getOrNull()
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
        eventId: String? = null
    ): Result<LiveKitTokenResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("room", mainRoomName)
                put("targetRoomId", targetRoomId)
                put("identity", participantIdentity)
                put("displayName", participantName)
                put("participantName", participantName)
                put("userId", userId)
                put("rawUserId", userId)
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
        eventId: String? = null
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("room", mainRoomName)
                put("identity", participantIdentity)
                put("displayName", participantName)
                put("userId", userId)
                put("rawUserId", userId)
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
                .build()
            client.newCall(request).execute().close()
        }
    }
}
