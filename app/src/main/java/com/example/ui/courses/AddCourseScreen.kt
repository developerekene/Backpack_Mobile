package com.example.ui.courses

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.OrgMember
import com.example.data.model.Organization
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full Web-parity Add Course wizard matching `src/ui/pages/CourseUpload.tsx` -> `AppContext.addCourse`.
 * Supports:
 * - Student role gate (Instructors & Organizations only)
 * - Scoped multi-draft persistence per (user, sponsoring organization)
 * - 3-step guided creation:
 *   1. Course Essentials, Cover Upload, Funding Model, Tuition/Payment Terms & Intake Admissions
 *   2. Delivery Pacing, Schedule, Instructor Profile, Credentials, Objectives, Prerequisites, Required Docs & FAQs
 *   3. Module -> Section -> Lecture Curriculum Builder & Publish Review
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddCourseScreen(
    coursesViewModel: CoursesViewModel,
    userProfile: UserProfile?,
    organizations: List<Organization>,
    orgMembers: List<OrgMember> = emptyList(),
    onNavigateBack: () -> Unit,
    onCourseCreated: () -> Unit = onNavigateBack
) {
    val isSubmitting by coursesViewModel.isSubmitting.collectAsStateWithLifecycle()
    val feedback by coursesViewModel.actionFeedback.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val uid = userProfile?.userId.orEmpty()
    val userEmailLower = userProfile?.email?.trim()?.lowercase().orEmpty()
    val role = userProfile?.userRole ?: UserRole.STUDENT
    val isOrgUser = role == UserRole.ORGANISATION
    val isStudentUser = role == UserRole.STUDENT

    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        coursesViewModel.clearFeedback()
    }

    BackHandler { onNavigateBack() }

    // Exact Web CourseUpload.tsx Student Role Gate
    if (isStudentUser) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Add Course", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("add_course_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = BackpackPrimaryBlue,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Instructors & Organizations Only",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Course publishing is available to Instructor and Organization accounts. Switch your role in Account Settings on Backpack to publish courses.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp
                        )
                        Button(
                            onClick = onNavigateBack,
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Go Back", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        return
    }

    // Resolve eligible target organizations (owned OR affiliated via orgMembers, matching Web CourseUpload.tsx)
    val availableOrgs = remember(organizations, orgMembers, userProfile, uid, userEmailLower) {
        val memberOrgIds = orgMembers
            .filter { m ->
                val isMe = m.userId == uid || m.id == uid ||
                    (userEmailLower.isNotBlank() && m.email.trim().lowercase() == userEmailLower)
                isMe && !m.status.equals("rejected", ignoreCase = true)
            }
            .map { it.orgId.removePrefix("org_") }
            .filter { it.isNotBlank() }
            .toSet()

        val matched = organizations.filter { org ->
            val rawId = org.id.removePrefix("org_")
            val profileOrgRaw = userProfile?.orgId?.removePrefix("org_").orEmpty()
            org.ownerId == uid ||
                org.id == uid ||
                rawId == uid ||
                (profileOrgRaw.isNotBlank() && (rawId == profileOrgRaw || org.ownerId == profileOrgRaw)) ||
                rawId in memberOrgIds ||
                org.ownerId in memberOrgIds
        }.distinctBy { it.ownerId.ifBlank { it.id } }

        if (matched.isNotEmpty()) {
            matched
        } else if (uid.isNotBlank()) {
            listOf(
                Organization(
                    id = userProfile?.orgId?.ifBlank { null } ?: uid,
                    ownerId = uid,
                    name = userProfile?.institutionName?.ifBlank { null }
                        ?: userProfile?.name?.ifBlank { null }
                        ?: "My Institution",
                    baseCurrency = userProfile?.baseCurrency?.ifBlank { null } ?: "NGN"
                )
            )
        } else {
            emptyList()
        }
    }

    var selectedOrgIndex by remember { mutableIntStateOf(0) }
    val selectedOrg = availableOrgs.getOrNull(selectedOrgIndex.coerceIn(0, (availableOrgs.size - 1).coerceAtLeast(0)))
    val resolvedTargetUid = remember(selectedOrg, uid) {
        selectedOrg?.ownerId?.ifBlank { null }
            ?: selectedOrg?.id?.removePrefix("org_")?.ifBlank { null }
            ?: uid
    }
    val resolvedOrgId = remember(selectedOrg, resolvedTargetUid) {
        selectedOrg?.id?.ifBlank { null } ?: resolvedTargetUid
    }

    // Instructors belonging to selected organization (for Organization Admin assignment picker)
    val availableOrgInstructors = remember(orgMembers, selectedOrg, resolvedTargetUid) {
        val orgKeys = setOfNotNull(
            selectedOrg?.id?.takeIf { it.isNotBlank() },
            selectedOrg?.ownerId?.takeIf { it.isNotBlank() },
            selectedOrg?.id?.removePrefix("org_")?.takeIf { it.isNotBlank() },
            resolvedTargetUid.takeIf { it.isNotBlank() }
        )
        orgMembers.filter { m ->
            val mOrgRaw = m.orgId.removePrefix("org_")
            (m.orgId in orgKeys || mOrgRaw in orgKeys) &&
                (m.role.equals("instructor", ignoreCase = true) || m.role.equals("admin", ignoreCase = true)) &&
                !m.status.equals("rejected", ignoreCase = true)
        }.distinctBy { it.userId?.ifBlank { null } ?: it.email.ifBlank { it.id } }
    }

    // Wizard step (1..3)
    var currentStep by remember { mutableIntStateOf(1) }
    val scrollState = rememberScrollState()

    // Multi-draft state
    var activeDraftId by remember(uid, resolvedTargetUid) {
        mutableStateOf(ScopedCourseDraftStore.createFreshDraftId())
    }
    var savedDrafts by remember { mutableStateOf<List<ScopedCourseDraftSummary>>(emptyList()) }
    var showDraftsSheet by remember { mutableStateOf(false) }
    var lastSavedAtMs by remember { mutableLongStateOf(0L) }

    // Step 1 fields
    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var whyItMatters by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var coverImageUrl by remember { mutableStateOf("") }
    var fundingModel by remember { mutableStateOf("direct_tuition") } // "direct_tuition" | "donations_sponsorships"
    var priceText by remember { mutableStateOf("0") }
    var tuitionCostText by remember { mutableStateOf("0") }
    var currency by remember(selectedOrg) {
        mutableStateOf(selectedOrg?.baseCurrency?.ifBlank { null } ?: userProfile?.baseCurrency?.ifBlank { null } ?: "NGN")
    }
    var allowPayInFull by remember { mutableStateOf(true) }
    var allowInstallments by remember { mutableStateOf(true) }
    var installmentInterval by remember { mutableStateOf("monthly") }
    var customMilestonesText by remember { mutableStateOf("") }
    val defaultAcademicSession = remember {
        val y = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        "$y/${y + 1} Academic Session"
    }
    var admissionStatus by remember { mutableStateOf("open") }
    var sessionName by remember { mutableStateOf(defaultAcademicSession) }
    var applicationDeadline by remember { mutableStateOf("") }
    var examAttendanceGateEnabled by remember { mutableStateOf(false) }
    var minAttendanceForExamText by remember { mutableStateOf("75") }

    // Step 2 fields
    var pacing by remember { mutableStateOf("blended") } // "self-paced" | "live-online" | "blended"
    var durationWeeks by remember { mutableStateOf("8 Weeks") }
    var timeCommitment by remember { mutableStateOf("4-6 hrs/week") }
    var totalHours by remember { mutableStateOf("32") }
    var language by remember { mutableStateOf("English") }
    var subtitlesText by remember { mutableStateOf("English [CC]") }
    var accessDuration by remember { mutableStateOf("Lifetime Access") }
    var studentRemovalOnGraduation by remember { mutableStateOf(false) }
    var selectedInstructorId by remember {
        mutableStateOf(if (!isOrgUser) uid else "")
    }
    var instructorName by remember {
        mutableStateOf(if (!isOrgUser) userProfile?.name?.ifBlank { userProfile.displayName }.orEmpty() else "")
    }
    var instructorTitle by remember { mutableStateOf("") }
    var instructorBio by remember { mutableStateOf("") }
    var qualificationType by remember { mutableStateOf("certificate") }
    var customQualificationText by remember { mutableStateOf("") }
    var qualificationTitle by remember { mutableStateOf("") }
    var certificationDetails by remember { mutableStateOf("") }
    var refundPolicy by remember { mutableStateOf("") }
    var learningObjectives by remember { mutableStateOf(listOf("")) }
    var prerequisites by remember { mutableStateOf(listOf("")) }
    var requiredDocuments by remember { mutableStateOf(listOf<String>()) }
    var faqs by remember { mutableStateOf(listOf<CourseFaqDraft>()) }

    // Step 3 fields
    var modules by remember {
        mutableStateOf(
            listOf(
                CourseModuleDraft(
                    title = "Module 1: Introduction",
                    sections = listOf(
                        CourseSectionDraft(
                            title = "Getting Started",
                            items = listOf(CourseLectureDraft(title = "Welcome & Course Overview"))
                        )
                    )
                )
            )
        )
    }

    var validationError by remember { mutableStateOf<String?>(null) }

    val categories = listOf(
        "General", "Technology & Coding", "Business & Finance", "Science & Engineering",
        "Arts & Humanities", "Health & Medicine", "Vocational & Trades", "Languages",
        "Design & Media", "Leadership & Education"
    )
    val currencies = listOf("NGN", "USD", "GBP", "EUR", "KES", "ZAR", "GHS", "CAD")
    val qualificationTypes = listOf(
        "certificate" to "Certificate",
        "diploma" to "Diploma",
        "degree" to "Degree",
        "badge" to "Digital Badge",
        "custom" to "Custom Qualification",
        "none" to "None"
    )
    val accessDurations = listOf("Lifetime Access", "1 Year Access", "6 Months Access", "Session Duration Only")

    fun resetFormToBlank(freshDraftId: String = ScopedCourseDraftStore.createFreshDraftId()) {
        activeDraftId = freshDraftId
        currentStep = 1
        title = ""
        subtitle = ""
        description = ""
        whyItMatters = ""
        category = "General"
        coverImageUrl = ""
        fundingModel = "direct_tuition"
        priceText = "0"
        tuitionCostText = "0"
        allowPayInFull = true
        allowInstallments = true
        installmentInterval = "monthly"
        customMilestonesText = ""
        admissionStatus = "open"
        sessionName = defaultAcademicSession
        applicationDeadline = ""
        examAttendanceGateEnabled = false
        minAttendanceForExamText = "75"
        pacing = "blended"
        durationWeeks = "8 Weeks"
        timeCommitment = "4-6 hrs/week"
        totalHours = "32"
        language = "English"
        subtitlesText = "English [CC]"
        accessDuration = "Lifetime Access"
        studentRemovalOnGraduation = false
        selectedInstructorId = if (!isOrgUser) uid else ""
        instructorName = if (!isOrgUser) userProfile?.name?.ifBlank { userProfile.displayName }.orEmpty() else ""
        instructorTitle = ""
        instructorBio = ""
        qualificationType = "certificate"
        customQualificationText = ""
        qualificationTitle = ""
        certificationDetails = ""
        refundPolicy = ""
        learningObjectives = listOf("")
        prerequisites = listOf("")
        requiredDocuments = emptyList()
        faqs = emptyList()
        modules = listOf(
            CourseModuleDraft(
                title = "Module 1: Introduction",
                sections = listOf(
                    CourseSectionDraft(
                        title = "Getting Started",
                        items = listOf(CourseLectureDraft(title = "Welcome & Course Overview"))
                    )
                )
            )
        )
        validationError = null
        lastSavedAtMs = 0L
    }

    fun applyDraft(summary: ScopedCourseDraftSummary) {
        val obj = summary.data
        activeDraftId = summary.draftId
        title = obj.optString("title")
        subtitle = obj.optString("subtitle")
        description = obj.optString("description")
        whyItMatters = obj.optString("whyItMatters")
        obj.optString("category").takeIf { it.isNotBlank() }?.let { category = it }
        coverImageUrl = obj.optString("coverImageUrl")
        obj.optString("fundingModel").takeIf { it.isNotBlank() }?.let { fundingModel = it }
        obj.optString("priceText").takeIf { it.isNotBlank() }?.let { priceText = it }
        obj.optString("tuitionCostText").takeIf { it.isNotBlank() }?.let { tuitionCostText = it }
        obj.optString("currency").takeIf { it.isNotBlank() }?.let { currency = it }
        allowPayInFull = obj.optBoolean("allowPayInFull", true)
        allowInstallments = obj.optBoolean("allowInstallments", true)
        obj.optString("installmentInterval").takeIf { it.isNotBlank() }?.let { installmentInterval = it }
        customMilestonesText = obj.optString("customMilestonesText")
        obj.optString("admissionStatus").takeIf { it.isNotBlank() }?.let { admissionStatus = it }
        sessionName = obj.optString("sessionName").ifBlank { defaultAcademicSession }
        applicationDeadline = obj.optString("applicationDeadline")
        examAttendanceGateEnabled = obj.optBoolean("examAttendanceGateEnabled", false)
        minAttendanceForExamText = obj.optString("minAttendanceForExamText").ifBlank { "75" }
        obj.optString("pacing").takeIf { it.isNotBlank() }?.let { pacing = it }
        obj.optString("durationWeeks").takeIf { it.isNotBlank() }?.let { durationWeeks = it }
        timeCommitment = obj.optString("timeCommitment")
        totalHours = obj.optString("totalHours")
        obj.optString("language").takeIf { it.isNotBlank() }?.let { language = it }
        subtitlesText = obj.optString("subtitlesText")
        obj.optString("accessDuration").takeIf { it.isNotBlank() }?.let { accessDuration = it }
        studentRemovalOnGraduation = obj.optBoolean("studentRemovalOnGraduation", false)
        selectedInstructorId = obj.optString("selectedInstructorId")
        instructorName = obj.optString("instructorName")
        instructorTitle = obj.optString("instructorTitle")
        instructorBio = obj.optString("instructorBio")
        obj.optString("qualificationType").takeIf { it.isNotBlank() }?.let { qualificationType = it }
        customQualificationText = obj.optString("customQualificationText")
        qualificationTitle = obj.optString("qualificationTitle")
        certificationDetails = obj.optString("certificationDetails")
        refundPolicy = obj.optString("refundPolicy")
        val objs = ScopedCourseDraftStore.parseStringList(obj.optJSONArray("learningObjectives"))
        learningObjectives = if (objs.isNotEmpty()) objs else listOf("")
        val prereqs = ScopedCourseDraftStore.parseStringList(obj.optJSONArray("prerequisites"))
        prerequisites = if (prereqs.isNotEmpty()) prereqs else listOf("")
        requiredDocuments = ScopedCourseDraftStore.parseStringList(obj.optJSONArray("requiredDocuments"))
        faqs = ScopedCourseDraftStore.parseFaqs(obj.optJSONArray("faqs"))
        val parsedMods = ScopedCourseDraftStore.parseModules(obj.optJSONArray("modules"))
        if (parsedMods.isNotEmpty()) modules = parsedMods
        lastSavedAtMs = summary.updatedAt
        validationError = null
    }

    // Load scoped drafts when user/org changes & restore most recent draft
    LaunchedEffect(uid, resolvedTargetUid) {
        val list = ScopedCourseDraftStore.listDrafts(context, uid, resolvedTargetUid)
        savedDrafts = list
        val latest = list.firstOrNull()
        if (latest != null) {
            applyDraft(latest)
        }
    }

    // Auto-save active draft on changes
    LaunchedEffect(
        uid, resolvedTargetUid, activeDraftId,
        title, subtitle, description, whyItMatters, category, coverImageUrl,
        fundingModel, priceText, tuitionCostText, currency, allowPayInFull, allowInstallments,
        installmentInterval, customMilestonesText, admissionStatus, sessionName, applicationDeadline,
        examAttendanceGateEnabled, minAttendanceForExamText,
        pacing, durationWeeks, timeCommitment, totalHours, language, subtitlesText,
        accessDuration, studentRemovalOnGraduation, selectedInstructorId, instructorName,
        instructorTitle, instructorBio, qualificationType, customQualificationText, qualificationTitle, certificationDetails,
        refundPolicy, learningObjectives, prerequisites, requiredDocuments, faqs, modules
    ) {
        val hasMeaningfulData = title.isNotBlank() || description.isNotBlank() || subtitle.isNotBlank() ||
            whyItMatters.isNotBlank() || coverImageUrl.isNotBlank()
        if (hasMeaningfulData) {
            val json = JSONObject().apply {
                put("title", title)
                put("subtitle", subtitle)
                put("description", description)
                put("whyItMatters", whyItMatters)
                put("category", category)
                put("coverImageUrl", coverImageUrl)
                put("fundingModel", fundingModel)
                put("priceText", priceText)
                put("tuitionCostText", tuitionCostText)
                put("currency", currency)
                put("allowPayInFull", allowPayInFull)
                put("allowInstallments", allowInstallments)
                put("installmentInterval", installmentInterval)
                put("customMilestonesText", customMilestonesText)
                put("admissionStatus", admissionStatus)
                put("sessionName", sessionName)
                put("applicationDeadline", applicationDeadline)
                put("examAttendanceGateEnabled", examAttendanceGateEnabled)
                put("minAttendanceForExamText", minAttendanceForExamText)
                put("pacing", pacing)
                put("durationWeeks", durationWeeks)
                put("timeCommitment", timeCommitment)
                put("totalHours", totalHours)
                put("language", language)
                put("subtitlesText", subtitlesText)
                put("accessDuration", accessDuration)
                put("studentRemovalOnGraduation", studentRemovalOnGraduation)
                put("selectedInstructorId", selectedInstructorId)
                put("instructorName", instructorName)
                put("instructorTitle", instructorTitle)
                put("instructorBio", instructorBio)
                put("qualificationType", qualificationType)
                put("customQualificationText", customQualificationText)
                put("qualificationTitle", qualificationTitle)
                put("certificationDetails", certificationDetails)
                put("refundPolicy", refundPolicy)
                put("learningObjectives", ScopedCourseDraftStore.stringListToJsonArray(learningObjectives))
                put("prerequisites", ScopedCourseDraftStore.stringListToJsonArray(prerequisites))
                put("requiredDocuments", ScopedCourseDraftStore.stringListToJsonArray(requiredDocuments))
                put("faqs", ScopedCourseDraftStore.faqsToJsonArray(faqs))
                put("modules", ScopedCourseDraftStore.modulesToJsonArray(modules))
            }
            ScopedCourseDraftStore.saveDraft(context, uid, resolvedTargetUid, activeDraftId, json)
            lastSavedAtMs = System.currentTimeMillis()
            savedDrafts = ScopedCourseDraftStore.listDrafts(context, uid, resolvedTargetUid)
        }
    }

    // Zero-permission Android Photo Picker for Cover Image upload
    val coverPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coursesViewModel.uploadCourseMedia(uri) { uploadedUrl ->
                if (!uploadedUrl.isNullOrBlank()) {
                    coverImageUrl = uploadedUrl
                }
            }
        }
    }

    var showOrgMenu by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showCurrencyMenu by remember { mutableStateOf(false) }
    var showQualMenu by remember { mutableStateOf(false) }
    var showAccessMenu by remember { mutableStateOf(false) }
    var showInstructorMenu by remember { mutableStateOf(false) }

    LaunchedEffect(currentStep) {
        scrollState.animateScrollTo(0)
    }

    fun validateStep1(): Boolean {
        if (title.trim().isBlank()) {
            validationError = "Please enter a course title."
            return false
        }
        if (description.trim().isBlank()) {
            validationError = "Please enter a course description."
            return false
        }
        validationError = null
        return true
    }

    fun submitCourse() {
        if (!validateStep1()) {
            currentStep = 1
            return
        }
        val cleanObjectives = learningObjectives.map { it.trim() }.filter { it.isNotBlank() }
        val cleanPrereqs = prerequisites.map { it.trim() }.filter { it.isNotBlank() }
        val cleanDocs = requiredDocuments.map { it.trim() }.filter { it.isNotBlank() }
        val cleanFaqs = faqs.filter { it.question.isNotBlank() || it.answer.isNotBlank() }
        val cleanSubs = subtitlesText.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val finalPrice = if (fundingModel == "donations_sponsorships") 0.0 else (priceText.toDoubleOrNull() ?: 0.0)
        val finalTuitionCost = if (fundingModel == "donations_sponsorships") {
            tuitionCostText.toDoubleOrNull() ?: 0.0
        } else finalPrice

        val payload = CourseCreationPayload(
            targetOrgUid = resolvedTargetUid,
            orgId = resolvedOrgId,
            title = title.trim(),
            subtitle = subtitle.trim(),
            whyItMatters = whyItMatters.trim(),
            description = description.trim(),
            category = category,
            coverImageUrl = coverImageUrl.trim(),
            fundingModel = fundingModel,
            price = finalPrice,
            tuitionCostPerStudent = finalTuitionCost,
            currency = currency,
            allowPayInFull = allowPayInFull,
            allowInstallments = allowInstallments,
            installmentInterval = installmentInterval,
            customMilestonesText = customMilestonesText.trim(),
            pacing = pacing,
            durationWeeks = durationWeeks.trim(),
            timeCommitment = timeCommitment.trim(),
            totalHours = totalHours.trim(),
            language = language.trim().ifBlank { "English" },
            subtitles = cleanSubs,
            accessDuration = accessDuration,
            studentRemovalOnGraduation = studentRemovalOnGraduation,
            qualificationTitle = qualificationTitle.trim(),
            qualificationType = when (qualificationType) {
                "none" -> ""
                "custom" -> customQualificationText.trim().takeIf { it.isNotBlank() }?.let { "custom:$it" } ?: ""
                else -> qualificationType
            },
            certificationDetails = certificationDetails.trim(),
            refundPolicy = refundPolicy.trim(),
            instructorId = selectedInstructorId.ifBlank { null },
            instructorName = instructorName.trim(),
            instructorTitle = instructorTitle.trim(),
            instructorBio = instructorBio.trim(),
            learningObjectives = cleanObjectives,
            prerequisites = cleanPrereqs,
            requiredDocuments = cleanDocs,
            faqs = cleanFaqs,
            admissionStatus = admissionStatus,
            sessionName = sessionName.trim(),
            applicationDeadline = applicationDeadline.trim(),
            examAttendanceGateEnabled = examAttendanceGateEnabled,
            minAttendanceForExamPercent = (minAttendanceForExamText.toIntOrNull() ?: 75).coerceIn(1, 100),
            modules = modules
        )

        coursesViewModel.createCourse(
            payload = payload,
            onSuccess = {
                ScopedCourseDraftStore.deleteDraft(context, uid, resolvedTargetUid, activeDraftId)
                onCourseCreated()
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Add Course", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            text = "Step $currentStep of 3 • ${
                                when (currentStep) {
                                    1 -> "Essentials & Pricing"
                                    2 -> "Details & Instructor"
                                    else -> "Curriculum & Publish"
                                }
                            }",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (currentStep > 1) currentStep-- else onNavigateBack()
                        },
                        modifier = Modifier.testTag("add_course_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { showDraftsSheet = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("add_course_drafts_btn")
                    ) {
                        Icon(Icons.Default.Drafts, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Drafts (${savedDrafts.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentStep > 1) {
                        OutlinedButton(
                            onClick = { currentStep-- },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.42f)
                                .heightIn(min = 50.dp)
                                .testTag("add_course_prev_step_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Previous", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (currentStep < 3) {
                        Button(
                            onClick = {
                                if (currentStep == 1 && !validateStep1()) return@Button
                                currentStep++
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("add_course_next_step_btn")
                        ) {
                            Text(
                                text = if (currentStep == 1) "Next: Details & Instructor" else "Next: Build Curriculum",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    } else {
                        Button(
                            onClick = { submitCourse() },
                            enabled = !isSubmitting,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("add_course_submit_button")
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Submitting...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Publish, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isOrgUser) "Publish Course" else "Submit Course",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 3-Step Interactive Progress Header (exact Web CourseUpload.tsx step bar)
            StepIndicatorRow(
                currentStep = currentStep,
                onSelectStep = { target ->
                    if (target == 1 || validateStep1()) {
                        currentStep = target
                    }
                }
            )

            // Auto-save indicator strip
            if (lastSavedAtMs > 0L) {
                Surface(
                    color = BackpackPrimaryBlue.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.CloudDone,
                                contentDescription = null,
                                tint = BackpackPrimaryBlue,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Draft auto-saved locally",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BackpackPrimaryBlue
                            )
                        }
                        TextButton(
                            onClick = { resetFormToBlank() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("New Draft", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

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

            when (currentStep) {
                1 -> {
                    // STEP 1: Sponsoring Org, Core Essentials, Cover Image, Funding & Pricing, Admissions
                    if (availableOrgs.isNotEmpty()) {
                        CourseSectionCard(title = "Sponsoring Organization") {
                            if (availableOrgs.size == 1) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Apartment, contentDescription = null, tint = BackpackPrimaryBlue)
                                    Text(
                                        text = selectedOrg?.name ?: "My Institution",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                }
                            } else {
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
                    }

                    CourseSectionCard(title = "Course Essentials") {
                        OutlinedTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                validationError = null
                            },
                            label = { Text("Course Title *") },
                            placeholder = { Text("e.g., Full-Stack Web Development") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_course_title_input")
                        )

                        OutlinedTextField(
                            value = subtitle,
                            onValueChange = { subtitle = it },
                            label = { Text("Course Subtitle") },
                            placeholder = { Text("Concise hook shown beneath the course title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = description,
                            onValueChange = {
                                description = it
                                validationError = null
                            },
                            label = { Text("Full Course Description *") },
                            placeholder = { Text("Overview of topics, methodology, and student transformation...") },
                            minLines = 3,
                            maxLines = 7,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_course_description_input")
                        )

                        OutlinedTextField(
                            value = whyItMatters,
                            onValueChange = { whyItMatters = it },
                            label = { Text("Why This Course Matters (Optional)") },
                            placeholder = { Text("Career impact, industry demand, or real-world relevance") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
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
                    }

                    // Cover Image (Photo Picker + URL + Live Preview)
                    CourseSectionCard(title = "Course Cover Image") {
                        if (coverImageUrl.isNotBlank()) {
                            BackpackImagePreview(
                                imageUrl = coverImageUrl,
                                contentDescription = "Course cover preview",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    coverPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isSubmitting,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("add_course_upload_cover_btn")
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isSubmitting) "Uploading..." else "Choose Cover Photo", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            }
                            if (coverImageUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { coverImageUrl = "" },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove cover", tint = BackpackStatusRed)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = coverImageUrl,
                            onValueChange = { coverImageUrl = it },
                            label = { Text("Or Paste Cover Image URL") },
                            placeholder = { Text("https://...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Funding Model, Tuition & Payment Terms
                    CourseSectionCard(title = "Funding Model & Tuition") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FilterChip(
                                selected = fundingModel == "direct_tuition",
                                onClick = { fundingModel = "direct_tuition" },
                                label = { Text("Direct Tuition / Free", fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = fundingModel == "donations_sponsorships",
                                onClick = { fundingModel = "donations_sponsorships" },
                                label = { Text("Sponsored / Donations", fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            if (fundingModel == "direct_tuition") {
                                OutlinedTextField(
                                    value = priceText,
                                    onValueChange = { priceText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("Tuition Fee (0 = Free)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1.2f)
                                )
                            } else {
                                OutlinedTextField(
                                    value = tuitionCostText,
                                    onValueChange = { tuitionCostText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("Sponsor Cost / Seat") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1.2f)
                                )
                            }
                            ExposedDropdownMenuBox(
                                expanded = showCurrencyMenu,
                                onExpandedChange = { showCurrencyMenu = it },
                                modifier = Modifier.weight(0.8f)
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

                        if (fundingModel == "donations_sponsorships") {
                            Text(
                                text = "Sponsored courses are free for students to enroll. Donors/sponsors can fund seats based on the seat cost above.",
                                fontSize = 12.sp,
                                color = BackpackStatusGreen,
                                lineHeight = 17.sp
                            )
                        } else if ((priceText.toDoubleOrNull() ?: 0.0) > 0.0) {
                            Text(
                                text = "Allowed Payment Terms",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                FilterChip(
                                    selected = allowPayInFull,
                                    onClick = { allowPayInFull = !allowPayInFull },
                                    label = { Text("Pay in Full", fontSize = 12.sp) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                )
                                FilterChip(
                                    selected = allowInstallments,
                                    onClick = { allowInstallments = !allowInstallments },
                                    label = { Text("Installments", fontSize = 12.sp) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                )
                            }
                            if (allowInstallments) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf("weekly" to "Weekly", "monthly" to "Monthly", "custom" to "Custom").forEach { (key, label) ->
                                        FilterChip(
                                            selected = installmentInterval == key,
                                            onClick = { installmentInterval = key },
                                            label = { Text(label, fontSize = 11.sp) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        )
                                    }
                                }
                                if (installmentInterval == "custom") {
                                    OutlinedTextField(
                                        value = customMilestonesText,
                                        onValueChange = { customMilestonesText = it },
                                        label = { Text("Custom Payment Milestones") },
                                        placeholder = { Text("e.g., 50% on enrollment, 50% mid-term") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    // Initial Admissions & Intake Session
                    CourseSectionCard(title = "Admissions & Intake Session") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FilterChip(
                                selected = admissionStatus == "open",
                                onClick = { admissionStatus = "open" },
                                label = { Text("Open Admission", fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = admissionStatus == "closed",
                                onClick = { admissionStatus = "closed" },
                                label = { Text("Closed / Waitlist", fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                        }
                        OutlinedTextField(
                            value = sessionName,
                            onValueChange = { sessionName = it },
                            label = { Text("Intake Session Name") },
                            placeholder = { Text("e.g., Fall 2026 Cohort") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = applicationDeadline,
                            onValueChange = { applicationDeadline = it },
                            label = { Text("Application Deadline (Optional)") },
                            placeholder = { Text("YYYY-MM-DD") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                2 -> {
                    // STEP 2: Pacing, Schedule, Instructor, Credentials, Lists & FAQs
                    CourseSectionCard(title = "Delivery Mode & Schedule") {
                        Text(
                            text = "Course Pacing",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(
                                "self-paced" to "Self-Paced",
                                "live-online" to "Live Online",
                                "blended" to "Blended"
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = pacing == key,
                                    onClick = { pacing = key },
                                    label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = durationWeeks,
                                onValueChange = { durationWeeks = it },
                                label = { Text("Duration") },
                                placeholder = { Text("8 Weeks") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = totalHours,
                                onValueChange = { totalHours = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Total Hours") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedTextField(
                            value = timeCommitment,
                            onValueChange = { timeCommitment = it },
                            label = { Text("Weekly Time Commitment") },
                            placeholder = { Text("e.g., 4-6 hrs/week") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = language,
                                onValueChange = { language = it },
                                label = { Text("Primary Language") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = subtitlesText,
                                onValueChange = { subtitlesText = it },
                                label = { Text("Subtitles (comma-sep)") },
                                placeholder = { Text("English, French") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        ExposedDropdownMenuBox(
                            expanded = showAccessMenu,
                            onExpandedChange = { showAccessMenu = it }
                        ) {
                            OutlinedTextField(
                                value = accessDuration,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Course Access Duration") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showAccessMenu) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor()
                            )
                            ExposedDropdownMenu(
                                expanded = showAccessMenu,
                                onDismissRequest = { showAccessMenu = false }
                            ) {
                                accessDurations.forEach { dur ->
                                    DropdownMenuItem(
                                        text = { Text(dur) },
                                        onClick = {
                                            accessDuration = dur
                                            showAccessMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Remove Student Access on Graduation", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Students retain certificates even if classroom access ends.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = studentRemovalOnGraduation,
                                onCheckedChange = { studentRemovalOnGraduation = it }
                            )
                        }
                    }

                    // Instructor Profile
                    CourseSectionCard(title = "Lead Instructor Profile") {
                        if (availableOrgInstructors.isNotEmpty()) {
                            ExposedDropdownMenuBox(
                                expanded = showInstructorMenu,
                                onExpandedChange = { showInstructorMenu = it }
                            ) {
                                OutlinedTextField(
                                    value = availableOrgInstructors.firstOrNull {
                                        (it.userId ?: it.id) == selectedInstructorId
                                    }?.name ?: "Assign Organization Instructor (Optional)",
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Organization Instructor") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showInstructorMenu) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor()
                                )
                                ExposedDropdownMenu(
                                    expanded = showInstructorMenu,
                                    onDismissRequest = { showInstructorMenu = false }
                                ) {
                                    availableOrgInstructors.forEach { member ->
                                        DropdownMenuItem(
                                            text = { Text("${member.name} (${member.email})") },
                                            onClick = {
                                                selectedInstructorId = member.userId?.ifBlank { null } ?: member.id
                                                instructorName = member.name
                                                showInstructorMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = instructorName,
                            onValueChange = { instructorName = it },
                            label = { Text("Instructor Display Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = instructorTitle,
                            onValueChange = { instructorTitle = it },
                            label = { Text("Instructor Title / Role") },
                            placeholder = { Text("e.g., Senior Software Architect") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = instructorBio,
                            onValueChange = { instructorBio = it },
                            label = { Text("Instructor Bio (Optional)") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Credentials & Refund Policy
                    CourseSectionCard(title = "Qualification & Policies") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = qualificationTitle,
                                onValueChange = { qualificationTitle = it },
                                label = { Text("Qualification Title") },
                                placeholder = { Text("e.g., Certified Analyst") },
                                singleLine = true,
                                modifier = Modifier.weight(1.2f)
                            )
                            ExposedDropdownMenuBox(
                                expanded = showQualMenu,
                                onExpandedChange = { showQualMenu = it },
                                modifier = Modifier.weight(0.9f)
                            ) {
                                val currentQualLabel = qualificationTypes.firstOrNull { it.first == qualificationType }?.second ?: "Certificate"
                                OutlinedTextField(
                                    value = currentQualLabel,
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
                                    qualificationTypes.forEach { (key, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                qualificationType = key
                                                showQualMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (qualificationType == "custom") {
                            OutlinedTextField(
                                value = customQualificationText,
                                onValueChange = { customQualificationText = it },
                                label = { Text("Custom Qualification Type") },
                                placeholder = { Text("e.g., Executive Fellowship or Professional License") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("add_course_custom_qualification_input")
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Exam Attendance Gate", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Require minimum class attendance before students can sit final exams.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = examAttendanceGateEnabled,
                                onCheckedChange = { examAttendanceGateEnabled = it },
                                modifier = Modifier.testTag("add_course_exam_attendance_gate_switch")
                            )
                        }

                        if (examAttendanceGateEnabled) {
                            OutlinedTextField(
                                value = minAttendanceForExamText,
                                onValueChange = { raw ->
                                    minAttendanceForExamText = raw.filter { it.isDigit() }.take(3)
                                },
                                label = { Text("Minimum Attendance Required (%)") },
                                placeholder = { Text("75") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("add_course_min_attendance_percent_input")
                            )
                        }

                        OutlinedTextField(
                            value = certificationDetails,
                            onValueChange = { certificationDetails = it },
                            label = { Text("Certification Criteria (Optional)") },
                            placeholder = { Text("e.g., Complete 80% of lessons and pass final project") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = refundPolicy,
                            onValueChange = { refundPolicy = it },
                            label = { Text("Refund Policy (Optional)") },
                            placeholder = { Text("e.g., 14-day full refund prior to Week 2") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Dynamic Learning Objectives
                    DynamicStringListCard(
                        title = "What Students Will Learn",
                        placeholder = "e.g., Build and deploy production apps",
                        addLabel = "Add Learning Objective",
                        items = learningObjectives,
                        onItemsChanged = { learningObjectives = it }
                    )

                    // Dynamic Prerequisites
                    DynamicStringListCard(
                        title = "Prerequisites",
                        placeholder = "e.g., Basic familiarity with computers",
                        addLabel = "Add Prerequisite",
                        items = prerequisites,
                        onItemsChanged = { prerequisites = it }
                    )

                    // Dynamic Required Documents
                    DynamicStringListCard(
                        title = "Required Admission Documents (Optional)",
                        placeholder = "e.g., Government ID or Academic Transcript",
                        addLabel = "Add Required Document",
                        items = requiredDocuments,
                        onItemsChanged = { requiredDocuments = it }
                    )

                    // Dynamic FAQs
                    CourseSectionCard(title = "Frequently Asked Questions (Optional)") {
                        faqs.forEachIndexed { idx, faq ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("FAQ ${idx + 1}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        IconButton(onClick = { faqs = faqs.filterNot { it.id == faq.id } }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete FAQ", tint = BackpackStatusRed)
                                        }
                                    }
                                    OutlinedTextField(
                                        value = faq.question,
                                        onValueChange = { q ->
                                            faqs = faqs.map { if (it.id == faq.id) it.copy(question = q) else it }
                                        },
                                        label = { Text("Question") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = faq.answer,
                                        onValueChange = { a ->
                                            faqs = faqs.map { if (it.id == faq.id) it.copy(answer = a) else it }
                                        },
                                        label = { Text("Answer") },
                                        minLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        TextButton(
                            onClick = { faqs = faqs + CourseFaqDraft() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add FAQ", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                else -> {
                    // STEP 3: Curriculum Builder & Review
                    AddCourseCurriculumStep(
                        modules = modules,
                        onModulesChanged = { modules = it },
                        isUploading = isSubmitting,
                        onUploadMedia = { uri, cb -> coursesViewModel.uploadCourseMedia(uri, cb) },
                        courseTitle = title,
                        category = category,
                        fundingModel = fundingModel,
                        priceLabel = if ((priceText.toDoubleOrNull() ?: 0.0) <= 0.0) "Free" else "$currency $priceText",
                        pacing = pacing,
                        orgName = selectedOrg?.name.orEmpty(),
                        instructorName = instructorName
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }

    // Scoped Multi-Drafts Modal Bottom Sheet
    if (showDraftsSheet) {
        ModalBottomSheet(onDismissRequest = { showDraftsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Saved Course Drafts", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    FilledTonalButton(
                        onClick = {
                            resetFormToBlank()
                            showDraftsSheet = false
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New", fontWeight = FontWeight.Bold)
                    }
                }

                if (savedDrafts.isEmpty()) {
                    Text(
                        text = "No drafts saved for this organization yet. Start typing and your progress will auto-save here.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.US) }
                    savedDrafts.forEach { draft ->
                        val isActive = draft.draftId == activeDraftId
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    applyDraft(draft)
                                    showDraftsSheet = false
                                },
                            shape = RoundedCornerShape(12.dp),
                            border = if (isActive) BorderStroke(1.5.dp, BackpackPrimaryBlue) else null,
                            colors = CardDefaults.cardColors(
                                containerColor = if (isActive) BackpackPrimaryBlue.copy(alpha = 0.08f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = draft.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (draft.updatedAt > 0L) "Saved ${fmt.format(Date(draft.updatedAt))}" else "Draft",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        ScopedCourseDraftStore.deleteDraft(context, uid, resolvedTargetUid, draft.draftId)
                                        val remaining = ScopedCourseDraftStore.listDrafts(context, uid, resolvedTargetUid)
                                        savedDrafts = remaining
                                        if (draft.draftId == activeDraftId) {
                                            if (remaining.isNotEmpty()) applyDraft(remaining.first())
                                            else resetFormToBlank()
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete draft", tint = BackpackStatusRed)
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun StepIndicatorRow(
    currentStep: Int,
    onSelectStep: (Int) -> Unit
) {
    val steps = listOf(
        1 to "Essentials",
        2 to "Details",
        3 to "Curriculum"
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        steps.forEach { (stepNum, label) ->
            val isActive = currentStep == stepNum
            val isCompleted = currentStep > stepNum
            Surface(
                onClick = { onSelectStep(stepNum) },
                shape = RoundedCornerShape(12.dp),
                color = when {
                    isActive -> BackpackPrimaryBlue
                    isCompleted -> BackpackStatusGreen.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("add_course_step_$stepNum")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isActive -> Color.White.copy(alpha = 0.25f)
                                    isCompleted -> BackpackStatusGreen
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCompleted) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        } else {
                            Text(
                                text = "$stepNum",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isActive) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isActive -> Color.White
                            isCompleted -> BackpackStatusGreen
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DynamicStringListCard(
    title: String,
    placeholder: String,
    addLabel: String,
    items: List<String>,
    onItemsChanged: (List<String>) -> Unit
) {
    CourseSectionCard(title = title) {
        items.forEachIndexed { idx, text ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { updated ->
                        onItemsChanged(items.toMutableList().apply { this[idx] = updated })
                    },
                    placeholder = { Text(placeholder, fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        onItemsChanged(items.filterIndexed { i, _ -> i != idx })
                    }
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Remove item",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        TextButton(
            onClick = { onItemsChanged(items + "") },
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(addLabel, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

@Composable
private fun CourseSectionCard(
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
