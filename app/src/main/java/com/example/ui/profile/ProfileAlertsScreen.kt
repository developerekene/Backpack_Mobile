package com.example.ui.profile

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.NotificationItem
import com.example.data.model.UserDocument
import com.example.data.model.UserProfile
import com.example.ui.courses.BackpackImagePreview
import com.example.ui.courses.DocumentPreviewModal
import com.example.ui.theme.BackpackBluePrimary
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileAlertsScreen(
    viewModel: ProfileAlertsViewModel,
    userProfile: UserProfile?,
    onSignOut: () -> Unit,
    onNavigateBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val firebaseUser = remember { runCatching { Firebase.auth.currentUser }.getOrNull() }
    val organizations by viewModel.organizations.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val orgMembers by viewModel.orgMembers.collectAsState()
    val enrollmentRequests by viewModel.enrollmentRequests.collectAsState()
    val isSavingProfile by viewModel.isSavingProfile.collectAsState()
    val profileSaveMessage by viewModel.profileSaveMessage.collectAsState()

    var previewDoc by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var showMemberIdDialog by remember { mutableStateOf(false) }
    var showDigitalQrPass by remember { mutableStateOf(false) }
    var showRoleSwitchDialog by remember { mutableStateOf(false) }
    var showEditProfileSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(profileSaveMessage) {
        val msg = profileSaveMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearProfileSaveMessage()
    }

    val uid = userProfile?.userId.orEmpty()
    val isOrg = userProfile?.userRole == com.example.data.model.UserRole.ORGANISATION
    val isStudent = userProfile?.userRole == com.example.data.model.UserRole.STUDENT

    val displayName = userProfile?.name?.ifBlank { null }
        ?: userProfile?.displayName?.ifBlank { null }
        ?: firebaseUser?.displayName?.ifBlank { null }
        ?: "Backpack User"

    val email = userProfile?.email?.ifBlank { null }
        ?: firebaseUser?.email
        ?: "Authenticated User"

    val roleLabel = userProfile?.userRole?.label ?: "Student"
    val myOrgRecord = remember(organizations, userProfile, uid) {
        organizations.firstOrNull {
            it.id == userProfile?.orgId || it.ownerId == userProfile?.orgId || it.id == uid || it.ownerId == uid
        }
    }
    val orgName = myOrgRecord?.name
    val associatedOrgText = orgName?.ifBlank { null }
        ?: userProfile?.institutionName?.ifBlank { null }
        ?: if (!userProfile?.orgId.isNullOrBlank()) "Affiliated Organization" else "Independent Learner"

    val myCoursesCount = remember(courses, enrollmentRequests, orgMembers, uid, userProfile) {
        when (userProfile?.userRole) {
            com.example.data.model.UserRole.ORGANISATION ->
                courses.count { it.orgId == uid || it.ownerDocId == uid || it.orgId == userProfile.orgId }
            com.example.data.model.UserRole.INSTRUCTOR ->
                courses.count { it.instructorId == uid || uid in it.instructors || it.createdBy == uid }
            else -> {
                val approvedIds = enrollmentRequests
                    .filter { it.userId == uid && it.status == "approved" }
                    .map { it.courseId }
                    .toSet()
                val memberCourseIds = orgMembers
                    .filter { it.userId == uid || it.email.equals(email, ignoreCase = true) }
                    .flatMap { it.courseIds }
                    .toSet()
                (approvedIds + memberCourseIds).size
            }
        }
    }

    val linkedOrgsCount = remember(organizations, orgMembers, userProfile, uid, email) {
        val memberOrgIds = orgMembers
            .filter { it.userId == uid || it.email.equals(email, ignoreCase = true) }
            .map { it.orgId }
            .filter { it.isNotBlank() }
            .toSet()
        val direct = setOfNotNull(myOrgRecord?.id, userProfile?.orgId?.ifBlank { null })
        (memberOrgIds + direct).size
    }

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    if (onNavigateBack != null) {
        BackHandler { onNavigateBack() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = if (onNavigateBack == null) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (onNavigateBack != null) {
                TopAppBar(
                    title = {
                        Text(
                            text = "Profile",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("profile_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    actions = {
                        if (userProfile != null) {
                            TextButton(
                                onClick = { showEditProfileSheet = true },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("profile_topbar_edit_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null,
                                    tint = BackpackBluePrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit", fontWeight = FontWeight.Bold, color = BackpackBluePrimary)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("profile_screen_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // User Banner
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("user_profile_card"),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = BackpackBluePrimary),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                val avatarUrl = userProfile?.logoUrl?.ifBlank { null } ?: myOrgRecord?.logoUrl?.ifBlank { null }
                                if (avatarUrl != null) {
                                    BackpackImagePreview(
                                        imageUrl = avatarUrl,
                                        contentDescription = displayName,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = displayName,
                                        tint = Color.White,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = email,
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                userProfile?.headline?.ifBlank { null }?.let { headline ->
                                    Text(
                                        text = headline,
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    modifier = Modifier.padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        color = Color.White.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = roleLabel,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (userProfile?.kycVerified == true || myOrgRecord?.kycVerified == true) {
                                        Surface(
                                            color = BackpackStatusGreen.copy(alpha = 0.9f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text(
                                                text = "KYC VERIFIED",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    if (userProfile?.isAccredited == true || myOrgRecord?.isAccredited == true) {
                                        Surface(
                                            color = Color.White.copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text(
                                                text = "ACCREDITED",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (userProfile != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        com.example.core.ui.BackpackHaptics.lightTap(view)
                                        showEditProfileSheet = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = BackpackBluePrimary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("profile_edit_button")
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Edit Profile", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }

                                Button(
                                    onClick = {
                                        com.example.core.ui.BackpackHaptics.lightTap(view)
                                        showDigitalQrPass = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White.copy(alpha = 0.22f),
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("profile_qr_pass_button")
                                ) {
                                    Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("QR Pass", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Account Summary Stats Strip (pulled live from backend)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfileStatCard(
                        value = "$myCoursesCount",
                        label = if (isOrg) "Courses" else if (isStudent) "Enrolled" else "Teaching",
                        icon = Icons.Default.School,
                        modifier = Modifier.weight(1f)
                    )
                    ProfileStatCard(
                        value = "$linkedOrgsCount",
                        label = if (linkedOrgsCount == 1) "Org" else "Orgs",
                        icon = Icons.Default.Business,
                        modifier = Modifier.weight(1f)
                    )
                    ProfileStatCard(
                        value = "${userProfile?.userDocuments?.size ?: 0}",
                        label = "Docs",
                        icon = Icons.Default.Verified,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // About & Bio Section (always shown so users can view or populate it)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "About & Bio",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    if (userProfile != null) {
                        TextButton(
                            onClick = { showEditProfileSheet = true },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Update", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            item {
                val aboutHeadline = userProfile?.headline?.ifBlank { null }
                val aboutBio = userProfile?.bio?.ifBlank { null }
                    ?: userProfile?.description?.ifBlank { null }
                    ?: myOrgRecord?.description?.ifBlank { null }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (aboutHeadline != null) {
                            Text(aboutHeadline, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        if (aboutBio != null) {
                            Text(aboutBio, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text(
                                text = "No bio added yet. Tap \"Edit Profile Details\" to introduce yourself across Backpack.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Account Details Card
            item {
                Text(
                    text = "Account Details",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileDetailRow(Icons.Default.Person, "Full Name", displayName)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ProfileDetailRow(Icons.Default.Email, "Email", email)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ProfileDetailRow(Icons.Default.Badge, "Role", roleLabel)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ProfileDetailRow(Icons.Default.Business, "Organization", associatedOrgText)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ProfileDetailRow(
                            icon = Icons.Default.VerifiedUser,
                            label = "KYC Status",
                            value = if (userProfile?.kycVerified == true || myOrgRecord?.kycVerified == true) "Verified" else "Unverified",
                            valueColor = if (userProfile?.kycVerified == true || myOrgRecord?.kycVerified == true) BackpackStatusGreen else MaterialTheme.colorScheme.onSurface
                        )

                        userProfile?.plan?.ifBlank { null }?.let { plan ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            ProfileDetailRow(Icons.Default.WorkspacePremium, "Plan", plan.uppercase())
                        }

                        userProfile?.createdAtIso?.ifBlank { null }?.let { created ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            ProfileDetailRow(Icons.Default.CalendarToday, "Member Since", created.take(10))
                        }
                    }
                }
            }

            // Contact & Location Card (always visible with backend fields)
            item {
                Text(
                    text = "Contact & Location",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            item {
                val resolvedPhone = userProfile?.phone?.ifBlank { null } ?: myOrgRecord?.phone?.ifBlank { null }
                val resolvedLocation = userProfile?.location?.ifBlank { null } ?: myOrgRecord?.location?.ifBlank { null }
                val resolvedCountry = userProfile?.country?.ifBlank { null }
                val resolvedAddress = userProfile?.address?.ifBlank { null } ?: myOrgRecord?.address?.ifBlank { null }
                val resolvedWebsite = userProfile?.website?.ifBlank { null } ?: myOrgRecord?.website?.ifBlank { null }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileDetailRow(
                            icon = Icons.Default.Phone,
                            label = "Phone",
                            value = resolvedPhone ?: "Not set",
                            valueColor = if (resolvedPhone != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        val locDisplay = listOfNotNull(resolvedLocation, resolvedCountry).joinToString(", ").ifBlank { null }
                        ProfileDetailRow(
                            icon = Icons.Default.LocationOn,
                            label = "Location",
                            value = locDisplay ?: "Not set",
                            valueColor = if (locDisplay != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ProfileDetailRow(
                            icon = Icons.Default.Home,
                            label = "Address",
                            value = resolvedAddress ?: "Not set",
                            valueColor = if (resolvedAddress != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ProfileDetailRow(
                            icon = Icons.Default.Language,
                            label = "Website",
                            value = resolvedWebsite ?: "Not set",
                            valueColor = if (resolvedWebsite != null) BackpackBluePrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Student Parent / Guardian Contact Card
            if (isStudent || userProfile?.parentGuardian != null) {
                item {
                    Text(
                        text = "Parent / Guardian Contact",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                item {
                    val pg = userProfile?.parentGuardian
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (pg == null) {
                                Text(
                                    text = "No parent or guardian contact linked yet. Add guardian details via Edit Profile to share attendance and grade updates.",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                ProfileDetailRow(
                                    Icons.Default.FamilyRestroom,
                                    pg.relationship.ifBlank { "Guardian" },
                                    pg.name.ifBlank { "Not set" }
                                )
                                if (pg.email.isNotBlank()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    ProfileDetailRow(Icons.Default.Email, "Guardian Email", pg.email)
                                }
                                if (pg.phone.isNotBlank()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    ProfileDetailRow(Icons.Default.Phone, "Guardian Phone", pg.phone)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                val alerts = listOfNotNull(
                                    if (pg.receiveAttendanceAlerts) "Attendance" else null,
                                    if (pg.receiveGradebookAlerts) "Grades" else null,
                                    if (pg.receivePerformanceSummaries) "Summaries" else null
                                ).joinToString(" • ").ifBlank { "Alerts muted" }
                                ProfileDetailRow(Icons.Default.NotificationsActive, "Guardian Alerts", alerts)
                            }
                        }
                    }
                }
            }

            // Organization & Institutional Details
            val orgType = userProfile?.orgType?.ifBlank { null } ?: myOrgRecord?.orgType?.ifBlank { null }
            val accStatus = userProfile?.accreditationStatus?.ifBlank { null } ?: myOrgRecord?.accreditationStatus?.ifBlank { null }
            val accBody = userProfile?.accreditingBody?.ifBlank { null } ?: myOrgRecord?.accreditingBody?.ifBlank { null }
            val regId = userProfile?.registrationId?.ifBlank { null } ?: myOrgRecord?.registrationId?.ifBlank { null }
            val baseCurr = userProfile?.baseCurrency?.ifBlank { null } ?: myOrgRecord?.baseCurrency?.ifBlank { null }
            val motto = userProfile?.motto?.ifBlank { null } ?: myOrgRecord?.motto?.ifBlank { null }
            val subaccount = userProfile?.paystackSubaccount ?: myOrgRecord?.paystackSubaccount

            val hasOrgFields = isOrg ||
                orgType != null ||
                accStatus != null ||
                accBody != null ||
                regId != null ||
                baseCurr != null ||
                motto != null ||
                subaccount != null

            if (hasOrgFields) {
                item {
                    Text(
                        text = "Institution & Compliance Details",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            orgType?.let {
                                ProfileDetailRow(Icons.Default.Category, "Organization Type", it.replaceFirstChar { c -> c.uppercase() })
                            }
                            userProfile?.institutionPhase?.ifBlank { null }?.let {
                                ProfileDetailRow(Icons.Default.School, "Education Phase", it.replaceFirstChar { c -> c.uppercase() })
                            }
                            accStatus?.let {
                                ProfileDetailRow(
                                    icon = Icons.Default.Verified,
                                    label = "Accreditation",
                                    value = it.replaceFirstChar { c -> c.uppercase() },
                                    valueColor = if (userProfile?.isAccredited == true || myOrgRecord?.isAccredited == true) BackpackStatusGreen else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            accBody?.let {
                                ProfileDetailRow(Icons.Default.AccountBalance, "Accrediting Body", it)
                            }
                            regId?.let {
                                ProfileDetailRow(Icons.Default.Badge, "Registration ID", it)
                            }
                            baseCurr?.let {
                                ProfileDetailRow(Icons.Default.Payments, "Base Currency", it.uppercase())
                            }
                            motto?.let {
                                ProfileDetailRow(Icons.Default.FormatQuote, "Motto", it)
                            }
                            subaccount?.let { sub ->
                                ProfileDetailRow(
                                    icon = Icons.Default.AccountBalanceWallet,
                                    label = "Payout Settlement",
                                    value = "${sub.bank_name ?: sub.business_name} (${sub.currency})",
                                    valueColor = BackpackStatusGreen
                                )
                            }
                        }
                    }
                }
            }

            // CV / Resume
            userProfile?.cvUrl?.ifBlank { null }?.let { cv ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Description, contentDescription = null, tint = BackpackBluePrimary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Curriculum Vitae (CV / Resume)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text("Synced with Backpack profile", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (cv.startsWith("http", ignoreCase = true)) openUrl(cv)
                                    else previewDoc = "Curriculum Vitae" to cv
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("View", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Special Needs & Accommodations
            userProfile?.accommodations?.let { acc ->
                item {
                    Text(
                        text = "Accessibility & Exam Accommodations",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Accommodations Profile", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Surface(
                                    color = if (acc.enabled) BackpackStatusGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = if (acc.enabled) "ACTIVE" else "DISABLED",
                                        color = if (acc.enabled) BackpackStatusGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (acc.examTimeMultiplier > 1.0) {
                                Text(
                                    text = "Exam Time Multiplier: ${acc.examTimeMultiplier}x",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BackpackBluePrimary
                                )
                            }
                            if (acc.disabilityCategories.isNotEmpty()) {
                                Text("Categories: ${acc.disabilityCategories.joinToString(", ")}", fontSize = 12.sp)
                            }
                            acc.otherCategoryDescription?.ifBlank { null }?.let {
                                Text("Other Category: $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (acc.preferredFormatting.isNotEmpty()) {
                                Text("Formatting: ${acc.preferredFormatting.joinToString(", ")}", fontSize = 12.sp)
                            }
                            if (acc.requestedServices.isNotEmpty()) {
                                Text("Requested Services: ${acc.requestedServices.joinToString(", ")}", fontSize = 12.sp)
                            }
                            acc.emergencyHealthNotice?.ifBlank { null }?.let {
                                Text("Emergency Notice: $it", fontSize = 12.sp, color = BackpackStatusOrange, fontWeight = FontWeight.SemiBold)
                            }
                            acc.medicalNotes?.ifBlank { null }?.let {
                                Text("Medical Notes: $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // Certificates & Uploaded Credentials
            val docs = userProfile?.userDocuments.orEmpty()
            if (docs.isNotEmpty()) {
                item {
                    Text(
                        text = "Credentials & Documents (${docs.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                items(docs, key = { it.id.ifBlank { it.title + it.uploadedAt } }) { doc: UserDocument ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (doc.url.startsWith("http", ignoreCase = true)) openUrl(doc.url)
                                else previewDoc = doc.title to doc.url
                            },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Verified, contentDescription = null, tint = BackpackBluePrimary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(doc.title.ifBlank { "Document" }, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    val meta = listOfNotNull(
                                        doc.category.uppercase(),
                                        doc.uploadedAt.take(10).ifBlank { null }
                                    ).joinToString(" • ")
                                    Text(meta, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Icon(Icons.Default.OpenInNew, contentDescription = "View document", tint = BackpackBluePrimary)
                        }
                    }
                }
            }

            // Digital Member ID & Account Mode Switch
            if (userProfile != null) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showMemberIdDialog = true }
                            .testTag("profile_member_id_card"),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Badge, contentDescription = null, tint = BackpackBluePrimary)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text("Backpack Digital Member ID", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        text = com.example.core.account.MemberIdAndRoleHelper.buildMemberIdCode(
                                            userId = userProfile.userId,
                                            role = userProfile.role,
                                            customCode = userProfile.memberCode
                                        ),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = "Open Member ID", tint = BackpackBluePrimary)
                        }
                    }
                }

                val canOfferRoleSwitch = !userProfile.email.equals("ekenehq@gmail.com", ignoreCase = true) &&
                    (userProfile.userRole == com.example.data.model.UserRole.STUDENT ||
                        userProfile.userRole == com.example.data.model.UserRole.INSTRUCTOR)
                if (canOfferRoleSwitch) {
                    item {
                        val targetMode = if (userProfile.userRole == com.example.data.model.UserRole.STUDENT) "Instructor" else "Student"
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showRoleSwitchDialog = true }
                                .testTag("profile_role_switch_card"),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = BackpackBluePrimary)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text("Switch to $targetMode Mode", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            text = "Switch between Student & Instructor workspaces",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = "Switch account mode", tint = BackpackBluePrimary)
                            }
                        }
                    }
                }
            }

            // Sign Out Button
            item {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(imageVector = Icons.Default.ExitToApp, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out of Backpack", fontWeight = FontWeight.Bold)
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Backpack • v${com.example.BuildConfig.VERSION_NAME}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("profile_app_version_text")
                    )
                }
            }
        }
    }

    if (showEditProfileSheet && userProfile != null) {
        EditProfileSheet(
            userProfile = userProfile,
            isSaving = isSavingProfile,
            onSave = { draft ->
                viewModel.saveUserProfile(
                    draft = draft,
                    isOrganization = isOrg,
                    isStudent = isStudent,
                    onSuccess = { showEditProfileSheet = false }
                )
            },
            onDismiss = { showEditProfileSheet = false }
        )
    }

    previewDoc?.let { (title, url) ->
        DocumentPreviewModal(
            name = title,
            url = url,
            onDismiss = { previewDoc = null }
        )
    }

    if (showMemberIdDialog && userProfile != null) {
        MemberIdCardDialog(
            userProfile = userProfile,
            orgName = orgName,
            onDismiss = { showMemberIdDialog = false }
        )
    }

    if (showDigitalQrPass && userProfile != null) {
        val code = com.example.core.account.MemberIdAndRoleHelper.buildMemberIdCode(
            userId = userProfile.userId,
            role = userProfile.role,
            customCode = userProfile.memberCode
        )
        DigitalIdPassDialog(
            displayName = displayName,
            email = email,
            roleLabel = roleLabel,
            organizationName = associatedOrgText,
            memberCode = code,
            isVerified = userProfile.kycVerified || myOrgRecord?.kycVerified == true,
            onDismiss = { showDigitalQrPass = false }
        )
    }

    if (showRoleSwitchDialog && userProfile != null) {
        RoleSwitchDialog(
            userProfile = userProfile,
            courses = courses,
            orgMembers = orgMembers,
            enrollmentRequests = enrollmentRequests,
            onSwitched = {},
            onDismiss = { showRoleSwitchDialog = false }
        )
    }
}

@Composable
private fun ProfileStatCard(
    value: String,
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = BackpackBluePrimary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = label,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ProfileDetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = BackpackBluePrimary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsModalSheet(
    viewModel: ProfileAlertsViewModel,
    onDismiss: () -> Unit
) {
    val notifications by viewModel.notifications.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val unreadCount by viewModel.unreadCount.collectAsState()

    val filteredNotifications = when (selectedFilter) {
        "Unread" -> notifications.filter { !it.read }
        "Reminders" -> notifications.filter {
            it.type.equals("Reminder", ignoreCase = true) ||
                it.title.contains("schedule", ignoreCase = true) ||
                it.title.contains("attend", ignoreCase = true) ||
                it.title.contains("reminder", ignoreCase = true)
        }
        "Grades" -> notifications.filter {
            it.type.equals("Grade", ignoreCase = true) ||
                it.title.contains("grade", ignoreCase = true) ||
                it.title.contains("assessment", ignoreCase = true) ||
                it.title.contains("submission", ignoreCase = true)
        }
        else -> notifications
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Notifications & Alerts",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    if (unreadCount > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.error,
                            shape = CircleShape
                        ) {
                            Text(
                                text = "$unreadCount New",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                IconButton(onClick = { viewModel.markAllAsRead() }) {
                    Icon(Icons.Default.MarkEmailRead, contentDescription = "Mark all read", tint = BackpackBluePrimary)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Unread", "Reminders", "Grades").forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { viewModel.setFilter(filter) },
                        label = { Text(filter, fontSize = 12.sp) }
                    )
                }
            }

            if (filteredNotifications.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No notifications", fontWeight = FontWeight.Bold)
                        Text(
                            "You're all caught up with your Backpack alerts.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 400.dp)
                ) {
                    items(filteredNotifications) { item ->
                        NotificationCardItem(
                            notification = item,
                            onMarkRead = { viewModel.markAsRead(item) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun NotificationCardItem(
    notification: NotificationItem,
    onMarkRead: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onMarkRead() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (!notification.read) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = BackpackBluePrimary,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = notification.type.uppercase(),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Text(
                    text = notification.createdAt.take(10),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = notification.title,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )

            Text(
                text = notification.message,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}
