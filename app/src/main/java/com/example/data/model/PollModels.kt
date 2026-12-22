package com.example.data.model

import com.google.firebase.firestore.IgnoreExtraProperties
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.max

/**
 * Exact Android data models matching Backpack Web `src/types.ts` PlatformPoll schema
 * stored at `backpack/platform_polls/polls/{pollId}` and `/votes/{voterId}`.
 */
@IgnoreExtraProperties
data class PollOption(
    val id: String = "",
    val label: String = "",
    val imageUrl: String? = null,
    val voteCount: Int = 0
)

@IgnoreExtraProperties
data class PollVoteRecord(
    val id: String = "",
    val pollId: String = "",
    val voterId: String = "",
    val voterName: String? = null,
    val voterRole: String? = null,
    val optionIds: List<String> = emptyList(),
    val ratingValue: Int? = null,
    val createdAt: String = "",
    val updatedAt: String? = null
)

@IgnoreExtraProperties
data class PlatformPoll(
    val id: String = "",
    val postKind: String = "personal", // "personal" | "organization"
    val question: String = "",
    val description: String? = null,
    val format: String = "single_choice", // "single_choice" | "multiple_choice" | "yes_no" | "rating"
    val options: List<PollOption> = emptyList(),
    val maxSelections: Int? = null,
    val category: String? = "General",
    val tags: List<String> = emptyList(),
    val authorId: String = "",
    val authorName: String = "",
    val authorRole: String = "student",
    val orgId: String? = null,
    val orgName: String? = null,
    val courseId: String? = null,
    val courseTitle: String? = null,
    val channelId: String? = null,
    val eventId: String? = null,
    val eventTitle: String? = null,
    val liveRoomName: String? = null,
    val visibility: String = "public", // "public" | "unlisted" | "members" | "organization" | "course" | "live_room"
    val resultVisibility: String = "always", // "always" | "after_vote" | "after_close"
    val requireSignIn: Boolean = false,
    val isAnonymous: Boolean = true,
    val allowVoteChange: Boolean = true,
    val closesAt: String? = null,
    val isClosed: Boolean = false,
    val totalVotes: Int = 0,
    val totalSelections: Int = 0,
    val sharesCount: Int = 0,
    val isFeatured: Boolean = false,
    val approvalStatus: String = "approved", // "pending" | "approved" | "rejected"
    val submittedAt: String? = null,
    val approvedAt: String? = null,
    val approvedBy: String? = null,
    val rejectedAt: String? = null,
    val rejectionReason: String? = null,
    val createdAt: String = "",
    val updatedAt: String? = null
) {
    val formatLabel: String
        get() = when (format) {
            "multiple_choice" -> "Multi-select"
            "yes_no" -> "Yes / No"
            "rating" -> "1–5 Rating"
            else -> "Single choice"
        }

    val visibilityLabel: String
        get() = when (visibility) {
            "public" -> "Public"
            "unlisted" -> "Invite Link"
            "members" -> "Members"
            "organization" -> "Org Only"
            "course" -> "Course"
            "live_room" -> "Live Room"
            else -> "Public"
        }
}

object PollHelpers {

    val POLL_CATEGORIES = listOf(
        "General",
        "Community & Culture",
        "Education & Campus",
        "Events & Conferences",
        "Technology & Product",
        "Governance & Elections",
        "Feedback & Research"
    )

    val POLL_FORMATS = listOf(
        "single_choice" to "Single Choice",
        "multiple_choice" to "Multiple Choice",
        "yes_no" to "Yes / No",
        "rating" to "1–5 Rating"
    )

    fun parseIsoMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm"
        )
        for (pattern in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                if (pattern.endsWith("'Z'")) sdf.timeZone = TimeZone.getTimeZone("UTC")
                return sdf.parse(iso.trim())?.time
            }
        }
        return null
    }

    fun isPollClosed(poll: PlatformPoll, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (poll.isClosed) return true
        val closeMs = parseIsoMillis(poll.closesAt) ?: return false
        return nowMs >= closeMs
    }

    fun formatTimeRemaining(poll: PlatformPoll, nowMs: Long = System.currentTimeMillis()): String {
        if (poll.isClosed) return "Closed"
        val closeMs = parseIsoMillis(poll.closesAt) ?: return "Open"
        val diff = closeMs - nowMs
        if (diff <= 0L) return "Closed"
        val mins = (diff / 60_000L).toInt()
        if (mins < 60) return "${max(1, mins)}m left"
        val hours = mins / 60
        if (hours < 48) return "${hours}h left"
        val days = ceil(hours / 24.0).toInt()
        return "${days}d left"
    }

    fun defaultOptionsForFormat(format: String, prefix: String = "opt"): List<PollOption> = when (format) {
        "yes_no" -> listOf(
            PollOption(id = "${prefix}_yes", label = "Yes", voteCount = 0),
            PollOption(id = "${prefix}_no", label = "No", voteCount = 0)
        )
        "rating" -> listOf(
            PollOption(id = "${prefix}_1", label = "1 — Poor", voteCount = 0),
            PollOption(id = "${prefix}_2", label = "2 — Fair", voteCount = 0),
            PollOption(id = "${prefix}_3", label = "3 — Good", voteCount = 0),
            PollOption(id = "${prefix}_4", label = "4 — Very Good", voteCount = 0),
            PollOption(id = "${prefix}_5", label = "5 — Excellent", voteCount = 0)
        )
        else -> emptyList()
    }

    fun canUserManagePoll(
        poll: PlatformPoll,
        profile: UserProfile?,
        manageableOrgIds: Set<String>
    ): Boolean {
        if (profile == null) return false
        if (profile.email.equals("ekenehq@gmail.com", ignoreCase = true)) return true
        if (poll.authorId == profile.userId) return true
        if (poll.postKind == "organization" && !poll.orgId.isNullOrBlank()) {
            if (poll.orgId in manageableOrgIds || LiveClassHelpers.normalizeOrgId(poll.orgId) in manageableOrgIds) {
                return true
            }
        }
        return false
    }

    fun canUserViewPoll(
        poll: PlatformPoll,
        profile: UserProfile?,
        memberOrgIds: Set<String>,
        manageableOrgIds: Set<String>,
        enrolledCourseIds: Set<String>
    ): Boolean {
        if (canUserManagePoll(poll, profile, manageableOrgIds)) return true
        if (poll.visibility == "public" && poll.approvalStatus != "approved") return false
        return when (poll.visibility) {
            "public" -> true
            "members" -> profile != null
            "organization" -> {
                val oid = poll.orgId ?: return false
                profile != null && (oid in memberOrgIds || LiveClassHelpers.normalizeOrgId(oid) in memberOrgIds)
            }
            "course" -> {
                val cid = poll.courseId ?: return false
                profile != null && cid in enrolledCourseIds
            }
            "live_room" -> false // Shown inside the matching live event call drawer
            "unlisted" -> false
            else -> poll.approvalStatus == "approved"
        }
    }

    fun shouldShowResults(
        poll: PlatformPoll,
        hasVoted: Boolean,
        canManage: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (canManage) return true
        val closed = isPollClosed(poll, nowMs)
        return when (poll.resultVisibility) {
            "always" -> true
            "after_vote" -> hasVoted || closed
            "after_close" -> closed
            else -> true
        }
    }
}
