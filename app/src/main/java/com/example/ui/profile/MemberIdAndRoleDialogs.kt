package com.example.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.account.AccountGovernanceRepository
import com.example.core.account.MemberIdAndRoleHelper
import com.example.data.model.CourseItem
import com.example.data.model.EnrollmentRequest
import com.example.data.model.OrgMember
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackPrimaryBrightBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.launch

/**
 * Digital Backpack Member ID Card dialog matching Web `MemberIdCard.tsx` + `memberIdQr.ts`.
 * Produces the exact deterministic `BP-STU-XXXXXX` / `BP-INS-XXXXXX` code and `BPID|v1|...` payload.
 */
@Composable
fun MemberIdCardDialog(
    userProfile: UserProfile,
    orgName: String?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val memberCode = remember(userProfile) {
        MemberIdAndRoleHelper.buildMemberIdCode(
            userId = userProfile.userId,
            role = userProfile.role,
            customCode = userProfile.memberCode
        )
    }
    val qrPayload = remember(userProfile) {
        MemberIdAndRoleHelper.encodeMemberIdQrPayload(userProfile)
    }
    var copiedFeedback by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backpack Member ID", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            brush = Brush.linearGradient(
                                listOf(BackpackPrimaryBlue, BackpackPrimaryBrightBlue)
                            ),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "BACKPACK DIGITAL ID",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                            Surface(
                                color = Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = userProfile.userRole.label.uppercase(),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = userProfile.name.ifBlank { userProfile.displayName.ifBlank { "Backpack Member" } },
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = userProfile.email,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp
                        )
                        if (!orgName.isNullOrBlank()) {
                            Text(
                                text = orgName,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "MEMBER ID CODE",
                                        fontSize = 9.sp,
                                        color = Color(0xFF64748B),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = memberCode,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF0F172A)
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = "Verified ID",
                                    tint = BackpackPrimaryBlue
                                )
                            }
                        }
                    }
                }

                if (copiedFeedback) {
                    Text(
                        text = "Member ID code copied to clipboard.",
                        fontSize = 12.sp,
                        color = BackpackStatusGreen,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Backpack Member ID", memberCode))
                            copiedFeedback = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("member_id_copy_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy ID", fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Backpack Member ID")
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Backpack Member ID: $memberCode\nName: ${userProfile.name.ifBlank { userProfile.displayName }}\nVerification Code: $qrPayload"
                                )
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(sendIntent, "Share Member ID"))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("member_id_share_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

/**
 * Native Android port of Web `RoleSwitchModal.tsx`:
 * Enforces the exact 3-month cooldown and active-course eligibility rules before switching
 * between Student and Instructor modes.
 */
@Composable
fun RoleSwitchDialog(
    userProfile: UserProfile,
    courses: List<CourseItem>,
    orgMembers: List<OrgMember>,
    enrollmentRequests: List<EnrollmentRequest>,
    onSwitched: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember(context) { AccountGovernanceRepository(context) }
    val scope = rememberCoroutineScope()

    val targetRole = if (userProfile.userRole == UserRole.STUDENT) "instructor" else "student"
    val targetLabel = if (targetRole == "instructor") "Instructor" else "Student"

    val cooldown = remember(userProfile.lastRoleSwitchAt) {
        MemberIdAndRoleHelper.getRoleSwitchCooldown(userProfile.lastRoleSwitchAt)
    }
    val eligibility = remember(userProfile, courses, orgMembers, enrollmentRequests) {
        MemberIdAndRoleHelper.getRoleSwitchEligibility(userProfile, courses, orgMembers, enrollmentRequests)
    }
    val canSwitch = cooldown.canSwitch && eligibility.eligible
    val blockReason = cooldown.message ?: eligibility.reason

    var step by remember { mutableIntStateOf(1) }
    var switching by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!switching) onDismiss() },
        title = {
            Text(
                text = "Switch to $targetLabel Mode",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!canSwitch && !blockReason.isNullOrBlank()) {
                    Surface(
                        color = BackpackStatusRed.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = blockReason,
                            color = BackpackStatusRed,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else if (step == 1) {
                    Text(
                        text = "Switching your account from ${userProfile.userRole.label} to $targetLabel updates your Backpack workspace across both Android and Web.",
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Important: Role switching is limited to once every ${MemberIdAndRoleHelper.ROLE_SWITCH_COOLDOWN_MONTHS} months.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BackpackPrimaryBlue
                    )
                } else {
                    Text(
                        text = "Please confirm that you want to switch your Backpack account to $targetLabel mode now. You will not be able to switch again for ${MemberIdAndRoleHelper.ROLE_SWITCH_COOLDOWN_MONTHS} months.",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                errorMsg?.let { err ->
                    Text(err, color = BackpackStatusRed, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            if (canSwitch) {
                Button(
                    onClick = {
                        if (step == 1) {
                            step = 2
                        } else {
                            scope.launch {
                                switching = true
                                errorMsg = null
                                repo.switchUserRole(userProfile.userId, targetRole)
                                    .onSuccess {
                                        switching = false
                                        onSwitched()
                                        onDismiss()
                                    }
                                    .onFailure {
                                        switching = false
                                        errorMsg = it.message ?: "Unable to switch account mode."
                                    }
                            }
                        }
                    },
                    enabled = !switching,
                    colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                    modifier = Modifier.testTag("role_switch_confirm_button")
                ) {
                    Text(
                        when {
                            switching -> "Switching..."
                            step == 1 -> "Continue"
                            else -> "Confirm Switch"
                        }
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!switching) onDismiss() }
            ) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Native Android port of Web `ReportAbuseModal.tsx` for reporting safety, fraud,
 * harassment, or misleading content across courses, events, and journal posts.
 */
@Composable
fun ReportAbuseDialog(
    reporter: UserProfile?,
    targetType: String,
    targetId: String,
    targetTitle: String,
    targetOwnerId: String? = null,
    targetOwnerName: String? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember(context) { AccountGovernanceRepository(context) }
    val scope = rememberCoroutineScope()

    var selectedCategory by remember { mutableStateOf("fraud") }
    var description by remember { mutableStateOf("") }
    var evidenceUrl by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Text(
                text = if (submitted) "Report Submitted" else "Report Safety Concern",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (submitted) {
                Text(
                    text = "Thank you. Your report regarding \"$targetTitle\" has been sent to the Backpack safety team for review.",
                    fontSize = 13.sp
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Reporting: $targetTitle",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    MemberIdAndRoleHelper.ABUSE_REPORT_CATEGORIES.forEach { cat ->
                        val isSel = selectedCategory == cat.value
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) BackpackPrimaryBlue.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, if (isSel) BackpackPrimaryBlue else Color.Transparent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedCategory = cat.value }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(cat.label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(cat.hint, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Describe the issue (min 15 chars)") },
                        minLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("report_abuse_description_input")
                    )

                    OutlinedTextField(
                        value = evidenceUrl,
                        onValueChange = { evidenceUrl = it },
                        label = { Text("Evidence link (optional, https://...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    errorMsg?.let { err ->
                        Text(err, color = BackpackStatusRed, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (submitted) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue)
                ) {
                    Text("Done")
                }
            } else {
                Button(
                    onClick = {
                        val trimmedUrl = evidenceUrl.trim()
                        if (trimmedUrl.isNotBlank() && !trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
                            errorMsg = "Evidence link must start with http:// or https://"
                            return@Button
                        }
                        scope.launch {
                            submitting = true
                            errorMsg = null
                            repo.submitAbuseReport(
                                reporter = reporter,
                                targetType = targetType,
                                targetId = targetId,
                                targetTitle = targetTitle,
                                targetOwnerId = targetOwnerId,
                                targetOwnerName = targetOwnerName,
                                category = selectedCategory,
                                description = description,
                                evidenceUrl = trimmedUrl.ifBlank { null }
                            ).onSuccess {
                                submitted = true
                            }.onFailure {
                                errorMsg = it.message ?: "Unable to submit report."
                            }
                            submitting = false
                        }
                    },
                    enabled = !submitting && description.trim().length >= 15,
                    colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusRed),
                    modifier = Modifier.testTag("report_abuse_submit_button")
                ) {
                    Text(if (submitting) "Submitting..." else "Submit Report")
                }
            }
        },
        dismissButton = {
            if (!submitted) {
                TextButton(onClick = { if (!submitting) onDismiss() }) {
                    Text("Cancel")
                }
            }
        }
    )
}
