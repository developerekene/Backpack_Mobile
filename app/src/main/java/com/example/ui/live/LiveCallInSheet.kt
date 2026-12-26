package com.example.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AppEvent
import com.example.data.model.CourseItem
import com.example.data.model.EnrollmentRequest
import com.example.data.model.OrgMember
import com.example.data.model.Organization
import com.example.data.repository.CallInCandidate
import com.example.data.repository.DirectoryUser
import com.example.data.repository.LiveCallInClient
import com.example.data.repository.LiveCallInRecord
import com.example.ui.theme.BackpackDarkBg
import com.example.ui.theme.BackpackDarkBorder
import com.example.ui.theme.BackpackDarkCardNested
import com.example.ui.theme.BackpackDarkSurface
import com.example.ui.theme.BackpackDarkTextMain
import com.example.ui.theme.BackpackDarkTextMuted
import com.example.ui.theme.BackpackPrimaryBrightBlue
import com.example.ui.theme.BackpackSkyAccent
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.delay
import kotlin.math.ceil

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveCallInSheet(
    currentUserId: String,
    courseId: String?,
    activeEvent: AppEvent?,
    participants: List<CallParticipantUi>,
    directoryUsers: List<DirectoryUser>,
    allCourses: List<CourseItem>,
    organizations: List<Organization>,
    enrollmentRequests: List<EnrollmentRequest>,
    orgMembers: List<OrgMember>,
    roomCallIns: List<LiveCallInRecord>,
    busyUserIds: Set<String>,
    errorMessage: String?,
    onClearError: () -> Unit,
    onRefresh: () -> Unit,
    onInitiateCallIn: (CallInCandidate, String) -> Unit,
    onCancelCallIn: (LiveCallInRecord) -> Unit,
    onDismiss: () -> Unit
) {
    var scope by remember { mutableStateOf("primary") }
    var searchQuery by remember { mutableStateOf("") }
    var callNote by remember { mutableStateOf("") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Poll backend call-in statuses while sheet is open
    LaunchedEffect(Unit) {
        onRefresh()
        while (true) {
            delay(3_500L)
            onRefresh()
        }
    }

    // 1-second local countdown ticker for active ringing statuses
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val connectedIdentifiers = remember(participants) {
        buildSet {
            for (p in participants) {
                if (p.identity.isNotBlank()) add(p.identity)
                if (p.name.isNotBlank()) add(p.name)
                if (p.sid.isNotBlank()) add(p.sid)
            }
        }
    }

    val allCandidates = remember(
        directoryUsers,
        courseId,
        activeEvent,
        allCourses,
        organizations,
        enrollmentRequests,
        orgMembers
    ) {
        val primaryIds = HashSet<String>()
        val primaryEmails = HashSet<String>()
        val groupLabelsById = HashMap<String, String>()
        val groupLabelsByEmail = HashMap<String, String>()
        val fallbackUsersById = LinkedHashMap<String, DirectoryUser>()

        fun doesOrgMatch(org: Organization, rawOrgId: String?): Boolean {
            if (rawOrgId.isNullOrBlank()) return false
            val clean = rawOrgId.trim()
            return org.id == clean || org.ownerId == clean ||
                "org_${org.id}" == clean || org.id == "org_$clean" ||
                "org_${org.ownerId}" == clean
        }

        val matchedCourse = courseId?.let { cid -> allCourses.firstOrNull { it.id == cid } }
        val targetOrgId = matchedCourse?.orgId?.ifBlank { null } ?: activeEvent?.orgId?.ifBlank { null }
        val targetOrg = targetOrgId?.let { tid ->
            organizations.firstOrNull { !it.isDeleted && doesOrgMatch(it, tid) }
        }

        fun markPrimary(uid: String?, email: String?, name: String?, role: String?, label: String) {
            val cleanUid = uid?.trim().orEmpty()
            val cleanEmail = email?.trim()?.lowercase().orEmpty()
            if (cleanUid.isNotBlank()) {
                primaryIds.add(cleanUid)
                if (!groupLabelsById.containsKey(cleanUid)) {
                    groupLabelsById[cleanUid] = label
                }
                if (!fallbackUsersById.containsKey(cleanUid)) {
                    fallbackUsersById[cleanUid] = DirectoryUser(
                        id = cleanUid,
                        name = name?.trim()?.ifBlank { null } ?: cleanEmail.substringBefore("@").ifBlank { "Participant" },
                        email = email?.trim().orEmpty(),
                        role = role?.trim()?.ifBlank { null } ?: "student"
                    )
                }
            }
            if (cleanEmail.isNotBlank()) {
                primaryEmails.add(cleanEmail)
                if (!groupLabelsByEmail.containsKey(cleanEmail)) {
                    groupLabelsByEmail[cleanEmail] = label
                }
            }
        }

        if (!courseId.isNullOrBlank()) {
            for (req in enrollmentRequests) {
                if (req.courseId == courseId && req.status == "approved") {
                    markPrimary(req.userId, req.userEmail, req.userName, "student", "Enrolled Student")
                }
            }
            for (m in orgMembers) {
                val inCourse = courseId in m.courseIds
                val inOrg = targetOrg != null && doesOrgMatch(targetOrg, m.orgId)
                if (inCourse || inOrg) {
                    val label = when {
                        m.role.equals("instructor", ignoreCase = true) -> "Instructor"
                        inCourse -> "Course Member"
                        else -> "Org Member"
                    }
                    markPrimary(m.userId?.ifBlank { null } ?: m.id, m.email, m.name, m.role, label)
                }
            }
        }

        if (activeEvent != null) {
            for (reg in activeEvent.registrations) {
                markPrimary(reg.userId, reg.email, reg.name, "student", "Registered Attendee")
            }
            for (att in activeEvent.attendees) {
                markPrimary(att.userId, att.email, att.name, att.role, "Event Attendee")
            }
            for (wp in activeEvent.waitingRoom) {
                markPrimary(wp.userId, wp.email, wp.name, wp.role, "Waiting Room")
            }
            for (fac in activeEvent.facilitators) {
                markPrimary(fac.id, fac.email, fac.name, fac.role, "Facilitator")
            }
            if (targetOrg != null) {
                for (m in orgMembers) {
                    if (doesOrgMatch(targetOrg, m.orgId)) {
                        val label = if (m.role.equals("instructor", ignoreCase = true)) "Org Instructor" else "Org Member"
                        markPrimary(m.userId?.ifBlank { null } ?: m.id, m.email, m.name, m.role, label)
                    }
                }
            }
        }

        val mergedUsers = LinkedHashMap<String, DirectoryUser>()
        for (u in directoryUsers) {
            if (u.id.isNotBlank()) mergedUsers[u.id] = u
        }
        for ((k, u) in fallbackUsersById) {
            if (!mergedUsers.containsKey(k)) mergedUsers[k] = u
        }

        mergedUsers.values.map { u ->
            val emailLower = u.email.trim().lowercase()
            val inPrimary = u.id in primaryIds || (emailLower.isNotBlank() && emailLower in primaryEmails)
            CallInCandidate(
                id = u.id,
                name = u.name.ifBlank { u.email.ifBlank { "Backpack User" } },
                email = u.email,
                role = u.role.ifBlank { "student" },
                inPrimaryGroup = inPrimary,
                groupLabel = groupLabelsById[u.id] ?: groupLabelsByEmail[emailLower]
            )
        }
    }

    val hasPrimaryCandidates = remember(allCandidates, currentUserId) {
        allCandidates.any { it.inPrimaryGroup && it.id != currentUserId }
    }
    val effectiveScope = if (scope == "primary" && !hasPrimaryCandidates) "all" else scope

    val rankedCandidates = remember(allCandidates, searchQuery, effectiveScope, currentUserId, connectedIdentifiers) {
        LiveCallInClient.filterAndRankCallInCandidates(
            candidates = allCandidates,
            query = searchQuery,
            scope = effectiveScope,
            excludeUserId = currentUserId,
            connectedIdentifiers = connectedIdentifiers
        )
    }

    val latestCallInByUser = remember(roomCallIns) {
        val map = HashMap<String, LiveCallInRecord>()
        for (rec in roomCallIns.sortedByDescending { it.createdAt }) {
            if (!map.containsKey(rec.targetUserId)) {
                map[rec.targetUserId] = rec
            }
        }
        map
    }

    val activeRingingCount = remember(roomCallIns, nowMs) {
        roomCallIns.count { LiveCallInClient.isCallInStillRinging(it, nowMs) }
    }

    val primaryScopeLabel = when {
        activeEvent != null -> "Event Roster"
        !courseId.isNullOrBlank() -> "Course Roster"
        else -> "Session Roster"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BackpackDarkBg,
        contentColor = BackpackDarkTextMain,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BackpackDarkBorder) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 640.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(BackpackStatusGreen.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhoneInTalk,
                            contentDescription = null,
                            tint = BackpackStatusGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Call People In",
                                color = BackpackDarkTextMain,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            if (activeRingingCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = BackpackStatusGreen.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, BackpackStatusGreen.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = "$activeRingingCount ringing",
                                        color = Color(0xFF86EFAC),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Ring Backpack users on web or mobile to join immediately",
                            color = BackpackDarkTextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("live_call_in_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close call-in sheet",
                        tint = BackpackDarkTextMuted
                    )
                }
            }

            // Scope Chips (Primary Group vs All Backpack Users)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasPrimaryCandidates) {
                    FilterChip(
                        selected = effectiveScope == "primary",
                        onClick = { scope = "primary" },
                        label = {
                            Text(
                                text = primaryScopeLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BackpackPrimaryBrightBlue,
                            selectedLabelColor = Color.White,
                            containerColor = BackpackDarkSurface,
                            labelColor = BackpackDarkTextMuted
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = effectiveScope == "primary",
                            borderColor = BackpackDarkBorder,
                            selectedBorderColor = BackpackSkyAccent
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_call_in_scope_primary")
                    )
                }
                FilterChip(
                    selected = effectiveScope == "all",
                    onClick = { scope = "all" },
                    label = {
                        Text(
                            text = "All Backpack Users",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BackpackPrimaryBrightBlue,
                        selectedLabelColor = Color.White,
                        containerColor = BackpackDarkSurface,
                        labelColor = BackpackDarkTextMuted
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = effectiveScope == "all",
                        borderColor = BackpackDarkBorder,
                        selectedBorderColor = BackpackSkyAccent
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("live_call_in_scope_all")
                )
            }

            // Search Input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text("Search name, email, or role...", color = BackpackDarkTextMuted, fontSize = 13.sp)
                },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = BackpackDarkTextMuted)
                },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = BackpackDarkTextMuted)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BackpackSkyAccent,
                    unfocusedBorderColor = BackpackDarkBorder,
                    focusedTextColor = BackpackDarkTextMain,
                    unfocusedTextColor = BackpackDarkTextMain,
                    focusedContainerColor = BackpackDarkSurface,
                    unfocusedContainerColor = BackpackDarkSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_call_in_search_input")
            )

            // Optional Call Note
            OutlinedTextField(
                value = callNote,
                onValueChange = { if (it.length <= 160) callNote = it },
                placeholder = {
                    Text("Optional note (e.g., Join us for Q&A)", color = BackpackDarkTextMuted, fontSize = 12.sp)
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.ChatBubbleOutline,
                        contentDescription = null,
                        tint = BackpackDarkTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BackpackSkyAccent,
                    unfocusedBorderColor = BackpackDarkBorder,
                    focusedTextColor = BackpackDarkTextMain,
                    unfocusedTextColor = BackpackDarkTextMain,
                    focusedContainerColor = BackpackDarkSurface,
                    unfocusedContainerColor = BackpackDarkSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_call_in_note_input")
            )

            // Error Banner
            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BackpackStatusRed.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = errorMessage,
                            color = Color(0xFFFCA5A5),
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearError) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss error",
                                tint = Color(0xFFFCA5A5),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Candidate Directory List
            if (rankedCandidates.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PersonSearch,
                            contentDescription = null,
                            tint = BackpackDarkTextMuted,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching Backpack users found"
                            else "No users available in this list",
                            color = BackpackDarkTextMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (effectiveScope == "primary") {
                            TextButton(onClick = { scope = "all" }) {
                                Text("Search all Backpack users", color = BackpackSkyAccent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(rankedCandidates, key = { it.candidate.id }) { item ->
                        val c = item.candidate
                        val latestRecord = latestCallInByUser[c.id]
                        val isRinging = latestRecord != null && LiveCallInClient.isCallInStillRinging(latestRecord, nowMs)
                        val remainingSecs = if (isRinging && latestRecord != null) {
                            ceil((latestRecord.expiresAt - nowMs).coerceAtLeast(0L) / 1000.0).toInt()
                        } else 0
                        val isBusy = c.id in busyUserIds

                        CallInCandidateRow(
                            candidate = c,
                            isAlreadyInCall = item.isAlreadyInCall,
                            latestRecord = latestRecord,
                            isRinging = isRinging,
                            remainingSecs = remainingSecs,
                            isBusy = isBusy,
                            onCallIn = { onInitiateCallIn(c, callNote) },
                            onCancel = { latestRecord?.let(onCancelCallIn) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallInCandidateRow(
    candidate: CallInCandidate,
    isAlreadyInCall: Boolean,
    latestRecord: LiveCallInRecord?,
    isRinging: Boolean,
    remainingSecs: Int,
    isBusy: Boolean,
    onCallIn: () -> Unit,
    onCancel: () -> Unit
) {
    val initials = remember(candidate.name) {
        candidate.name.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .map { it.first().uppercaseChar() }
            .joinToString("")
            .ifBlank { "BP" }
    }

    val statusHint = when {
        isAlreadyInCall -> null
        isRinging -> "Ringing (${remainingSecs}s)..."
        latestRecord?.status == "accepted" -> "Accepted — joining"
        latestRecord?.status == "declined" -> "Declined"
        latestRecord?.status == "missed" -> "No answer"
        latestRecord?.status == "cancelled" -> "Cancelled"
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BackpackDarkSurface,
        border = BorderStroke(
            1.dp,
            if (isRinging) BackpackStatusGreen.copy(alpha = 0.5f) else BackpackDarkBorder.copy(alpha = 0.7f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_call_in_row_${candidate.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(BackpackDarkCardNested),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    color = BackpackSkyAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = candidate.name,
                        color = BackpackDarkTextMain,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    candidate.groupLabel?.takeIf { it.isNotBlank() }?.let { badge ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BackpackPrimaryBrightBlue.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = badge,
                                color = BackpackSkyAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                val subLine = candidate.email.ifBlank {
                    candidate.role.replace("_", " ").replaceFirstChar { it.uppercase() }
                }
                Text(
                    text = subLine,
                    color = BackpackDarkTextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (statusHint != null) {
                    val hintColor = when {
                        isRinging || latestRecord?.status == "accepted" -> BackpackStatusGreen
                        latestRecord?.status == "declined" -> BackpackStatusRed
                        else -> BackpackStatusOrange
                    }
                    Text(
                        text = statusHint,
                        color = hintColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            when {
                isAlreadyInCall -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BackpackStatusGreen.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, BackpackStatusGreen.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Already in call",
                                tint = BackpackStatusGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "In call",
                                color = Color(0xFF86EFAC),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                isRinging -> {
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_call_in_cancel_${candidate.id}")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = BackpackStatusRed
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.PhoneDisabled,
                                contentDescription = "Cancel ring",
                                tint = BackpackStatusRed,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Cancel",
                                color = BackpackStatusRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                else -> {
                    val isRetry = latestRecord != null && latestRecord.status in setOf("declined", "missed", "cancelled")
                    Button(
                        onClick = onCallIn,
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRetry) BackpackPrimaryBrightBlue else BackpackStatusGreen,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_call_in_ring_${candidate.id}")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Call ${candidate.name} in",
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isRetry) "Call Again" else "Call In",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
