package com.example.ui.courses

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Organization
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen

/**
 * Native Add Course screen matching Backpack Web (`CourseUpload.tsx` -> `AppContext.addCourse`).
 * Writes directly to the existing `backpack/{targetOrgUid}` -> `user.course.courses` array.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCourseScreen(
    coursesViewModel: CoursesViewModel,
    userProfile: UserProfile?,
    organizations: List<Organization>,
    onNavigateBack: () -> Unit,
    onCourseCreated: () -> Unit = onNavigateBack
) {
    val isSubmitting by coursesViewModel.isSubmitting.collectAsStateWithLifecycle()
    val feedback by coursesViewModel.actionFeedback.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val uid = userProfile?.userId.orEmpty()
    val isOrgUser = userProfile?.userRole == UserRole.ORGANISATION

    // Resolve eligible target organization document UIDs (same logic as Web CourseUpload.tsx)
    val availableOrgs = remember(organizations, userProfile, uid) {
        val list = organizations.filter { org ->
            val rawId = org.id.removePrefix("org_")
            org.ownerId == uid || org.id == uid || rawId == uid ||
                (!userProfile?.orgId.isNullOrBlank() && (org.id == userProfile?.orgId || rawId == userProfile?.orgId?.removePrefix("org_")))
        }
        if (list.isNotEmpty()) list
        else if (uid.isNotBlank()) {
            listOf(
                Organization(
                    id = userProfile?.orgId?.ifBlank { null } ?: uid,
                    ownerId = uid,
                    name = userProfile?.institutionName?.ifBlank { null }
                        ?: userProfile?.name?.ifBlank { null }
                        ?: "My Organization",
                    baseCurrency = userProfile?.baseCurrency ?: "USD"
                )
            )
        } else emptyList()
    }

    var selectedOrgIndex by remember { mutableIntStateOf(0) }
    val selectedOrg = availableOrgs.getOrNull(selectedOrgIndex)
    val resolvedTargetUid = remember(selectedOrg, uid) {
        selectedOrg?.ownerId?.ifBlank { null }
            ?: selectedOrg?.id?.removePrefix("org_")?.ifBlank { null }
            ?: uid
    }

    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var pacing by remember { mutableStateOf("self-paced") } // "self-paced" | "instructor-led"
    var fundingModel by remember { mutableStateOf("tuition") } // "tuition" | "donations_sponsorships"
    var priceText by remember { mutableStateOf("0") }
    var currency by remember(selectedOrg) { mutableStateOf(selectedOrg?.baseCurrency?.ifBlank { null } ?: userProfile?.baseCurrency ?: "USD") }
    var durationWeeksText by remember { mutableStateOf("4") }
    var totalHoursText by remember { mutableStateOf("12") }
    var language by remember { mutableStateOf("English") }
    var qualificationTitle by remember { mutableStateOf("") }
    var qualificationType by remember { mutableStateOf("Certificate") }
    var sessionName by remember { mutableStateOf("") }
    var requirements by remember { mutableStateOf("") }
    var coverImageUrl by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val categories = listOf(
        "General", "Technology & Coding", "Business & Finance", "Science & Engineering",
        "Arts & Humanities", "Health & Medicine", "Vocational & Trades", "Languages"
    )
    val qualificationTypes = listOf("Certificate", "Diploma", "Degree", "Badge", "None")
    val currencies = listOf("USD", "GBP", "EUR", "NGN", "KES", "ZAR", "CAD")

    var showCategoryMenu by remember { mutableStateOf(false) }
    var showCurrencyMenu by remember { mutableStateOf(false) }
    var showQualMenu by remember { mutableStateOf(false) }
    var showOrgMenu by remember { mutableStateOf(false) }

    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        coursesViewModel.clearFeedback()
    }

    BackHandler { onNavigateBack() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Add Course", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            text = if (isOrgUser) "Publish directly to your institution" else "Submit course to your institution",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("add_course_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (validationError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = validationError!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Target Institution selector (if user belongs to multiple orgs)
            if (availableOrgs.size > 1) {
                SectionCard(title = "Institution") {
                    ExposedDropdownMenuBox(
                        expanded = showOrgMenu,
                        onExpandedChange = { showOrgMenu = it }
                    ) {
                        OutlinedTextField(
                            value = selectedOrg?.name ?: "Select Organization",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Publish under Organization") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showOrgMenu) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = showOrgMenu,
                            onDismissRequest = { showOrgMenu = false }
                        ) {
                            availableOrgs.forEachIndexed { idx, org ->
                                DropdownMenuItem(
                                    text = { Text(org.name) },
                                    onClick = {
                                        selectedOrgIndex = idx
                                        showOrgMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Core Details
            SectionCard(title = "Course Details") {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        validationError = null
                    },
                    label = { Text("Course Title *") },
                    placeholder = { Text("e.g., Introduction to Data Science") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_course_title_input")
                )

                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Subtitle (Optional)") },
                    placeholder = { Text("Short engaging summary") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = {
                        description = it
                        validationError = null
                    },
                    label = { Text("Course Description *") },
                    placeholder = { Text("What students will learn, syllabus overview, and outcomes...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_course_description_input")
                )

                ExposedDropdownMenuBox(
                    expanded = showCategoryMenu,
                    onExpandedChange = { showCategoryMenu = it }
                ) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showCategoryMenu) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = showCategoryMenu,
                        onDismissRequest = { showCategoryMenu = false }
                    ) {
                        categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = {
                                    category = cat
                                    showCategoryMenu = false
                                }
                            )
                        }
                    }
                }

                // Pacing
                Text("Course Pacing", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = pacing == "self-paced",
                        onClick = { pacing = "self-paced" },
                        label = { Text("Self-Paced") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = pacing == "instructor-led",
                        onClick = { pacing = "instructor-led" },
                        label = { Text("Instructor-Led") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                }
            }

            // Pricing & Funding Model
            SectionCard(title = "Tuition & Funding") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = fundingModel == "tuition",
                        onClick = { fundingModel = "tuition" },
                        label = { Text("Tuition / Free") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = fundingModel == "donations_sponsorships",
                        onClick = { fundingModel = "donations_sponsorships" },
                        label = { Text("Sponsored") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                }

                if (fundingModel == "tuition") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = priceText,
                            onValueChange = { priceText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = { Text("Price (0 = Free)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        ExposedDropdownMenuBox(
                            expanded = showCurrencyMenu,
                            onExpandedChange = { showCurrencyMenu = it },
                            modifier = Modifier.weight(0.75f)
                        ) {
                            OutlinedTextField(
                                value = currency,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Currency") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showCurrencyMenu) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor()
                            )
                            ExposedDropdownMenu(
                                expanded = showCurrencyMenu,
                                onDismissRequest = { showCurrencyMenu = false }
                            ) {
                                currencies.forEach { cur ->
                                    DropdownMenuItem(
                                        text = { Text(cur) },
                                        onClick = {
                                            currency = cur
                                            showCurrencyMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Donation/sponsorship funded courses are free to enroll for students.",
                        fontSize = 12.sp,
                        color = BackpackStatusGreen
                    )
                }
            }

            // Duration, Intake & Credential
            SectionCard(title = "Schedule & Qualification") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = durationWeeksText,
                        onValueChange = { durationWeeksText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Duration (Weeks)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = totalHoursText,
                        onValueChange = { totalHoursText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Total Hours") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = language,
                    onValueChange = { language = it },
                    label = { Text("Language") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = sessionName,
                    onValueChange = { sessionName = it },
                    label = { Text("Intake Session Name (Optional)") },
                    placeholder = { Text("e.g., Fall 2026 Cohort") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = qualificationTitle,
                        onValueChange = { qualificationTitle = it },
                        label = { Text("Qualification Title") },
                        placeholder = { Text("e.g., Data Analyst") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    ExposedDropdownMenuBox(
                        expanded = showQualMenu,
                        onExpandedChange = { showQualMenu = it },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = qualificationType,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Type") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showQualMenu) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = showQualMenu,
                            onDismissRequest = { showQualMenu = false }
                        ) {
                            qualificationTypes.forEach { q ->
                                DropdownMenuItem(
                                    text = { Text(q) },
                                    onClick = {
                                        qualificationType = q
                                        showQualMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = requirements,
                    onValueChange = { requirements = it },
                    label = { Text("Student Prerequisites (Optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = coverImageUrl,
                    onValueChange = { coverImageUrl = it },
                    label = { Text("Cover Image URL (Optional)") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    if (title.trim().isBlank()) {
                        validationError = "Please enter a course title."
                        return@Button
                    }
                    if (description.trim().isBlank()) {
                        validationError = "Please enter a course description."
                        return@Button
                    }
                    coursesViewModel.createCourse(
                        targetOrgUid = resolvedTargetUid,
                        title = title,
                        subtitle = subtitle,
                        description = description,
                        category = category,
                        pacing = pacing,
                        price = priceText.toDoubleOrNull() ?: 0.0,
                        currency = currency,
                        fundingModel = fundingModel,
                        durationWeeks = durationWeeksText.toIntOrNull(),
                        totalHours = totalHoursText.toIntOrNull(),
                        language = language,
                        qualificationTitle = qualificationTitle,
                        qualificationType = if (qualificationType == "None") "" else qualificationType,
                        sessionName = sessionName,
                        requirements = requirements,
                        coverImageUrl = coverImageUrl,
                        onSuccess = { onCourseCreated() }
                    )
                },
                enabled = !isSubmitting,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("add_course_submit_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Publishing Course...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.Publish, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isOrgUser) "Publish Course" else "Submit Course",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = BackpackPrimaryBlue
            )
            content()
        }
    }
}
