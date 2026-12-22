package com.example.core.account

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.CourseItem
import com.example.data.model.EnrollmentRequest
import com.example.data.model.OrgMember
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.util.FirebaseInitHelper
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.ceil

data class RoleSwitchCooldown(
    val canSwitch: Boolean,
    val remainingDays: Int = 0,
    val message: String? = null
)

data class RoleSwitchEligibility(
    val eligible: Boolean,
    val reason: String? = null
)

data class AbuseReportCategoryOption(
    val value: String,
    val label: String,
    val hint: String
)

/**
 * Exact Kotlin port of Web `src/lib/memberIdQr.ts`, `src/store/AuthContext.tsx` role-switch
 * cooldown/eligibility checks, and `src/store/AppContext.tsx` governance actions.
 */
object MemberIdAndRoleHelper {

    const val ROLE_SWITCH_COOLDOWN_MONTHS = 3
    private const val SUPER_ADMIN_EMAIL = "ekenehq@gmail.com"

    val ABUSE_REPORT_CATEGORIES = listOf(
        AbuseReportCategoryOption(
            value = "fraud",
            label = "Fraud / Scam / Payment Abuse",
            hint = "Deceptive fees, fake credentials, off-platform payment coercion, or undelivered paid sessions."
        ),
        AbuseReportCategoryOption(
            value = "misleading_content",
            label = "Misleading Syllabus or Event Info",
            hint = "False claims about certification, schedule, instructors, or event content."
        ),
        AbuseReportCategoryOption(
            value = "harassment_abuse",
            label = "Harassment or Abusive Conduct",
            hint = "Hate speech, intimidation, inappropriate behaviour during classes or events, or abuse."
        ),
        AbuseReportCategoryOption(
            value = "impersonation",
            label = "Impersonation / Unauthorised Organisation",
            hint = "Pretending to represent an institution, faculty, or accredited organisation."
        ),
        AbuseReportCategoryOption(
            value = "misuse",
            label = "Spam or Platform Misuse",
            hint = "Automated spam, harmful links, or unauthorised solicitation."
        ),
        AbuseReportCategoryOption(
            value = "other",
            label = "Other Safety Concern",
            hint = "Any other safety or policy concern requiring administrator review."
        )
    )

    /**
     * Produces the exact deterministic Backpack Member ID code matching Web `memberIdQr.ts`:
     * Format: `BP-STU-XXXXXX` or `BP-INS-XXXXXX`
     */
    fun buildMemberIdCode(
        userId: String,
        role: String? = null,
        customCode: String? = null
    ): String {
        if (!customCode.isNullOrBlank()) return customCode.trim().uppercase(Locale.US)
        val normalizedRole = role.orEmpty().lowercase(Locale.US)
        val prefix = when {
            normalizedRole.contains("instructor") ||
                normalizedRole.contains("teacher") ||
                normalizedRole.contains("org") -> "INS"
            else -> "STU"
        }
        val cleaned = userId.ifBlank { "000000" }
            .replace(Regex("[^a-zA-Z0-9]"), "")
            .uppercase(Locale.US)
        var hash = 0u
        for (ch in cleaned) {
            hash = hash * 31u + ch.code.toUInt()
        }
        val hashPart = hash.toString(36).uppercase(Locale.US).padStart(4, '0').takeLast(4)
        val tail = cleaned.takeLast(2).padStart(2, '0')
        return "BP-$prefix-$hashPart$tail"
    }

    /**
     * Produces the exact BPID v1 payload readable by Backpack Web QR scanners.
     */
    fun encodeMemberIdQrPayload(profile: UserProfile): String {
        fun safe(v: String?): String = v.orEmpty().replace("|", " ").trim()
        val code = buildMemberIdCode(profile.userId, profile.role, profile.memberCode)
        return listOf(
            "BPID",
            "v1",
            safe(profile.userId),
            safe(profile.userRole.technicalRole),
            safe(profile.email).lowercase(Locale.US),
            safe(profile.name.ifBlank { profile.displayName }),
            safe(code)
        ).joinToString("|")
    }

    private fun parseIsoTime(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd"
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

    fun getRoleSwitchCooldown(lastRoleSwitchAt: String?): RoleSwitchCooldown {
        val lastMs = parseIsoTime(lastRoleSwitchAt) ?: return RoleSwitchCooldown(canSwitch = true)
        val unlockCal = Calendar.getInstance().apply {
            timeInMillis = lastMs
            add(Calendar.MONTH, ROLE_SWITCH_COOLDOWN_MONTHS)
        }
        val nowMs = System.currentTimeMillis()
        if (nowMs >= unlockCal.timeInMillis) {
            return RoleSwitchCooldown(canSwitch = true)
        }
        val remainingDays = ceil((unlockCal.timeInMillis - nowMs).toDouble() / (1000.0 * 60.0 * 60.0 * 24.0))
            .toInt()
            .coerceAtLeast(1)
        val formatted = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(unlockCal.time)
        return RoleSwitchCooldown(
            canSwitch = false,
            remainingDays = remainingDays,
            message = "Account switching is limited to once every $ROLE_SWITCH_COOLDOWN_MONTHS months. Next switch available on $formatted ($remainingDays ${if (remainingDays == 1) "day" else "days"} remaining)."
        )
    }

    fun getRoleSwitchEligibility(
        user: UserProfile?,
        courses: List<CourseItem>,
        orgMembers: List<OrgMember>,
        enrollmentRequests: List<EnrollmentRequest>
    ): RoleSwitchEligibility {
        if (user == null) return RoleSwitchEligibility(false, "Sign in required.")
        val emailLower = user.email.trim().lowercase(Locale.US)
        if (emailLower == SUPER_ADMIN_EMAIL) {
            return RoleSwitchEligibility(false, "Super Admin accounts cannot switch roles.")
        }
        if (user.userRole == UserRole.ORGANISATION) {
            return RoleSwitchEligibility(false, "Only Student and Instructor accounts can switch modes.")
        }

        val existingCourseIds = courses.map { it.id }.toSet()
        fun matchesMember(m: OrgMember): Boolean =
            m.userId == user.userId ||
                m.id == user.userId ||
                (emailLower.isNotBlank() && m.email.trim().lowercase(Locale.US) == emailLower)

        return if (user.userRole == UserRole.STUDENT) {
            val graduatedCourseIds = orgMembers
                .filter { m ->
                    m.role == "student" &&
                        (m.status.equals("graduated", ignoreCase = true) ||
                            m.status.equals("completed", ignoreCase = true)) &&
                        matchesMember(m)
                }
                .flatMap { it.courseIds }
                .toSet()

            val hasActiveEnrollment = enrollmentRequests.any { r ->
                (r.status == "approved" || r.status == "pending") &&
                    r.courseId in existingCourseIds &&
                    r.courseId !in graduatedCourseIds &&
                    (r.userId == user.userId ||
                        (emailLower.isNotBlank() && r.userEmail?.trim()?.lowercase(Locale.US) == emailLower))
            }
            val hasActiveMembership = orgMembers.any { m ->
                m.role == "student" &&
                    m.status.equals("active", ignoreCase = true) &&
                    matchesMember(m) &&
                    m.courseIds.any { it in existingCourseIds && it !in graduatedCourseIds }
            }
            if (hasActiveEnrollment || hasActiveMembership) {
                RoleSwitchEligibility(
                    eligible = false,
                    reason = "You have active or pending course enrollments. Complete or leave active courses before switching to Instructor mode."
                )
            } else {
                RoleSwitchEligibility(eligible = true)
            }
        } else {
            // Instructor switching to Student
            val excludedStatuses = setOf("removed", "ended", "completed", "graduated")
            val isTeachingActiveCourse = courses.any { c ->
                c.instructorId == user.userId || user.userId in c.instructors
            } || orgMembers.any { m ->
                m.role == "instructor" &&
                    m.status.lowercase(Locale.US) !in excludedStatuses &&
                    matchesMember(m) &&
                    m.courseIds.any { it in existingCourseIds }
            }
            if (isTeachingActiveCourse) {
                RoleSwitchEligibility(
                    eligible = false,
                    reason = "You are currently assigned to active courses as an instructor. Reassign or finish those classes before switching to Student mode."
                )
            } else {
                RoleSwitchEligibility(eligible = true)
            }
        }
    }
}

/**
 * Handles Web-compatible Firestore governance actions on `backpack/{uid}`:
 * - Role switching (`user.personalInformation.role` & `lastRoleSwitchAt`)
 * - Suspension queries & unsuspension appeals to Super Admin notifications
 * - Abuse / Safety report submission (`abuseReports` array + Super Admin alert)
 */
class AccountGovernanceRepository(context: Context) {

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

    private fun currentIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun currentTimeShort(): String {
        return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
    }

    suspend fun switchUserRole(
        userId: String,
        targetRole: String // "student" | "instructor"
    ): Result<Unit> = try {
        val docRef = db.collection("backpack").document(userId)
        val snap = docRef.get().await()
        if (!snap.exists()) {
            Result.failure(IllegalStateException("Account record could not be located."))
        } else {
            val data = snap.data ?: emptyMap()
            val userRaw = data["user"]
            val nowIso = currentIso()
            if (userRaw is List<*>) {
                val userList = userRaw.mapNotNull {
                    (it as? Map<*, *>)?.entries?.associate { e -> e.key.toString() to e.value }?.toMutableMap()
                }.toMutableList()
                val first = userList.firstOrNull() ?: mutableMapOf()
                val pi = (first["personalInformation"] as? Map<*, *>)
                    ?.entries?.associate { e -> e.key.toString() to e.value }
                    ?.toMutableMap() ?: mutableMapOf()
                pi["role"] = targetRole
                pi["lastRoleSwitchAt"] = nowIso
                first["personalInformation"] = pi
                first["role"] = targetRole
                if (userList.isNotEmpty()) userList[0] = first else userList.add(first)
                docRef.update("user", userList).await()
            } else {
                val userMap = (userRaw as? Map<*, *>)
                    ?.entries?.associate { e -> e.key.toString() to e.value }
                    ?.toMutableMap() ?: mutableMapOf()
                val pi = (userMap["personalInformation"] as? Map<*, *>)
                    ?.entries?.associate { e -> e.key.toString() to e.value }
                    ?.toMutableMap() ?: mutableMapOf()
                pi["role"] = targetRole
                pi["lastRoleSwitchAt"] = nowIso
                docRef.update(
                    mapOf(
                        "user.personalInformation" to pi,
                        "user.role" to targetRole
                    )
                ).await()
            }
            Result.success(Unit)
        }
    } catch (e: Exception) {
        Log.e("AccountGovernanceRepo", "switchUserRole failed", e)
        Result.failure(e)
    }

    private suspend fun prependUserArrayItem(
        docId: String,
        fieldKey: String,
        item: Map<String, Any?>
    ) {
        val docRef = db.collection("backpack").document(docId)
        val snap = docRef.get().await()
        if (!snap.exists()) return
        val data = snap.data ?: return
        val userRaw = data["user"]
        if (userRaw is List<*>) {
            val userList = userRaw.mapNotNull {
                (it as? Map<*, *>)?.entries?.associate { e -> e.key.toString() to e.value }?.toMutableMap()
            }.toMutableList()
            val first = userList.firstOrNull() ?: mutableMapOf()
            val existing = (first[fieldKey] as? List<*>)?.filterNotNull() ?: emptyList()
            first[fieldKey] = listOf(item) + existing
            if (userList.isNotEmpty()) userList[0] = first else userList.add(first)
            docRef.update("user", userList).await()
        } else {
            val userMap = (userRaw as? Map<*, *>)
                ?.entries?.associate { e -> e.key.toString() to e.value }
                ?: emptyMap()
            val existing = (userMap[fieldKey] as? List<*>)?.filterNotNull() ?: emptyList()
            docRef.update("user.$fieldKey", listOf(item) + existing).await()
        }
    }

    private suspend fun notifySuperAdmins(notification: Map<String, Any?>) {
        runCatching {
            val snap = db.collection("backpack").get().await()
            val adminIds = mutableSetOf<String>()
            for (doc in snap.documents) {
                val data = doc.data ?: continue
                val userRaw = data["user"]
                val userMap = if (userRaw is List<*>) {
                    userRaw.firstOrNull() as? Map<*, *>
                } else {
                    userRaw as? Map<*, *>
                } ?: continue
                val pi = userMap["personalInformation"] as? Map<*, *>
                val email = (pi?.get("email") ?: userMap["email"])?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
                val role = (pi?.get("role") ?: userMap["role"])?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
                if (email == "ekenehq@gmail.com" || role == "super_admin") {
                    adminIds.add(doc.id)
                }
            }
            for (adminId in adminIds) {
                val withTarget = notification.toMutableMap().apply { put("userId", adminId) }
                runCatching { prependUserArrayItem(adminId, "notifications", withTarget) }
            }
        }
    }

    suspend fun submitSuspensionQuery(profile: UserProfile, message: String): Result<Unit> = try {
        val trimmed = message.trim()
        if (trimmed.isBlank()) {
            Result.failure(IllegalArgumentException("Please enter your question before sending."))
        } else {
            val notif = mapOf(
                "id" to "notif_sa_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                "title" to "Suspension Query from ${profile.name.ifBlank { profile.email }}",
                "message" to trimmed,
                "type" to "info",
                "notificationCategory" to "suspension_query",
                "senderId" to profile.userId,
                "senderName" to profile.name.ifBlank { profile.displayName },
                "senderEmail" to profile.email,
                "linkUrl" to "/admin?tab=appeals",
                "read" to false,
                "createdAt" to currentTimeShort()
            )
            notifySuperAdmins(notif)
            Result.success(Unit)
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun requestAccountUnsuspension(profile: UserProfile, note: String): Result<Unit> = try {
        val trimmed = note.trim()
        val displayName = profile.name.ifBlank { profile.displayName.ifBlank { profile.email } }
        val body = if (trimmed.isNotBlank()) {
            "$displayName (${profile.email}) requested to unsuspend their account: \"$trimmed\""
        } else {
            "$displayName (${profile.email}) submitted a request to unsuspend their account."
        }
        val notif = mapOf(
            "id" to "notif_sa_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            "title" to "Unsuspension Request from $displayName",
            "message" to body,
            "type" to "info",
            "notificationCategory" to "unsuspend_request",
            "senderId" to profile.userId,
            "senderName" to displayName,
            "senderEmail" to profile.email,
            "linkUrl" to "/admin?tab=appeals",
            "read" to false,
            "createdAt" to currentTimeShort()
        )
        notifySuperAdmins(notif)
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun submitAbuseReport(
        reporter: UserProfile?,
        targetType: String, // "course" | "event" | "journal" | "organization"
        targetId: String,
        targetTitle: String,
        targetOwnerId: String?,
        targetOwnerName: String?,
        category: String,
        description: String,
        evidenceUrl: String?
    ): Result<Unit> = try {
        val trimmedDesc = description.trim()
        if (trimmedDesc.length < 15) {
            Result.failure(IllegalArgumentException("Please provide at least 15 characters explaining the issue."))
        } else {
            val nowIso = currentIso()
            val reportId = "rep_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val reporterName = reporter?.name?.ifBlank { null }
                ?: reporter?.email?.ifBlank { null }
                ?: "Backpack Member"
            val reportMap = linkedMapOf<String, Any?>(
                "id" to reportId,
                "targetType" to targetType,
                "targetId" to targetId,
                "targetTitle" to targetTitle,
                "category" to category,
                "description" to trimmedDesc,
                "reporterId" to (reporter?.userId?.ifBlank { null } ?: "anonymous"),
                "reporterName" to reporterName,
                "reporterRole" to (reporter?.userRole?.technicalRole ?: "student"),
                "status" to "open",
                "severity" to if (category == "fraud" || category == "scam_payment") "high" else "medium",
                "createdAt" to nowIso,
                "updatedAt" to nowIso
            )
            reporter?.email?.ifBlank { null }?.let { reportMap["reporterEmail"] = it }
            targetOwnerId?.ifBlank { null }?.let {
                reportMap["targetOwnerId"] = it
                reportMap["orgId"] = it
            }
            targetOwnerName?.ifBlank { null }?.let {
                reportMap["targetOwnerName"] = it
                reportMap["orgName"] = it
            }
            evidenceUrl?.trim()?.ifBlank { null }?.let { reportMap["evidenceUrl"] = it }

            if (!reporter?.userId.isNullOrBlank()) {
                prependUserArrayItem(reporter!!.userId, "abuseReports", reportMap)
            }

            val label = when (targetType) {
                "course" -> "Course"
                "event" -> "Event"
                "journal" -> "Journal"
                else -> "Safety"
            }
            val notif = mapOf(
                "id" to "notif_sa_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                "title" to "New $label Report: $targetTitle",
                "message" to "$reporterName reported (${category.replace('_', ' ')}): ${trimmedDesc.take(140)}",
                "type" to "info",
                "linkUrl" to "/admin?tab=reports",
                "read" to false,
                "createdAt" to currentTimeShort()
            )
            notifySuperAdmins(notif)
            Result.success(Unit)
        }
    } catch (e: Exception) {
        Log.e("AccountGovernanceRepo", "submitAbuseReport failed", e)
        Result.failure(e)
    }
}
