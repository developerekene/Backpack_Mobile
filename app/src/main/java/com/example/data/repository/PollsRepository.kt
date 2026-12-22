package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.PlatformPoll
import com.example.data.model.PollHelpers
import com.example.data.model.PollOption
import com.example.data.model.PollVoteRecord
import com.example.data.model.UserProfile
import com.example.util.FirebaseInitHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Real-time Firestore repository for Backpack Polls, matching Web `PollContext.tsx` exact paths:
 * - `backpack/platform_polls/polls/{pollId}`
 * - `backpack/platform_polls/polls/{pollId}/votes/{voterId}`
 */
class PollsRepository(context: Context) {

    private val appContext = context.applicationContext ?: context

    private val db: FirebaseFirestore by lazy {
        FirebaseInitHelper.ensureInitialized(appContext)
        val dbId = runCatching {
            appContext.getString(R.string.firestore_database_id).trim()
        }.getOrDefault("(default)")
        if (dbId.isBlank() || dbId == "(default)") {
            FirebaseFirestore.getInstance()
        } else {
            FirebaseFirestore.getInstance(dbId)
        }
    }

    private val auth: FirebaseAuth by lazy {
        FirebaseInitHelper.ensureInitialized(appContext)
        Firebase.auth
    }

    private fun pollsCollection() = db
        .collection("backpack")
        .document("platform_polls")
        .collection("polls")

    private fun pollDoc(pollId: String) = pollsCollection().document(pollId)

    private fun voteDoc(pollId: String, voterId: String) =
        pollDoc(pollId).collection("votes").document(voterId)

    private fun currentIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun currentUid(): String = runCatching { auth.currentUser?.uid }.getOrNull().orEmpty()

    fun observePolls(): Flow<List<PlatformPoll>> = flow {
        pollsCollection().snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val raw = doc.data ?: return@mapNotNull null
                    val parsed = parsePoll(raw, doc.id)
                    val lowerId = parsed.id.lowercase()
                    val isDummyOrInvalid = parsed.question.isBlank() ||
                        parsed.options.isEmpty() ||
                        parsed.authorId.isBlank() ||
                        lowerId.startsWith("dummy_") ||
                        lowerId.startsWith("demo_") ||
                        lowerId.startsWith("sample_") ||
                        lowerId.startsWith("mock_")
                    if (isDummyOrInvalid) null else parsed
                }.sortedByDescending { it.createdAt }
            }
            .flowOn(Dispatchers.Default)
            .catch { err ->
                Log.e("PollsRepository", "Error observing polls", err)
                emit(emptyList())
            }
            .collect { emit(it) }
    }

    suspend fun fetchUserVotesForPolls(
        pollIds: List<String>,
        voterId: String
    ): Map<String, PollVoteRecord> {
        if (voterId.isBlank() || pollIds.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, PollVoteRecord>()
        for (pid in pollIds.take(40)) {
            runCatching {
                val snap = voteDoc(pid, voterId).get().await()
                if (snap.exists()) {
                    val data = snap.data ?: return@runCatching
                    val optIds = (data["optionIds"] as? List<*>)
                        ?.mapNotNull { it?.toString()?.ifBlank { null } }
                        ?: emptyList()
                    result[pid] = PollVoteRecord(
                        id = (data["id"] as? String).orEmpty().ifBlank { voterId },
                        pollId = (data["pollId"] as? String).orEmpty().ifBlank { pid },
                        voterId = (data["voterId"] as? String).orEmpty().ifBlank { voterId },
                        voterName = data["voterName"] as? String,
                        voterRole = data["voterRole"] as? String,
                        optionIds = optIds,
                        ratingValue = (data["ratingValue"] as? Number)?.toInt(),
                        createdAt = (data["createdAt"] as? String).orEmpty(),
                        updatedAt = data["updatedAt"] as? String
                    )
                }
            }
        }
        return result
    }

    suspend fun fetchAllVotesForPoll(pollId: String): List<PollVoteRecord> {
        if (pollId.isBlank()) return emptyList()
        return runCatching {
            val snap = pollDoc(pollId).collection("votes").get().await()
            snap.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val optIds = (data["optionIds"] as? List<*>)
                    ?.mapNotNull { it?.toString()?.ifBlank { null } }
                    ?: emptyList()
                val vId = (data["voterId"] as? String).orEmpty().ifBlank { doc.id }
                PollVoteRecord(
                    id = (data["id"] as? String).orEmpty().ifBlank { doc.id },
                    pollId = (data["pollId"] as? String).orEmpty().ifBlank { pollId },
                    voterId = vId,
                    voterName = (data["voterName"] as? String)?.trim()?.ifBlank { null },
                    voterRole = (data["voterRole"] as? String)?.trim()?.ifBlank { null },
                    optionIds = optIds,
                    ratingValue = (data["ratingValue"] as? Number)?.toInt(),
                    createdAt = (data["createdAt"] as? String).orEmpty(),
                    updatedAt = data["updatedAt"] as? String
                )
            }.sortedByDescending { it.updatedAt ?: it.createdAt }
        }.getOrDefault(emptyList())
    }

    suspend fun castVote(
        poll: PlatformPoll,
        selectedOptionIds: List<String>,
        profile: UserProfile?,
        ratingValue: Int? = null
    ): Result<PollVoteRecord> {
        val uid = currentUid().ifBlank { profile?.userId.orEmpty() }
        if (uid.isBlank()) {
            return Result.failure(IllegalStateException("Please sign in to vote on this poll."))
        }
        if (PollHelpers.isPollClosed(poll)) {
            return Result.failure(IllegalStateException("This poll is closed."))
        }
        val validIds = poll.options.map { it.id }.toSet()
        val deduped = selectedOptionIds.filter { it in validIds }.distinct()
        if (deduped.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please select at least one option."))
        }
        if (poll.format != "multiple_choice" && deduped.size > 1) {
            return Result.failure(IllegalArgumentException("Only one choice is allowed for this poll."))
        }
        val maxSel = poll.maxSelections
        if (poll.format == "multiple_choice" && maxSel != null && maxSel > 0 && deduped.size > maxSel) {
            return Result.failure(IllegalArgumentException("You can select up to $maxSel options."))
        }

        val now = currentIso()
        val resolvedVoterName = profile?.name?.trim()?.ifBlank { null }
            ?: profile?.displayName?.trim()?.ifBlank { null }
            ?: runCatching { auth.currentUser?.displayName?.trim()?.ifBlank { null } }.getOrNull()
            ?: runCatching { auth.currentUser?.email?.substringBefore("@")?.trim()?.ifBlank { null } }.getOrNull()
            ?: "Backpack Member"
        val resolvedVoterRole = profile?.userRole?.technicalRole ?: "student"
        val voterName = resolvedVoterName
        val voterRole = resolvedVoterRole

        return try {
            var committedRecord = PollVoteRecord(
                id = uid,
                pollId = poll.id,
                voterId = uid,
                voterName = voterName,
                voterRole = voterRole,
                optionIds = deduped,
                ratingValue = ratingValue,
                createdAt = now,
                updatedAt = now
            )

            val pRef = pollDoc(poll.id)
            val vRef = voteDoc(poll.id, uid)

            db.runTransaction { tx ->
                val pollSnap = tx.get(pRef)
                val voteSnap = tx.get(vRef)
                val serverPoll = pollSnap.data?.let { parsePoll(it, poll.id) } ?: poll
                if (PollHelpers.isPollClosed(serverPoll)) {
                    throw IllegalStateException("POLL_CLOSED")
                }
                val prevOptionIds = if (voteSnap.exists()) {
                    (voteSnap.get("optionIds") as? List<*>)
                        ?.mapNotNull { it?.toString()?.ifBlank { null } }
                        ?: emptyList()
                } else {
                    emptyList()
                }
                val hadPrevVote = voteSnap.exists()
                if (hadPrevVote && !serverPoll.allowVoteChange) {
                    throw IllegalStateException("VOTE_LOCKED")
                }

                val prevSet = prevOptionIds.toSet()
                val nextSet = deduped.toSet()
                val updatedOptions = serverPoll.options.map { opt ->
                    var delta = 0
                    if (opt.id in prevSet && opt.id !in nextSet) delta -= 1
                    if (opt.id !in prevSet && opt.id in nextSet) delta += 1
                    opt.copy(voteCount = (opt.voteCount + delta).coerceAtLeast(0))
                }
                val totalSelections = updatedOptions.sumOf { it.voteCount }
                val totalVotes = (serverPoll.totalVotes + if (hadPrevVote) 0 else 1).coerceAtLeast(0)

                val updatedPoll = serverPoll.copy(
                    options = updatedOptions,
                    totalVotes = totalVotes,
                    totalSelections = totalSelections,
                    updatedAt = now
                )
                val prevCreatedAt = (voteSnap.get("createdAt") as? String)?.ifBlank { null } ?: now
                committedRecord = committedRecord.copy(createdAt = prevCreatedAt)

                tx.set(pRef, pollToMap(updatedPoll))
                tx.set(vRef, voteRecordToMap(committedRecord))
                null
            }.await()

            Result.success(committedRecord)
        } catch (e: Exception) {
            val msg = when {
                e.message?.contains("POLL_CLOSED") == true -> "This poll is closed."
                e.message?.contains("VOTE_LOCKED") == true ->
                    "You have already voted and vote changes are disabled for this poll."
                else -> e.message ?: "Unable to submit your vote right now."
            }
            Log.e("PollsRepository", "castVote failed", e)
            Result.failure(IllegalStateException(msg))
        }
    }

    suspend fun createPoll(
        draft: PlatformPoll,
        profile: UserProfile
    ): Result<PlatformPoll> = try {
        val uid = currentUid().ifBlank { profile.userId }
        if (uid.isBlank()) {
            Result.failure(IllegalStateException("Please sign in to create a poll."))
        } else {
            val now = currentIso()
            val id = "poll_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val resolvedAuthorName = profile.name.trim().ifBlank {
                profile.displayName.trim().ifBlank {
                    runCatching { auth.currentUser?.displayName?.trim()?.ifBlank { null } }.getOrNull()
                        ?: profile.email.substringBefore("@").ifBlank { "Backpack Member" }
                }
            }
            val poll = draft.copy(
                id = id,
                authorId = uid,
                authorName = resolvedAuthorName,
                authorRole = profile.userRole.technicalRole,
                totalVotes = 0,
                totalSelections = 0,
                sharesCount = 0,
                approvalStatus = "approved",
                submittedAt = now,
                approvedAt = now,
                createdAt = now,
                updatedAt = now
            )
            pollDoc(id).set(pollToMap(poll)).await()
            Result.success(poll)
        }
    } catch (e: Exception) {
        Log.e("PollsRepository", "createPoll failed", e)
        Result.failure(e)
    }

    suspend fun toggleClosePoll(pollId: String, closed: Boolean): Result<Unit> = try {
        pollDoc(pollId).set(
            mapOf("isClosed" to closed, "updatedAt" to currentIso()),
            SetOptions.merge()
        ).await()
        Result.success(Unit)
    } catch (e: Exception) {
        Log.e("PollsRepository", "toggleClosePoll failed", e)
        Result.failure(e)
    }

    suspend fun attachPollToLiveRoom(pollId: String, roomName: String): Result<Unit> = try {
        pollDoc(pollId).set(
            mapOf("liveRoomName" to roomName, "updatedAt" to currentIso()),
            SetOptions.merge()
        ).await()
        Result.success(Unit)
    } catch (e: Exception) {
        Log.e("PollsRepository", "attachPollToLiveRoom failed", e)
        Result.failure(e)
    }

    suspend fun deletePoll(pollId: String): Result<Unit> = try {
        val votesSnap = pollDoc(pollId).collection("votes").get().await()
        votesSnap.documents.forEach { doc ->
            runCatching { doc.reference.delete().await() }
        }
        pollDoc(pollId).delete().await()
        Result.success(Unit)
    } catch (e: Exception) {
        Log.e("PollsRepository", "deletePoll failed", e)
        Result.failure(e)
    }

    suspend fun recordShare(pollId: String): Result<Unit> = try {
        pollDoc(pollId).set(
            mapOf("sharesCount" to FieldValue.increment(1)),
            SetOptions.merge()
        ).await()
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun parsePoll(raw: Map<String, Any?>, docId: String): PlatformPoll {
        fun str(key: String) = (raw[key] as? String)?.trim().orEmpty()
        fun strOrNull(key: String) = (raw[key] as? String)?.trim()?.ifBlank { null }

        val id = str("id").ifBlank { docId }
        val visibility = strOrNull("visibility") ?: "public"
        val rawStatus = str("approvalStatus")
        val approvalStatus = when (rawStatus) {
            "approved", "rejected", "pending" -> rawStatus
            else -> if (visibility == "public") "pending" else "approved"
        }

        val options = (raw["options"] as? List<*>)?.mapIndexedNotNull { idx, item ->
            val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
            val label = (m["label"] as? String)?.trim().orEmpty()
            if (label.isBlank()) return@mapIndexedNotNull null
            PollOption(
                id = (m["id"] as? String)?.ifBlank { null } ?: "opt_${idx + 1}",
                label = label,
                imageUrl = (m["imageUrl"] as? String)?.ifBlank { null },
                voteCount = (m["voteCount"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
            )
        } ?: emptyList()

        val tags = (raw["tags"] as? List<*>)?.mapNotNull { it?.toString()?.trim()?.ifBlank { null } } ?: emptyList()

        return PlatformPoll(
            id = id,
            postKind = strOrNull("postKind") ?: "personal",
            question = str("question"),
            description = strOrNull("description"),
            format = strOrNull("format") ?: "single_choice",
            options = options,
            maxSelections = (raw["maxSelections"] as? Number)?.toInt(),
            category = strOrNull("category") ?: "General",
            tags = tags,
            authorId = str("authorId"),
            authorName = str("authorName").ifBlank { "Backpack Member" },
            authorRole = strOrNull("authorRole") ?: "student",
            orgId = strOrNull("orgId"),
            orgName = strOrNull("orgName"),
            courseId = strOrNull("courseId"),
            courseTitle = strOrNull("courseTitle"),
            channelId = strOrNull("channelId"),
            eventId = strOrNull("eventId"),
            eventTitle = strOrNull("eventTitle"),
            liveRoomName = strOrNull("liveRoomName"),
            visibility = visibility,
            resultVisibility = strOrNull("resultVisibility") ?: "always",
            requireSignIn = (raw["requireSignIn"] as? Boolean) ?: false,
            isAnonymous = (raw["isAnonymous"] as? Boolean) ?: true,
            allowVoteChange = (raw["allowVoteChange"] as? Boolean) ?: true,
            closesAt = strOrNull("closesAt"),
            isClosed = (raw["isClosed"] as? Boolean) ?: false,
            totalVotes = (raw["totalVotes"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            totalSelections = (raw["totalSelections"] as? Number)?.toInt()?.coerceAtLeast(0)
                ?: options.sumOf { it.voteCount },
            sharesCount = (raw["sharesCount"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            isFeatured = (raw["isFeatured"] as? Boolean) ?: false,
            approvalStatus = approvalStatus,
            submittedAt = strOrNull("submittedAt"),
            approvedAt = strOrNull("approvedAt"),
            approvedBy = strOrNull("approvedBy"),
            rejectedAt = strOrNull("rejectedAt"),
            rejectionReason = strOrNull("rejectionReason"),
            createdAt = str("createdAt"),
            updatedAt = strOrNull("updatedAt")
        )
    }

    private fun pollToMap(poll: PlatformPoll): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "id" to poll.id,
            "postKind" to poll.postKind,
            "question" to poll.question,
            "format" to poll.format,
            "options" to poll.options.map { o ->
                linkedMapOf<String, Any?>(
                    "id" to o.id,
                    "label" to o.label,
                    "voteCount" to o.voteCount
                ).apply {
                    o.imageUrl?.ifBlank { null }?.let { put("imageUrl", it) }
                }
            },
            "category" to (poll.category ?: "General"),
            "tags" to poll.tags,
            "authorId" to poll.authorId,
            "authorName" to poll.authorName,
            "authorRole" to poll.authorRole,
            "visibility" to poll.visibility,
            "resultVisibility" to poll.resultVisibility,
            "requireSignIn" to poll.requireSignIn,
            "isAnonymous" to poll.isAnonymous,
            "allowVoteChange" to poll.allowVoteChange,
            "isClosed" to poll.isClosed,
            "totalVotes" to poll.totalVotes,
            "totalSelections" to poll.totalSelections,
            "sharesCount" to poll.sharesCount,
            "isFeatured" to poll.isFeatured,
            "approvalStatus" to poll.approvalStatus,
            "createdAt" to poll.createdAt
        )
        poll.description?.ifBlank { null }?.let { map["description"] = it }
        poll.maxSelections?.let { map["maxSelections"] = it }
        poll.orgId?.ifBlank { null }?.let { map["orgId"] = it }
        poll.orgName?.ifBlank { null }?.let { map["orgName"] = it }
        poll.courseId?.ifBlank { null }?.let { map["courseId"] = it }
        poll.courseTitle?.ifBlank { null }?.let { map["courseTitle"] = it }
        poll.channelId?.ifBlank { null }?.let { map["channelId"] = it }
        poll.eventId?.ifBlank { null }?.let { map["eventId"] = it }
        poll.eventTitle?.ifBlank { null }?.let { map["eventTitle"] = it }
        poll.liveRoomName?.ifBlank { null }?.let { map["liveRoomName"] = it }
        poll.closesAt?.ifBlank { null }?.let { map["closesAt"] = it }
        poll.submittedAt?.ifBlank { null }?.let { map["submittedAt"] = it }
        poll.approvedAt?.ifBlank { null }?.let { map["approvedAt"] = it }
        poll.approvedBy?.ifBlank { null }?.let { map["approvedBy"] = it }
        poll.rejectedAt?.ifBlank { null }?.let { map["rejectedAt"] = it }
        poll.rejectionReason?.ifBlank { null }?.let { map["rejectionReason"] = it }
        poll.updatedAt?.ifBlank { null }?.let { map["updatedAt"] = it }
        return map
    }

    private fun voteRecordToMap(record: PollVoteRecord): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "id" to record.id,
            "pollId" to record.pollId,
            "voterId" to record.voterId,
            "optionIds" to record.optionIds,
            "createdAt" to record.createdAt
        )
        record.voterName?.ifBlank { null }?.let { map["voterName"] = it }
        record.voterRole?.ifBlank { null }?.let { map["voterRole"] = it }
        record.ratingValue?.let { map["ratingValue"] = it }
        record.updatedAt?.ifBlank { null }?.let { map["updatedAt"] = it }
        return map
    }
}
