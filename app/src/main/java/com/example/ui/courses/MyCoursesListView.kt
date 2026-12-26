package com.example.ui.courses

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.offline.OfflineArticleItem
import com.example.core.offline.OfflineReadingCache
import com.example.core.preferences.AppPreferencesStore
import com.example.core.ui.BackpackHaptics
import com.example.data.model.*
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import com.example.util.WebPortalLauncher
import java.text.NumberFormat
import java.util.Currency
import kotlin.math.roundToInt

/**
 * Exact 1:1 Web parity My Courses directory (`src/ui/pages/MyCourses.tsx`).
 * Enforces strict role-based course filtering, relationship badges, admission controls
 * (Organization Owner only), and classroom entry gating.
 */
@Composable
fun MyCoursesListView(
    associatedCourses: List<AssociatedCourseItem>,
    organizations: List<Organization>,
    progressByCourse: Map<String, UserProgress>,
    allScheduleEvents: List<ScheduleEvent>,
    userProfile: UserProfile?,
    isSubmitting: Boolean,
    evaluateAccess: (CourseItem) -> CourseAccessEvaluation,
    onToggleAdmission: (CourseItem) -> Unit,
    onOpenCourse: (CourseItem) -> Unit,
    onAddCourse: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val prefsStore = remember(context) { AppPreferencesStore.getInstance(context) }
    val appPrefs by prefsStore.preferences.collectAsStateWithLifecycle()
    val roleCategory = when (userProfile?.userRole) {
        UserRole.ORGANISATION -> "managing"
        UserRole.INSTRUCTOR -> "instructor"
        else -> "student"
    }

    val toggleCourseBookmarkAndOffline: (CourseItem) -> Unit = { course ->
        BackpackHaptics.toggle(view)
        val wasSaved = course.id in appPrefs.bookmarkedCourseIds
        prefsStore.toggleCourseBookmark(course.id)
        if (!wasSaved) {
            val syllabusBody = buildString {
                if (course.description.isNotBlank()) {
                    append(course.description.trim())
                    append("\n\n")
                }
                if (course.modules.isNotEmpty()) {
                    append("COURSE MODULES & LESSONS:\n")
                    course.modules.forEachIndexed { idx, mod ->
                        append("${idx + 1}. ${mod.title}\n")
                        mod.items.forEach { lesson ->
                            append("   • ${lesson.title}\n")
                        }
                    }
                }
            }.ifBlank { "Course outline saved for offline viewing." }
            OfflineReadingCache.saveItem(
                context,
                OfflineArticleItem(
                    id = course.id,
                    type = "course",
                    title = course.title,
                    subtitle = course.instructorName?.ifBlank { null }?.let { "Instructor: $it" }
                        ?: "${course.modules.size} Modules",
                    body = syllabusBody,
                    savedAtMs = System.currentTimeMillis()
                )
            )
        } else {
            OfflineReadingCache.removeItem(context, course.id, "course")
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember(roleCategory) { mutableStateOf("all") }

    val counts = remember(associatedCourses) {
        var enrolled = 0
        var pending = 0
        var teaching = 0
        var managing = 0
        for (item in associatedCourses) {
            when (item.relationship) {
                CourseRelationship.ENROLLED -> enrolled++
                CourseRelationship.TEACHING -> teaching++
                CourseRelationship.MANAGING -> managing++
                CourseRelationship.PENDING_APPROVAL,
                CourseRelationship.PAYMENT_DUE,
                CourseRelationship.INVITED -> pending++
                CourseRelationship.NONE -> Unit
            }
        }
        mapOf(
            "all" to associatedCourses.size,
            "active" to enrolled,
            "pending" to pending,
            "teaching" to teaching,
            "managing" to managing
        )
    }

    val filterTabs = remember(roleCategory, counts) {
        when (roleCategory) {
            "student" -> listOf(
                "all" to "All (${counts["all"] ?: 0})",
                "active" to "Enrolled (${counts["active"] ?: 0})",
                "pending" to "Pending & Invites (${counts["pending"] ?: 0})"
            )
            "instructor" -> listOf(
                "all" to "All (${counts["all"] ?: 0})",
                "teaching" to "Teaching (${counts["teaching"] ?: 0})"
            )
            else -> listOf(
                "all" to "All (${counts["all"] ?: 0})",
                "managing" to "Managed (${counts["managing"] ?: 0})"
            )
        }
    }

    val liveCourseIds = remember(allScheduleEvents) {
        allScheduleEvents
            .filter { LiveClassHelpers.isScheduleEventLiveActive(it) }
            .map { it.courseId }
            .toSet()
    }

    val visibleItems = remember(associatedCourses, activeFilter, searchQuery, organizations) {
        val q = searchQuery.trim().lowercase()
        associatedCourses.filter { item ->
            val matchesFilter = when (activeFilter) {
                "active" -> item.relationship == CourseRelationship.ENROLLED
                "teaching" -> item.relationship == CourseRelationship.TEACHING
                "managing" -> item.relationship == CourseRelationship.MANAGING
                "pending" -> item.relationship == CourseRelationship.PENDING_APPROVAL ||
                    item.relationship == CourseRelationship.PAYMENT_DUE ||
                    item.relationship == CourseRelationship.INVITED
                else -> true
            }
            val orgName = organizations.firstOrNull {
                it.id == item.course.orgId || it.ownerId == item.course.orgId || "org_${it.ownerId}" == item.course.orgId
            }?.name.orEmpty()
            val matchesQuery = q.isBlank() ||
                item.course.title.lowercase().contains(q) ||
                item.course.description.lowercase().contains(q) ||
                (item.course.category?.lowercase()?.contains(q) == true) ||
                orgName.lowercase().contains(q) ||
                (item.course.instructorName?.lowercase()?.contains(q) == true)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("my_courses_card_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "My Courses",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = BackpackPrimaryBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "${associatedCourses.size} ${if (associatedCourses.size == 1) "Course" else "Courses"}",
                                color = BackpackPrimaryBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (roleCategory == "managing" || roleCategory == "instructor") {
                            Button(
                                onClick = onAddCourse,
                                colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("my_courses_add_course_btn")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Course", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Text(
                    text = when (roleCategory) {
                        "managing" -> "Manage your organization's courses, admissions, and classrooms."
                        "instructor" -> "Access and manage the courses you are assigned to teach."
                        else -> "Courses you are enrolled in, invited to, or have applied for."
                    },
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search courses by title, topic, or organization...", fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("my_courses_search_input")
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filterTabs) { (id, label) ->
                    FilterChip(
                        selected = activeFilter == id,
                        onClick = { activeFilter = id },
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BackpackPrimaryBlue,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("courses_filter_$id")
                    )
                }
            }
        }

        if (visibleItems.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching courses found" else "No courses in this view",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Try clearing your search or switching the filter tab.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(visibleItems, key = { it.course.id }) { item ->
                val orgName = organizations.firstOrNull {
                    it.id == item.course.orgId || it.ownerId == item.course.orgId || "org_${it.ownerId}" == item.course.orgId
                }?.name
                val progress = progressByCourse[item.course.id]
                val progressPct = item.course.calculateProgressPercent(progress).roundToInt().coerceIn(0, 100)
                val hasLiveClass = item.course.id in liveCourseIds
                val access = remember(item.course, userProfile) { evaluateAccess(item.course) }

                val isBookmarked = item.course.id in appPrefs.bookmarkedCourseIds
                if (item.relationship == CourseRelationship.MANAGING || item.relationship == CourseRelationship.TEACHING) {
                    InstructorOrOrgCourseCard(
                        item = item,
                        orgName = orgName,
                        hasLiveClass = hasLiveClass,
                        canManageAdmissions = access.canManageAdmissions,
                        isSubmitting = isSubmitting,
                        isBookmarked = isBookmarked,
                        onToggleBookmark = { toggleCourseBookmarkAndOffline(item.course) },
                        onToggleAdmission = { onToggleAdmission(item.course) },
                        onOpenCourse = { onOpenCourse(item.course) }
                    )
                } else {
                    StudentAssociatedCourseCard(
                        item = item,
                        orgName = orgName,
                        progressPct = progressPct,
                        hasLiveClass = hasLiveClass,
                        isBookmarked = isBookmarked,
                        onToggleBookmark = { toggleCourseBookmarkAndOffline(item.course) },
                        onOpenCourse = { onOpenCourse(item.course) },
                        onOpenWebPortal = { path ->
                            WebPortalLauncher.openUrlInBrowser(context, "https://backpack-edu.com$path")
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun InstructorOrOrgCourseCard(
    item: AssociatedCourseItem,
    orgName: String?,
    hasLiveClass: Boolean,
    canManageAdmissions: Boolean,
    isSubmitting: Boolean,
    isBookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    onToggleAdmission: () -> Unit,
    onOpenCourse: () -> Unit
) {
    val course = item.course
    val isOpen = !course.admissionStatus.equals("closed", ignoreCase = true)
    val totalLessons = remember(course.modules) { course.modules.sumOf { it.items.size } }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenCourse)
            .testTag("my_course_card_${course.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CourseCardBannerHeader(
                course = course,
                hasLiveClass = hasLiveClass,
                isBookmarked = isBookmarked,
                onToggleBookmark = onToggleBookmark,
                leftBadges = {
                    Surface(
                        color = if (isOpen) BackpackStatusGreen else BackpackStatusOrange,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (isOpen) "OPEN ADMISSION" else "CLOSED",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    val approvalColor = when (course.approvalStatus) {
                        "approved" -> BackpackStatusGreen
                        "rejected" -> BackpackStatusRed
                        else -> BackpackStatusOrange
                    }
                    Surface(color = approvalColor.copy(alpha = 0.9f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = when (course.approvalStatus) {
                                "approved" -> "APPROVED"
                                "rejected" -> "REJECTED"
                                else -> "PENDING REVIEW"
                            },
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!orgName.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.Apartment, contentDescription = null, tint = BackpackPrimaryBlue, modifier = Modifier.size(14.dp))
                        Text(orgName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = BackpackPrimaryBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Text(
                    text = course.title,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (course.description.isNotBlank()) {
                    Text(
                        text = course.description,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 18.sp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetaIconText(Icons.Default.Layers, "${course.modules.size} Modules")
                    if (totalLessons > 0) MetaIconText(Icons.Default.MenuBook, "$totalLessons Lessons")
                    MetaIconText(Icons.Default.Sell, formatCoursePrice(course.price, course.currency))
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = BackpackPrimaryBlue, modifier = Modifier.size(14.dp))
                        Text(
                            text = "Active Intake: ${course.activeSessionName?.ifBlank { null } ?: "Current Session"}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                // Role-based footer matching Web MyCourses.tsx:
                // Only Organization Owner / Super Admin sees Open/Close Admission toggle!
                // Instructors see "Managed by Organization" / "Independent Course" + View Classroom.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.relationship == CourseRelationship.MANAGING && canManageAdmissions) {
                        OutlinedButton(
                            onClick = onToggleAdmission,
                            enabled = !isSubmitting,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (isOpen) BackpackStatusRed else BackpackStatusGreen
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isOpen) BackpackStatusRed.copy(alpha = 0.45f) else BackpackStatusGreen.copy(alpha = 0.45f)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .testTag("toggle_admission_btn_${course.id}")
                        ) {
                            Text(
                                text = if (isOpen) "Close Admission" else "Open Admission",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Text(
                            text = if (course.orgId.isNotBlank()) "Managed by Organization" else "Independent Course",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Button(
                        onClick = onOpenCourse,
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("enter_course_btn_${course.id}")
                    ) {
                        Text("View Classroom", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.width(5.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentAssociatedCourseCard(
    item: AssociatedCourseItem,
    orgName: String?,
    progressPct: Int,
    hasLiveClass: Boolean,
    isBookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    onOpenCourse: () -> Unit,
    onOpenWebPortal: (String) -> Unit
) {
    val course = item.course
    val isEnrolled = item.relationship == CourseRelationship.ENROLLED
    val isMastered = isEnrolled && progressPct >= 100
    val totalLessons = remember(course.modules) { course.modules.sumOf { it.items.size } }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isEnrolled) Modifier.clickable(onClick = onOpenCourse) else Modifier)
            .testTag("my_course_card_${course.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CourseCardBannerHeader(
                course = course,
                hasLiveClass = isEnrolled && hasLiveClass,
                isBookmarked = isBookmarked,
                onToggleBookmark = onToggleBookmark,
                leftBadges = {
                    val (badgeText, badgeColor) = when (item.relationship) {
                        CourseRelationship.ENROLLED -> if (isMastered) "MASTERED" to BackpackStatusGreen else "ENROLLED" to Color.Black.copy(alpha = 0.5f)
                        CourseRelationship.PENDING_APPROVAL -> "UNDER REVIEW" to BackpackStatusOrange
                        CourseRelationship.PAYMENT_DUE -> "TUITION DUE" to BackpackStatusOrange
                        CourseRelationship.INVITED -> "INVITED" to BackpackPrimaryBlue
                        else -> "COURSE" to Color.Black.copy(alpha = 0.5f)
                    }
                    Surface(color = badgeColor, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = badgeText,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (item.isWaived && isEnrolled) {
                        Surface(color = Color(0xFF0284C7), shape = RoundedCornerShape(8.dp)) {
                            Text(
                                text = "WAIVER",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!orgName.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.Apartment, contentDescription = null, tint = BackpackPrimaryBlue, modifier = Modifier.size(14.dp))
                        Text(orgName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = BackpackPrimaryBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Text(
                    text = course.title,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (course.description.isNotBlank()) {
                    Text(
                        text = course.description,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 18.sp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetaIconText(Icons.Default.Layers, "${course.modules.size} Modules")
                    if (totalLessons > 0) MetaIconText(Icons.Default.MenuBook, "$totalLessons Lessons")
                    if (!course.instructorName.isNullOrBlank()) {
                        MetaIconText(Icons.Default.Person, course.instructorName)
                    }
                }

                if (isEnrolled) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Course Progress", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                            Text(
                                text = "$progressPct% Complete",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isMastered) BackpackStatusGreen else BackpackPrimaryBlue
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (progressPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(6.dp)),
                            color = if (isMastered) BackpackStatusGreen else BackpackPrimaryBlue,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                // Strict Classroom Gate: ONLY ENROLLED students can enter Classroom!
                when (item.relationship) {
                    CourseRelationship.ENROLLED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (course.certificateConfig?.enabled == true) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.WorkspacePremium, contentDescription = null, tint = BackpackStatusOrange, modifier = Modifier.size(15.dp))
                                    Text("Certificate", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                Spacer(modifier = Modifier.width(1.dp))
                            }

                            Button(
                                onClick = onOpenCourse,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isMastered) BackpackStatusGreen else BackpackPrimaryBlue
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .testTag("enter_course_btn_${course.id}")
                            ) {
                                Text(
                                    text = when {
                                        isMastered -> "Review Materials"
                                        progressPct > 0 -> "Resume Course"
                                        else -> "Enter Classroom"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                    CourseRelationship.PENDING_APPROVAL -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.HourglassTop, contentDescription = null, tint = BackpackStatusOrange, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Enrollment application under review by organization.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    CourseRelationship.PAYMENT_DUE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tuition payment required",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BackpackStatusOrange
                            )
                            OutlinedButton(
                                onClick = { onOpenWebPortal("/course/${course.id}") },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 42.dp)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Pay on Web", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    CourseRelationship.INVITED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Organization course invitation",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BackpackPrimaryBlue
                            )
                            OutlinedButton(
                                onClick = { onOpenWebPortal("/my-courses") },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 42.dp)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Accept on Web", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun CourseCardBannerHeader(
    course: CourseItem,
    hasLiveClass: Boolean,
    isBookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    leftBadges: @Composable RowScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (!course.coverImageUrl.isNullOrBlank()) 136.dp else 64.dp)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(BackpackPrimaryBlue, BackpackPrimaryBlue.copy(alpha = 0.78f))
                )
            )
    ) {
        if (!course.coverImageUrl.isNullOrBlank()) {
            BackpackImagePreview(
                imageUrl = course.coverImageUrl,
                contentDescription = course.title,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasLiveClass) {
                    Surface(color = BackpackStatusRed, shape = RoundedCornerShape(8.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            Text("LIVE CLASS", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                leftBadges()
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = course.pacing.replace("-", " ").replaceFirstChar { it.uppercase() },
                        color = BackpackPrimaryBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                IconButton(
                    onClick = onToggleBookmark,
                    modifier = Modifier.testTag("course_bookmark_${course.id}")
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.42f),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = if (isBookmarked) "Remove course bookmark" else "Save course offline",
                            tint = Color.White,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaIconText(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = text,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatCoursePrice(price: Double, currency: String): String {
    if (price <= 0.0) return "Free"
    return runCatching {
        val nf = NumberFormat.getCurrencyInstance()
        nf.currency = Currency.getInstance(currency.ifBlank { "USD" })
        nf.format(price)
    }.getOrElse { "${currency.ifBlank { "USD" }} ${"%.2f".format(price)}" }
}
