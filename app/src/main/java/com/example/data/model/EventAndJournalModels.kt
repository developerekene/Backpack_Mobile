package com.example.data.model

import com.google.firebase.firestore.IgnoreExtraProperties

// ==========================================
// 9. Platform Events (Web AppEvent Parity)
// ==========================================

@IgnoreExtraProperties
data class EventCreator(
    val id: String = "",
    val name: String = "",
    val email: String? = null,
    val role: String? = null
)

@IgnoreExtraProperties
data class EventAttendee(
    val userId: String = "",
    val name: String = "",
    val email: String? = null,
    val role: String? = null,
    val isGuestSpeaker: Boolean = false,
    val sessionId: String? = null,
    val status: String = "going", // "going" | "maybe" | "not_going"
    val courseId: String? = null,
    val courseTitle: String? = null,
    val joinedAt: String = ""
)

@IgnoreExtraProperties
data class EventFacilitator(
    val id: String = "",
    val name: String = "",
    val email: String? = null,
    val role: String? = null
)

@IgnoreExtraProperties
data class EventWaitingParticipant(
    val userId: String = "",
    val name: String = "",
    val email: String? = null,
    val role: String? = null,
    val isGuestSpeaker: Boolean = false,
    val sessionId: String? = null,
    val requestedAt: String = "",
    val status: String = "waiting", // "waiting" | "admitted" | "rejected"
    val admittedAt: String? = null
)

@IgnoreExtraProperties
data class EventRegistration(
    val userId: String = "",
    val name: String = "",
    val email: String? = null,
    val role: String? = null,
    val registeredAt: String = ""
)

@IgnoreExtraProperties
data class AppEvent(
    val id: String = "",
    val title: String = "",
    val subject: String = "",
    val description: String? = null,
    val date: String = "",
    val endDate: String? = null,
    val time: String = "",
    val startTime: String? = null,
    val endTime: String? = null,
    val durationMinutes: Int? = null,
    val scheduleType: String = "fixed", // "fixed" | "continuous_anytime" | "continuous_weekly"
    val recurringDays: List<Int> = emptyList(),
    val bannerUrl: String? = null,
    val location: String = "Online Live Room",
    val link: String? = null,
    val roomName: String? = null,
    val liveSessionActive: Boolean = false,
    val liveSessionId: String? = null,
    val liveStartedAt: String? = null,
    val liveEndedAt: String? = null,
    val eventType: String = "go_live", // "go_live" | "private"
    val category: String = "webinar", // webinar|conference|summit|workshop|seminar|lecture|meeting|other
    val orgId: String? = null,
    val orgName: String? = null,
    val storageUid: String? = null,
    val courseId: String? = null,
    val courseTitle: String? = null,
    val courseType: String? = null,
    val privateAudience: String? = null, // "anyone_invited" | "org_affiliates" | "course"
    val mode: String = "online",
    val facilitatorId: String? = null,
    val facilitatorName: String? = null,
    val facilitatorEmail: String? = null,
    val facilitators: List<EventFacilitator> = emptyList(),
    val createdBy: EventCreator = EventCreator(),
    val attendees: List<EventAttendee> = emptyList(),
    val waitingRoom: List<EventWaitingParticipant> = emptyList(),
    val registrations: List<EventRegistration> = emptyList(),
    val approvalStatus: String = "approved", // "pending" | "approved" | "rejected"
    val submittedAt: String? = null,
    val approvedAt: String? = null,
    val approvedBy: String? = null,
    val rejectedAt: String? = null,
    val rejectionReason: String? = null,
    val createdAt: String = "",
    val updatedAt: String? = null
) {
    val isGoLive: Boolean get() = eventType == "go_live"
    val isPrivate: Boolean get() = eventType == "private"
    val isApproved: Boolean get() = approvalStatus == "approved"
    val supportsRegistration: Boolean
        get() = category in setOf("webinar", "conference", "summit", "workshop", "seminar")
    val categoryLabel: String
        get() = when (category) {
            "webinar" -> "Webinar"
            "conference" -> "Conference"
            "meeting" -> "Meetings"
            "summit" -> "Summit"
            "workshop" -> "Workshop"
            "seminar" -> "Seminar"
            "lecture" -> "Live Lecture"
            else -> "General Session"
        }
}

// ==========================================
// 10. Journal (Web Blog Parity)
// ==========================================

@IgnoreExtraProperties
data class JournalMediaItem(
    val id: String = "",
    val type: String = "image", // "image" | "video"
    val url: String = "",
    val caption: String? = null,
    val name: String? = null
)

@IgnoreExtraProperties
data class JournalComment(
    val id: String = "",
    val postId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorRole: String = "student",
    val text: String = "",
    val createdAt: String = ""
)

@IgnoreExtraProperties
data class JournalAttachmentItem(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    val size: Long? = null,
    val mimeType: String? = null
)

@IgnoreExtraProperties
data class JournalPost(
    val id: String = "",
    val postKind: String = "personal", // "personal" | "organization"
    val title: String? = null,
    val subtitle: String? = null,
    val coverImage: String? = null,
    val isFeatured: Boolean = false,
    val content: String = "",
    val category: String? = "General",
    val tags: List<String> = emptyList(),
    val authorId: String = "",
    val authorName: String = "",
    val authorRole: String = "student",
    val orgId: String? = null,
    val orgName: String? = null,
    val mediaLayout: String = "none", // "none" | "image" | "video" | "slideshow"
    val media: List<JournalMediaItem> = emptyList(),
    val attachments: List<JournalAttachmentItem> = emptyList(),
    val visibility: String = "public", // "public" | "members" | "organization" | "custom" | "private"
    val allowedUserIds: List<String> = emptyList(),
    val excludedUserIds: List<String> = emptyList(),
    val likes: List<String> = emptyList(),
    val comments: List<JournalComment> = emptyList(),
    val sharesCount: Int = 0,
    val approvalStatus: String = "pending", // "pending" | "approved" | "rejected"
    val submittedAt: String? = null,
    val approvedAt: String? = null,
    val approvedBy: String? = null,
    val rejectedAt: String? = null,
    val rejectionReason: String? = null,
    val createdAt: String = "",
    val updatedAt: String? = null
) {
    val isApproved: Boolean get() = approvalStatus == "approved"
    val visibilityLabel: String
        get() = when (visibility) {
            "public" -> "Public"
            "members" -> "Members"
            "organization" -> "Org Only"
            "custom" -> "Selected"
            "private" -> "Only Me"
            else -> "Public"
        }
}

// ==========================================
// 11. Live Call & Incoming Call Models
// ==========================================

data class LiveCallSession(
    val roomName: String,
    val title: String,
    val subtitle: String = "",
    val isHost: Boolean = false,
    val courseId: String? = null,
    val eventId: String? = null,
    val scheduleEventId: String? = null,
    val participantName: String = "Participant",
    val userId: String = "",
    val userRole: String = "student",
    val callInId: String? = null
)

data class IncomingCallInfo(
    val callKey: String,
    val title: String,
    val hostName: String,
    val orgName: String?,
    val isEventCall: Boolean,
    val courseId: String? = null,
    val eventId: String? = null,
    val scheduleEventId: String? = null,
    val roomName: String,
    val callInId: String? = null,
    val callInNote: String? = null,
    val callerRole: String? = null,
    val expiresAtMs: Long? = null,
    val joinUrl: String? = null
)

data class HostOngoingCallInfo(
    val title: String,
    val subtitle: String,
    val courseId: String? = null,
    val eventId: String? = null,
    val scheduleEventId: String? = null,
    val roomName: String
)

// ==========================================
// 12. Shared Role, Eligibility & Room Helpers
// ==========================================

object LiveClassHelpers {
    val JOURNAL_CATEGORIES = listOf(
        "General",
        "Campus News",
        "Study Notes",
        "Research",
        "Announcement",
        "Career & Internships",
        "Events & Highlights"
    )

    val EVENT_FORMATS = listOf(
        "webinar" to "Webinar",
        "conference" to "Conference",
        "meeting" to "Meetings",
        "summit" to "Summit",
        "workshop" to "Workshop",
        "seminar" to "Seminar",
        "lecture" to "Live Lecture",
        "other" to "General Session"
    )

    fun sanitizeRoomName(name: String): String {
        val clean = name.lowercase()
            .replace(Regex("[^a-z0-9-]"), "-")
            .replace(Regex("-+"), "-")
            .trim('-')
        return clean.ifBlank { "backpack-live-class" }
    }

    fun normalizeLiveRoomName(rawName: String?, courseId: String? = null): String {
        if (!courseId.isNullOrBlank() && (rawName.isNullOrBlank() || rawName == "backpack-live-class" || rawName == "backpack-public-classroom")) {
            return sanitizeRoomName("course-backpack-${sanitizeRoomName(courseId)}")
        }
        val base = sanitizeRoomName(rawName ?: courseId?.let { "course-backpack-$it" } ?: "backpack-live-class")
        if (base.startsWith("course-backpack-")) {
            val sessionIdx = base.indexOf("-session-")
            if (sessionIdx > "course-backpack-".length) {
                return base.substring(0, sessionIdx)
            }
        }
        return base
    }

    fun getLiveClassRoomName(event: ScheduleEvent?, courseId: String? = null): String {
        val effectiveCourseId = event?.courseId?.ifBlank { null } ?: courseId?.ifBlank { null }
        if (!effectiveCourseId.isNullOrBlank()) {
            return sanitizeRoomName("course-backpack-${sanitizeRoomName(effectiveCourseId)}")
        }
        val url = event?.meetingUrl
        if (!url.isNullOrBlank()) {
            val last = url.split("/").lastOrNull()?.substringBefore("#")?.substringBefore("?")?.trim()
            if (!last.isNullOrBlank() && !last.contains(".com") && !last.contains("http")) {
                return normalizeLiveRoomName(last)
            }
        }
        if (!event?.id.isNullOrBlank()) {
            return normalizeLiveRoomName("course-backpack-${sanitizeRoomName(event!!.id)}")
        }
        return "course-backpack-classroom"
    }

    fun getEventRoomName(event: AppEvent): String {
        val raw = event.roomName?.ifBlank { null } ?: "evt-${sanitizeRoomName(event.title).take(24)}-${event.id.takeLast(6)}"
        return normalizeLiveRoomName(raw, event.courseId)
    }

    fun isScheduleEventLiveActive(event: ScheduleEvent): Boolean {
        if (!event.isActive || event.endedAt != null) return false
        if (event.courseId.isBlank()) return false
        if (event.id.startsWith("live_")) {
            val parsed = event.id.substringAfterLast("_").toLongOrNull()
            if (parsed != null && System.currentTimeMillis() - parsed > 2 * 60 * 60 * 1000L) {
                return false
            }
        }
        return true
    }

    fun normalizeOrgId(id: String?): String {
        if (id.isNullOrBlank()) return ""
        return id.removePrefix("org_")
    }

    fun matchesOrgIdentifier(
        candidateId: String?,
        targetOrgId: String?,
        organizations: List<Organization>
    ): Boolean {
        if (candidateId.isNullOrBlank() || targetOrgId.isNullOrBlank()) return false
        if (candidateId == targetOrgId ||
            "org_$candidateId" == targetOrgId ||
            candidateId == "org_$targetOrgId" ||
            normalizeOrgId(candidateId) == normalizeOrgId(targetOrgId)
        ) return true

        val matchingOrg = organizations.firstOrNull { o ->
            o.id == targetOrgId || o.ownerId == targetOrgId || "org_${o.ownerId}" == targetOrgId
        } ?: return false

        return candidateId == matchingOrg.id ||
            candidateId == matchingOrg.ownerId ||
            candidateId == "org_${matchingOrg.ownerId}"
    }

    fun isEventOrganizer(
        event: AppEvent,
        profile: UserProfile?,
        organizations: List<Organization>
    ): Boolean {
        if (profile == null) return false
        val uid = profile.userId
        val email = profile.email.trim().lowercase()
        if (event.createdBy.id == uid || event.storageUid == uid || event.facilitatorId == uid) return true
        if (email.isNotBlank() && event.facilitatorEmail?.trim()?.lowercase() == email) return true
        if (event.facilitators.any { f -> f.id == uid || (email.isNotBlank() && f.email?.trim()?.lowercase() == email) }) return true

        val eventOrgId = event.orgId ?: event.storageUid ?: event.createdBy.id
        if (profile.userRole == UserRole.ORGANISATION && matchesOrgIdentifier(uid, eventOrgId, organizations)) return true
        if (!profile.orgId.isNullOrBlank() && profile.userRole == UserRole.ORGANISATION &&
            matchesOrgIdentifier(profile.orgId, eventOrgId, organizations)
        ) return true

        return organizations.any { o ->
            (o.ownerId == uid || o.id == uid) && matchesOrgIdentifier(o.id, eventOrgId, organizations)
        }
    }

    fun canUserCreateEvent(profile: UserProfile?): Boolean {
        if (profile == null) return false
        return profile.userRole == UserRole.ORGANISATION ||
            profile.userRole == UserRole.INSTRUCTOR
    }

    fun getUserAffiliatedOrgIds(
        profile: UserProfile?,
        organizations: List<Organization>,
        courses: List<CourseItem>,
        orgMembers: List<OrgMember>,
        enrollmentRequests: List<EnrollmentRequest>,
        orgJoinRequests: List<OrgJoinRequest> = emptyList()
    ): Pair<Set<String>, Set<String>> {
        val memberOrgIds = mutableSetOf<String>()
        val manageableOrgIds = mutableSetOf<String>()
        if (profile == null) return memberOrgIds to manageableOrgIds

        fun addOrg(set: MutableSet<String>, orgId: String?) {
            if (orgId.isNullOrBlank()) return
            set.add(orgId)
            val norm = normalizeOrgId(orgId)
            set.add(norm)
            set.add("org_$norm")
        }

        val uid = profile.userId
        val email = profile.email.trim().lowercase()

        if (profile.userRole == UserRole.ORGANISATION) {
            addOrg(memberOrgIds, uid)
            addOrg(manageableOrgIds, uid)
        }
        if (!profile.orgId.isNullOrBlank()) {
            addOrg(memberOrgIds, profile.orgId)
            if (profile.userRole == UserRole.INSTRUCTOR || profile.userRole == UserRole.ORGANISATION) {
                addOrg(manageableOrgIds, profile.orgId)
            }
        }
        organizations.forEach { org ->
            if (org.ownerId == uid || org.id == uid) {
                addOrg(memberOrgIds, org.id)
                addOrg(manageableOrgIds, org.id)
            }
        }
        orgMembers.forEach { m ->
            val isMe = m.userId == uid || m.id == uid || (email.isNotBlank() && m.email.trim().lowercase() == email)
            if (isMe && m.status != "invited") {
                addOrg(memberOrgIds, m.orgId)
                if (m.role == "instructor" || m.role == "admin") {
                    addOrg(manageableOrgIds, m.orgId)
                }
            }
        }
        orgJoinRequests.forEach { req ->
            if (req.userId == uid && req.status == "approved") {
                addOrg(memberOrgIds, req.orgId)
            }
        }
        enrollmentRequests.forEach { req ->
            if (req.userId == uid && req.status == "approved") {
                addOrg(memberOrgIds, req.orgId)
                courses.firstOrNull { it.id == req.courseId }?.orgId?.let { addOrg(memberOrgIds, it) }
            }
        }
        courses.forEach { c ->
            if (c.instructorId == uid || c.createdBy == uid || uid in c.instructors) {
                addOrg(memberOrgIds, c.orgId)
                addOrg(manageableOrgIds, c.orgId)
            }
        }
        return memberOrgIds to manageableOrgIds
    }

    fun canUserManageJournalPost(
        post: JournalPost,
        profile: UserProfile?,
        manageableOrgIds: Set<String>
    ): Boolean {
        if (profile == null) return false
        if (post.authorId == profile.userId) return true
        if (post.postKind == "organization" && !post.orgId.isNullOrBlank()) {
            if (post.orgId in manageableOrgIds || normalizeOrgId(post.orgId) in manageableOrgIds) {
                return true
            }
        }
        return false
    }

    fun canUserViewJournalPost(
        post: JournalPost,
        profile: UserProfile?,
        memberOrgIds: Set<String>,
        manageableOrgIds: Set<String>
    ): Boolean {
        if (canUserManageJournalPost(post, profile, manageableOrgIds)) return true
        if (!post.isApproved) return false
        val uid = profile?.userId.orEmpty()
        if (uid.isNotBlank() && uid in post.excludedUserIds) return false
        return when (post.visibility) {
            "public" -> true
            "members" -> profile != null
            "organization" -> {
                val oid = post.orgId ?: return false
                oid in memberOrgIds || normalizeOrgId(oid) in memberOrgIds
            }
            "custom" -> uid.isNotBlank() && uid in post.allowedUserIds
            "private" -> false
            else -> true
        }
    }

    fun stripHtmlToPlainText(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("</li>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "• ")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    fun estimateReadingTime(rawContent: String): String {
        val text = stripHtmlToPlainText(rawContent)
        val words = if (text.isBlank()) 0 else text.split(Regex("\\s+")).size
        val mins = maxOf(1, (words + 199) / 200)
        return "$mins min read"
    }
}
