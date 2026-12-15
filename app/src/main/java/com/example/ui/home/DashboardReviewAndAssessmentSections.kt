package com.example.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.data.repository.BackpackSnapshotParser
import com.example.ui.courses.DocumentPreviewModal
import com.example.ui.submissions.StudentApplicationReviewDialog
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exact Web parity (`Dashboard.tsx` lines 1536–1689 + `StudentReviewModal.tsx`):
 * Admissions & Document Review Board located directly on the Organization & Instructor Dashboard.
 */
@Composable
fun DashboardAdmissionsReviewBoardCard(
    enrollmentRequests: List<EnrollmentRequest>,
    allEnrollmentRequests: List<EnrollmentRequest>,
    orgJoinRequests: List<OrgJoinRequest>,
    courseDonations: List<CourseDonation>,
    orgMembers: List<OrgMember>,
    courses: List<CourseItem>,
    organizations: List<Organization>,
    isOrganizationOrAdmin: Boolean,
    isSubmitting: Boolean,
    onApproveEnrollment: (EnrollmentRequest, () -> Unit) -> Unit,
    onRejectEnrollment: (EnrollmentRequest, String?, () -> Unit) -> Unit
) {
    var statusFilter by remember { mutableStateOf("pending") }
    var selectedReviewRequest by remember { mutableStateOf<EnrollmentRequest?>(null) }
    var previewDocument by remember { mutableStateOf<Pair<String, String?>?>(null) }

    val courseMap = remember(courses) { courses.associateBy { it.id } }
    val pendingCount = remember(enrollmentRequests) { enrollmentRequests.count { it.status == "pending" } }
    val approvedCount = remember(enrollmentRequests) { enrollmentRequests.count { it.status == "approved" } }
    val rejectedCount = remember(enrollmentRequests) { enrollmentRequests.count { it.status == "rejected" } }

    val filteredRequests = remember(enrollmentRequests, statusFilter) {
        when (statusFilter) {
            "all" -> enrollmentRequests
            else -> enrollmentRequests.filter { it.status == statusFilter }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_admissions_review_board"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = Icons.Default.AssignmentInd,
                            contentDescription = null,
                            tint = BackpackPrimaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Admissions & Document Review Board",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Text(
                        text = "Review submitted student documents, verify qualifications, and approve admission.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = if (pendingCount > 0) BackpackStatusOrange.copy(alpha = 0.14f) else BackpackPrimaryBlue.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = "$pendingCount Pending",
                        color = if (pendingCount > 0) BackpackStatusOrange else BackpackPrimaryBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Status filter chips
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "pending" to "Pending ($pendingCount)",
                    "approved" to "Approved ($approvedCount)",
                    "rejected" to "Rejected ($rejectedCount)",
                    "all" to "All (${enrollmentRequests.size})"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = statusFilter == key,
                        onClick = { statusFilter = key },
                        label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BackpackPrimaryBlue,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("dashboard_review_filter_$key")
                    )
                }
            }

            if (filteredRequests.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (enrollmentRequests.isEmpty()) {
                            "No student enrollment applications received yet."
                        } else {
                            "No $statusFilter applications right now."
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filteredRequests.forEach { req ->
                        val docCount = req.documents.size + req.additionalDocuments.size
                        val statusColor = when (req.status.lowercase()) {
                            "approved" -> BackpackStatusGreen
                            "rejected" -> BackpackStatusRed
                            "cancelled" -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> BackpackStatusOrange
                        }
                        val matchingMember = orgMembers.firstOrNull { m ->
                            m.role == "student" &&
                                req.courseId in m.courseIds &&
                                (m.userId == req.userId || m.id == req.userId ||
                                    (!req.userEmail.isNullOrBlank() && m.email.equals(req.userEmail, ignoreCase = true)))
                        }
                        val isWaived = req.feeWaived || (matchingMember?.requiresPayment == false && !req.paidViaBackpack)
                        val paymentLabel = when {
                            isWaived -> "Waiver"
                            req.paymentMethod == "installment" -> "Installments"
                            !req.paymentMethod.isNullOrBlank() -> "Full Payment"
                            else -> null
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedReviewRequest = req }
                                .testTag("dashboard_application_card_${req.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = req.userName.ifBlank { "Applicant" },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = courseMap[req.courseId]?.title ?: req.courseTitle,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = BackpackPrimaryBlue,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = listOfNotNull(
                                            req.sessionName?.ifBlank { null }?.let { "Intake: $it" },
                                            paymentLabel,
                                            req.appliedAt.take(10).ifBlank { null }
                                        ).joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Text(meta, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Surface(
                                        color = statusColor.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = req.status.uppercase(),
                                            color = statusColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                // Badges row (Docs, Accommodations, Reapplication)
                                if (docCount > 0 || req.accommodations?.enabled == true || req.reapplicationHistory.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (docCount > 0) {
                                            Surface(
                                                color = BackpackPrimaryBlue.copy(alpha = 0.12f),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "$docCount Docs Attached",
                                                    color = BackpackPrimaryBlue,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (req.accommodations?.enabled == true) {
                                            Surface(
                                                color = Color(0xFF7C3AED).copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "Accommodation (${req.accommodations.examTimeMultiplier}x)",
                                                    color = Color(0xFF7C3AED),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (req.reapplicationHistory.isNotEmpty()) {
                                            Surface(
                                                color = BackpackStatusOrange.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "Reapplication #${req.reapplicationHistory.size + 1}",
                                                    color = BackpackStatusOrange,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Action Row matching Web Dashboard.tsx lines 1654–1683
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = { selectedReviewRequest = req },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("dashboard_review_docs_btn_${req.id}"),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Review Application & Docs",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (req.status == "pending") {
                                        FilledTonalIconButton(
                                            onClick = { onApproveEnrollment(req) {} },
                                            enabled = !isSubmitting,
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = BackpackStatusGreen.copy(alpha = 0.16f),
                                                contentColor = BackpackStatusGreen
                                            ),
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("dashboard_quick_approve_${req.id}")
                                        ) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = "Quick Approve")
                                        }
                                        FilledTonalIconButton(
                                            onClick = { selectedReviewRequest = req },
                                            enabled = !isSubmitting,
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = BackpackStatusRed.copy(alpha = 0.14f),
                                                contentColor = BackpackStatusRed
                                            ),
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("dashboard_quick_decline_${req.id}")
                                        ) {
                                            Icon(Icons.Default.Cancel, contentDescription = "Review to Decline")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Organization Staff Join Requests (Org / Super Admin only)
            if (isOrganizationOrAdmin && orgJoinRequests.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "Staff Join Requests (${orgJoinRequests.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    orgJoinRequests.forEach { joinReq ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = joinReq.userName.ifBlank { "Staff Member" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = joinReq.orgName,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = joinReq.status.uppercase(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BackpackPrimaryBlue
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedReviewRequest?.let { req ->
        val course = courseMap[req.courseId]
        val org = organizations.firstOrNull {
            it.id == req.orgId || it.ownerId == req.orgId || it.id == course?.orgId
        }
        val gate = BackpackSnapshotParser.computeVocationalAdmissionGate(
            course = course,
            organizations = organizations,
            courseDonations = courseDonations,
            enrollmentRequests = allEnrollmentRequests
        )
        StudentApplicationReviewDialog(
            request = req,
            course = course,
            organization = org,
            vocationalGate = gate,
            isSubmitting = isSubmitting,
            onDismiss = { selectedReviewRequest = null },
            onApprove = {
                onApproveEnrollment(req) { selectedReviewRequest = null }
            },
            onReject = { reason ->
                onRejectEnrollment(req, reason) { selectedReviewRequest = null }
            },
            onPreviewDocument = { title, url -> previewDocument = title to url }
        )
    }

    previewDocument?.let { (title, url) ->
        DocumentPreviewModal(name = title, url = url) { previewDocument = null }
    }
}

/**
 * Exact Web parity (`AssessmentOverview.tsx` on `Dashboard.tsx`):
 * Shows total Pending Grading count, Needs Grading assessments (grouped by assessment),
 * and Upcoming Due Dates. Tapping any item navigates straight to that Course's Assessments tab.
 */
@Composable
fun DashboardAssessmentsOverviewCard(
    assessments: List<Assessment>,
    submissions: List<Submission>,
    courseMap: Map<String, CourseItem>,
    onOpenCourseTab: (CourseItem, String) -> Unit
) {
    val relevantAssessments = remember(assessments, courseMap) {
        assessments.filter { it.courseId in courseMap }
    }

    val withCounts = remember(relevantAssessments, submissions) {
        relevantAssessments.map { ass ->
            val subs = submissions.filter { it.assessmentId == ass.id }
            val pending = subs.count { it.status != "graded" }
            Triple(ass, subs.size, pending)
        }
    }

    val totalPendingGrading = remember(withCounts) { withCounts.sumOf { it.third } }
    val needsGrading = remember(withCounts) {
        withCounts
            .filter { it.third > 0 }
            .sortedByDescending { it.third }
            .take(5)
    }

    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val upcomingDue = remember(relevantAssessments, todayStr) {
        relevantAssessments
            .filter { !it.dueDate.isNullOrBlank() && it.dueDate.take(10) >= todayStr }
            .sortedBy { it.dueDate }
            .take(5)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_assessments_overview_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = Icons.Default.Assignment,
                            contentDescription = null,
                            tint = BackpackPrimaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Assessments Overview",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Text(
                        text = "Submissions awaiting grading and upcoming due dates across your courses.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = if (totalPendingGrading > 0) BackpackStatusOrange.copy(alpha = 0.14f) else BackpackStatusGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = "$totalPendingGrading Pending Grading",
                        color = if (totalPendingGrading > 0) BackpackStatusOrange else BackpackStatusGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            if (relevantAssessments.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No assessments yet. Create an assignment, quiz, or exam from inside a course on Web.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                // Needs Grading section
                Text(
                    text = "Needs Grading",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (needsGrading.isEmpty()) {
                    Surface(
                        color = BackpackStatusGreen.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = BackpackStatusGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "All caught up — nothing pending grading.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        needsGrading.forEach { (assessment, _, pending) ->
                            val course = courseMap[assessment.courseId]
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = course != null) {
                                        course?.let { onOpenCourseTab(it, "Assessments") }
                                    }
                                    .testTag("dashboard_needs_grading_${assessment.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = assessment.title,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = course?.title ?: "Course",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = BackpackStatusOrange.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(20.dp)
                                    ) {
                                        Text(
                                            text = "$pending pending",
                                            color = BackpackStatusOrange,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        Icons.Default.ChevronRight,
                                        contentDescription = "Open course assessments",
                                        tint = BackpackPrimaryBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                // Upcoming Due Dates section
                Text(
                    text = "Upcoming Due Dates",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (upcomingDue.isEmpty()) {
                    Text(
                        text = "No upcoming due dates scheduled.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        upcomingDue.forEach { assessment ->
                            val course = courseMap[assessment.courseId]
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = course != null) {
                                        course?.let { onOpenCourseTab(it, "Assessments") }
                                    }
                                    .testTag("dashboard_upcoming_due_${assessment.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = assessment.title,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = course?.title ?: "Course",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Due ${assessment.dueDate?.take(10).orEmpty()}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = BackpackPrimaryBlue
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
