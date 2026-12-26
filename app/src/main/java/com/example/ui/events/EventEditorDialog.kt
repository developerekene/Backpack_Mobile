package com.example.ui.events

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.*
import com.example.ui.courses.BackpackImagePreview
import com.example.ui.theme.BackpackPrimaryBlue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventEditorDialog(
    initialEvent: AppEvent? = null,
    userProfile: UserProfile?,
    organizations: List<Organization>,
    courses: List<CourseItem>,
    isSubmitting: Boolean,
    onUploadBanner: (android.net.Uri, (String?) -> Unit) -> Unit,
    onSave: (AppEvent) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val isEditing = initialEvent != null

    var title by remember(initialEvent) { mutableStateOf(initialEvent?.title.orEmpty()) }
    var subject by remember(initialEvent) { mutableStateOf(initialEvent?.subject.orEmpty()) }
    var description by remember(initialEvent) { mutableStateOf(initialEvent?.description.orEmpty()) }
    var eventType by remember(initialEvent) { mutableStateOf(initialEvent?.eventType ?: "go_live") }
    var category by remember(initialEvent) { mutableStateOf(initialEvent?.category ?: "webinar") }
    var privateAudience by remember(initialEvent) { mutableStateOf(initialEvent?.privateAudience ?: "org_affiliates") }
    var scheduleType by remember(initialEvent) { mutableStateOf(initialEvent?.scheduleType?.ifBlank { null } ?: "fixed") }
    var recurringDays by remember(initialEvent) { mutableStateOf(initialEvent?.recurringDays?.toSet() ?: setOf(1, 3, 5)) }
    var date by remember(initialEvent) { mutableStateOf(initialEvent?.date?.ifBlank { null } ?: today) }
    var endDate by remember(initialEvent) { mutableStateOf(initialEvent?.endDate.orEmpty()) }
    var startTime by remember(initialEvent) { mutableStateOf(initialEvent?.startTime?.ifBlank { null } ?: initialEvent?.time?.ifBlank { null } ?: "14:00") }
    var endTime by remember(initialEvent) { mutableStateOf(initialEvent?.endTime?.ifBlank { null } ?: "15:00") }
    var location by remember(initialEvent) { mutableStateOf(initialEvent?.location?.ifBlank { null } ?: "Online Live Room") }
    var bannerUrl by remember(initialEvent) { mutableStateOf(initialEvent?.bannerUrl) }
    var selectedCourseId by remember(initialEvent) { mutableStateOf(initialEvent?.courseId) }
    var courseMenuExpanded by remember { mutableStateOf(false) }

    val defaultOrg = remember(organizations, userProfile) {
        val uid = userProfile?.userId.orEmpty()
        organizations.firstOrNull {
            it.id == userProfile?.orgId || it.ownerId == uid || it.id == uid
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUploadBanner(uri) { uploaded ->
                if (!uploaded.isNullOrBlank()) bannerUrl = uploaded
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text(if (isEditing) "Edit Event" else "Create Event", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    },
                    actions = {
                        Button(
                            onClick = {
                                val selectedCourse = courses.firstOrNull { it.id == selectedCourseId }
                                val computedDurationMins = if (scheduleType != "continuous_anytime" && startTime.isNotBlank() && endTime.isNotBlank()) {
                                    EventScheduleHelpers.computeMinutesBetween(startTime.trim(), endTime.trim()).takeIf { it > 0 }
                                } else {
                                    initialEvent?.durationMinutes
                                }
                                val draft = (initialEvent ?: AppEvent()).copy(
                                    title = title.trim(),
                                    subject = subject.trim().ifBlank { title.trim() },
                                    description = description.trim().ifBlank { null },
                                    eventType = eventType,
                                    category = category,
                                    privateAudience = if (eventType == "private") privateAudience else null,
                                    scheduleType = scheduleType,
                                    recurringDays = if (scheduleType == "continuous_weekly") recurringDays.sorted() else emptyList(),
                                    date = if (scheduleType == "fixed") date.trim().ifBlank { today } else today,
                                    endDate = if (scheduleType == "fixed") endDate.trim().ifBlank { null } else null,
                                    time = if (scheduleType == "continuous_anytime") "" else startTime.trim().ifBlank { "14:00" },
                                    startTime = if (scheduleType == "continuous_anytime") null else startTime.trim().ifBlank { "14:00" },
                                    endTime = if (scheduleType == "continuous_anytime") null else endTime.trim().ifBlank { null },
                                    durationMinutes = if (scheduleType == "continuous_anytime") null else computedDurationMins,
                                    location = location.trim().ifBlank { "Online Live Room" },
                                    bannerUrl = bannerUrl,
                                    orgId = initialEvent?.orgId ?: defaultOrg?.id ?: userProfile?.orgId ?: userProfile?.userId,
                                    orgName = initialEvent?.orgName ?: defaultOrg?.name,
                                    courseId = selectedCourse?.id,
                                    courseTitle = selectedCourse?.title,
                                    facilitatorId = initialEvent?.facilitatorId ?: userProfile?.userId,
                                    facilitatorName = initialEvent?.facilitatorName ?: userProfile?.name,
                                    facilitatorEmail = initialEvent?.facilitatorEmail ?: userProfile?.email
                                )
                                onSave(draft)
                            },
                            enabled = !isSubmitting && title.trim().isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("event_editor_save_btn")
                        ) {
                            Text(if (isEditing) "Save" else "Publish", fontWeight = FontWeight.Bold)
                        }
                    }
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (!isEditing) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = BackpackPrimaryBlue.copy(alpha = 0.1f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = BackpackPrimaryBlue, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "New events are submitted for review before appearing publicly.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Cover Banner Picker
                    if (!bannerUrl.isNullOrBlank()) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            BackpackImagePreview(
                                imageUrl = bannerUrl!!,
                                contentDescription = "Event Banner",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            FilledTonalIconButton(
                                onClick = { bannerUrl = null },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove Banner")
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("event_editor_pick_banner_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (bannerUrl.isNullOrBlank()) "Add Event Cover Banner" else "Change Cover Banner")
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Event Title *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("event_editor_title_input")
                    )

                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it },
                        label = { Text("Subject / Topic") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Visibility Toggle
                    Text("Visibility", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = eventType == "go_live",
                            onClick = { eventType = "go_live" },
                            label = { Text("Go Live (Public)") },
                            leadingIcon = { Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = eventType == "private",
                            onClick = { eventType = "private" },
                            label = { Text("Private") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (eventType == "private") {
                        Text("Private Audience", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    "org_affiliates" to "Org Affiliates",
                                    "course" to "Course Enrolled",
                                    "anyone_invited" to "Anyone with Link"
                                )
                            ) { (key, label) ->
                                FilterChip(
                                    selected = privateAudience == key,
                                    onClick = { privateAudience = key },
                                    label = { Text(label, fontSize = 12.sp) }
                                )
                            }
                        }
                    }

                    // Category Format Chips
                    Text("Format", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LiveClassHelpers.EVENT_FORMATS) { (key, label) ->
                            FilterChip(
                                selected = category == key,
                                onClick = { category = key },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BackpackPrimaryBlue,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    // Optional Course Link
                    if (courses.isNotEmpty()) {
                        val selectedCourseName = courses.firstOrNull { it.id == selectedCourseId }?.title ?: "None (Standalone Event)"
                        ExposedDropdownMenuBox(
                            expanded = courseMenuExpanded,
                            onExpandedChange = { courseMenuExpanded = !courseMenuExpanded }
                        ) {
                            OutlinedTextField(
                                value = selectedCourseName,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Link to Course (Optional)") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = courseMenuExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor()
                            )
                            ExposedDropdownMenu(
                                expanded = courseMenuExpanded,
                                onDismissRequest = { courseMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("None (Standalone Event)") },
                                    onClick = {
                                        selectedCourseId = null
                                        courseMenuExpanded = false
                                    }
                                )
                                courses.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text(c.title) },
                                        onClick = {
                                            selectedCourseId = c.id
                                            courseMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Schedule Type Selector (Exact Web Parity)
                    Text("Schedule Type", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf(
                                "fixed" to "Fixed Date & Time",
                                "continuous_anytime" to "Open Anytime",
                                "continuous_weekly" to "Weekly Recurring"
                            )
                        ) { (key, label) ->
                            FilterChip(
                                selected = scheduleType == key,
                                onClick = { scheduleType = key },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BackpackPrimaryBlue,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    if (scheduleType == "continuous_weekly") {
                        Text("Recurring Days", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(EventScheduleHelpers.WEEKDAY_OPTIONS) { (dayNum, shortName) ->
                                val selected = dayNum in recurringDays
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        recurringDays = if (selected && recurringDays.size > 1) {
                                            recurringDays - dayNum
                                        } else {
                                            recurringDays + dayNum
                                        }
                                    },
                                    label = { Text(shortName, fontSize = 12.sp) }
                                )
                            }
                        }
                    }

                    if (scheduleType == "fixed") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = date,
                                onValueChange = { date = it },
                                label = { Text("Start Date (YYYY-MM-DD)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = endDate,
                                onValueChange = { endDate = it },
                                label = { Text("End Date (Optional)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (scheduleType != "continuous_anytime") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = startTime,
                                onValueChange = { startTime = it },
                                label = { Text("Start (HH:mm)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = endTime,
                                onValueChange = { endTime = it },
                                label = { Text("End (HH:mm)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        val previewDuration = remember(startTime, endTime) {
                            val mins = EventScheduleHelpers.computeMinutesBetween(startTime.trim(), endTime.trim())
                            EventScheduleHelpers.formatDurationHoursMinutes(mins.takeIf { it > 0 })
                        }
                        if (previewDuration.isNotBlank()) {
                            Text(
                                text = "Estimated session duration: $previewDuration",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Room / Location") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description & Agenda") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("event_editor_description_input")
                    )

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}
