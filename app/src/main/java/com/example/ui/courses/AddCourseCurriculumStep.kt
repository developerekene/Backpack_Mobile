package com.example.ui.courses

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed

private val LECTURE_TYPES = listOf(
    "text" to "Reading",
    "video" to "Video",
    "document" to "Document",
    "link" to "Link",
    "embed" to "Embed"
)

/**
 * Step 3 of Add Course matching Backpack Web (`CourseUpload.tsx` Curriculum Builder):
 * Module -> Section -> Lecture authoring, native media upload via Photo Picker / Document Picker,
 * and final pre-publish review summary.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCourseCurriculumStep(
    modules: List<CourseModuleDraft>,
    onModulesChanged: (List<CourseModuleDraft>) -> Unit,
    isUploading: Boolean,
    onUploadMedia: (Uri, (String?) -> Unit) -> Unit,
    courseTitle: String,
    category: String,
    fundingModel: String,
    priceLabel: String,
    pacing: String,
    orgName: String,
    instructorName: String
) {
    // Track which (moduleId, sectionId, lectureId, kind) is currently picking a file
    var pendingUploadTarget by remember { mutableStateOf<Triple<String, String, Pair<String, String>>?>(null) }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = pendingUploadTarget
        pendingUploadTarget = null
        if (uri != null && target != null) {
            onUploadMedia(uri) { uploadedUrl ->
                if (!uploadedUrl.isNullOrBlank()) {
                    val (modId, secId, lecAndKind) = target
                    val (lecId, kind) = lecAndKind
                    onModulesChanged(
                        updateLectureInModules(modules, modId, secId, lecId) { lec ->
                            if (kind == "video") lec.copy(videoUrl = uploadedUrl, url = uploadedUrl)
                            else lec.copy(documentUrl = uploadedUrl, url = uploadedUrl)
                        }
                    )
                }
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        val target = pendingUploadTarget
        pendingUploadTarget = null
        if (uri != null && target != null) {
            onUploadMedia(uri) { uploadedUrl ->
                if (!uploadedUrl.isNullOrBlank()) {
                    val (modId, secId, lecAndKind) = target
                    val (lecId, kind) = lecAndKind
                    onModulesChanged(
                        updateLectureInModules(modules, modId, secId, lecId) { lec ->
                            if (kind == "video") lec.copy(videoUrl = uploadedUrl, url = uploadedUrl)
                            else lec.copy(documentUrl = uploadedUrl, url = uploadedUrl)
                        }
                    )
                }
            }
        }
    }

    val totalSections = remember(modules) { modules.sumOf { it.sections.size } }
    val totalLectures = remember(modules) {
        modules.sumOf { mod -> mod.sections.sumOf { it.items.size } }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Curriculum Header Card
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Course Curriculum",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = BackpackPrimaryBlue
                        )
                        Text(
                            text = "${modules.size} Modules • $totalSections Sections • $totalLectures Lessons",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            onModulesChanged(
                                modules + CourseModuleDraft(
                                    title = "Module ${modules.size + 1}",
                                    sections = listOf(
                                        CourseSectionDraft(
                                            title = "Section 1",
                                            items = listOf(CourseLectureDraft(title = "Lesson 1"))
                                        )
                                    )
                                )
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("add_course_add_module_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Module", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Text(
                    text = "Structure your course into Modules, Sections, and Lessons (Readings, Videos, Documents, Links, or Embeds). You can also add or update modules anytime after publishing.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
            }
        }

        // Modules List
        modules.forEachIndexed { modIndex, module ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, BackpackPrimaryBlue.copy(alpha = 0.22f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = BackpackPrimaryBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "MODULE ${modIndex + 1}",
                                color = BackpackPrimaryBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (modules.size > 1) {
                            IconButton(
                                onClick = {
                                    onModulesChanged(modules.filterNot { it.id == module.id })
                                },
                                modifier = Modifier.testTag("remove_module_btn_${modIndex + 1}")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Remove Module ${modIndex + 1}",
                                    tint = BackpackStatusRed
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = module.title,
                        onValueChange = { newTitle ->
                            onModulesChanged(
                                modules.map { if (it.id == module.id) it.copy(title = newTitle) else it }
                            )
                        },
                        label = { Text("Module Title") },
                        placeholder = { Text("e.g., Week 1: Core Foundations") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("module_title_input_${modIndex + 1}")
                    )

                    OutlinedTextField(
                        value = module.description,
                        onValueChange = { newDesc ->
                            onModulesChanged(
                                modules.map { if (it.id == module.id) it.copy(description = newDesc) else it }
                            )
                        },
                        label = { Text("Module Overview (Optional)") },
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Sections inside Module
                    module.sections.forEachIndexed { secIndex, section ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Section ${secIndex + 1}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (module.sections.size > 1) {
                                        IconButton(
                                            onClick = {
                                                onModulesChanged(
                                                    modules.map { mod ->
                                                        if (mod.id == module.id) {
                                                            mod.copy(sections = mod.sections.filterNot { it.id == section.id })
                                                        } else mod
                                                    }
                                                )
                                            }
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Remove section",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = section.title,
                                    onValueChange = { newSecTitle ->
                                        onModulesChanged(
                                            modules.map { mod ->
                                                if (mod.id == module.id) {
                                                    mod.copy(
                                                        sections = mod.sections.map { sec ->
                                                            if (sec.id == section.id) sec.copy(title = newSecTitle) else sec
                                                        }
                                                    )
                                                } else mod
                                            }
                                        )
                                    },
                                    label = { Text("Section Title") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // Lectures inside Section
                                section.items.forEachIndexed { lecIndex, lecture ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Lesson ${lecIndex + 1}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BackpackPrimaryBlue
                                                )
                                                if (section.items.size > 1) {
                                                    IconButton(
                                                        onClick = {
                                                            onModulesChanged(
                                                                modules.map { mod ->
                                                                    if (mod.id == module.id) {
                                                                        mod.copy(
                                                                            sections = mod.sections.map { sec ->
                                                                                if (sec.id == section.id) {
                                                                                    sec.copy(items = sec.items.filterNot { it.id == lecture.id })
                                                                                } else sec
                                                                            }
                                                                        )
                                                                    } else mod
                                                                }
                                                            )
                                                        }
                                                    ) {
                                                        Icon(
                                                            Icons.Default.DeleteOutline,
                                                            contentDescription = "Remove lesson",
                                                            tint = BackpackStatusRed,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            OutlinedTextField(
                                                value = lecture.title,
                                                onValueChange = { newTitle ->
                                                    onModulesChanged(
                                                        updateLectureInModules(modules, module.id, section.id, lecture.id) {
                                                            it.copy(title = newTitle)
                                                        }
                                                    )
                                                },
                                                label = { Text("Lesson Title") },
                                                placeholder = { Text("e.g., Welcome & Learning Goals") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )

                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                LECTURE_TYPES.forEach { (typeKey, typeLabel) ->
                                                    FilterChip(
                                                        selected = lecture.type == typeKey,
                                                        onClick = {
                                                            onModulesChanged(
                                                                updateLectureInModules(modules, module.id, section.id, lecture.id) {
                                                                    it.copy(type = typeKey)
                                                                }
                                                            )
                                                        },
                                                        label = { Text(typeLabel, fontSize = 11.sp) },
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    )
                                                }
                                            }

                                            when (lecture.type) {
                                                "text" -> {
                                                    OutlinedTextField(
                                                        value = lecture.content,
                                                        onValueChange = { txt ->
                                                            onModulesChanged(
                                                                updateLectureInModules(modules, module.id, section.id, lecture.id) {
                                                                    it.copy(content = txt)
                                                                }
                                                            )
                                                        },
                                                        label = { Text("Lesson Reading / Notes") },
                                                        minLines = 2,
                                                        maxLines = 5,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                                "video" -> {
                                                    OutlinedTextField(
                                                        value = lecture.videoUrl.ifBlank { lecture.url },
                                                        onValueChange = { u ->
                                                            onModulesChanged(
                                                                updateLectureInModules(modules, module.id, section.id, lecture.id) {
                                                                    it.copy(videoUrl = u, url = u)
                                                                }
                                                            )
                                                        },
                                                        label = { Text("Video URL (YouTube, Vimeo, or Uploaded)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    OutlinedButton(
                                                        onClick = {
                                                            pendingUploadTarget = Triple(module.id, section.id, lecture.id to "video")
                                                            videoPickerLauncher.launch(
                                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                                            )
                                                        },
                                                        enabled = !isUploading,
                                                        shape = RoundedCornerShape(10.dp),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = 48.dp)
                                                    ) {
                                                        Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            if (isUploading) "Uploading..." else "Upload Video from Device",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                                "document" -> {
                                                    OutlinedTextField(
                                                        value = lecture.documentUrl.ifBlank { lecture.url },
                                                        onValueChange = { u ->
                                                            onModulesChanged(
                                                                updateLectureInModules(modules, module.id, section.id, lecture.id) {
                                                                    it.copy(documentUrl = u, url = u)
                                                                }
                                                            )
                                                        },
                                                        label = { Text("Document URL (PDF, Slides, Worksheet)") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    OutlinedButton(
                                                        onClick = {
                                                            pendingUploadTarget = Triple(module.id, section.id, lecture.id to "document")
                                                            documentPickerLauncher.launch("application/pdf")
                                                        },
                                                        enabled = !isUploading,
                                                        shape = RoundedCornerShape(10.dp),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = 48.dp)
                                                    ) {
                                                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            if (isUploading) "Uploading..." else "Upload PDF Document",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                                "embed" -> {
                                                    OutlinedTextField(
                                                        value = lecture.embedUrl.ifBlank { lecture.url },
                                                        onValueChange = { u ->
                                                            onModulesChanged(
                                                                updateLectureInModules(modules, module.id, section.id, lecture.id) {
                                                                    it.copy(embedUrl = u, url = u)
                                                                }
                                                            )
                                                        },
                                                        label = { Text("Interactive Embed URL") },
                                                        placeholder = { Text("https://...") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                                else -> {
                                                    OutlinedTextField(
                                                        value = lecture.url,
                                                        onValueChange = { u ->
                                                            onModulesChanged(
                                                                updateLectureInModules(modules, module.id, section.id, lecture.id) {
                                                                    it.copy(url = u)
                                                                }
                                                            )
                                                        },
                                                        label = { Text("External Resource Link") },
                                                        placeholder = { Text("https://...") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }

                                            OutlinedTextField(
                                                value = lecture.duration,
                                                onValueChange = { d ->
                                                    onModulesChanged(
                                                        updateLectureInModules(modules, module.id, section.id, lecture.id) {
                                                            it.copy(duration = d)
                                                        }
                                                    )
                                                },
                                                label = { Text("Duration (Optional, e.g., 15 mins)") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }

                                TextButton(
                                    onClick = {
                                        onModulesChanged(
                                            modules.map { mod ->
                                                if (mod.id == module.id) {
                                                    mod.copy(
                                                        sections = mod.sections.map { sec ->
                                                            if (sec.id == section.id) {
                                                                sec.copy(
                                                                    items = sec.items + CourseLectureDraft(
                                                                        title = "Lesson ${sec.items.size + 1}"
                                                                    )
                                                                )
                                                            } else sec
                                                        }
                                                    )
                                                } else mod
                                            }
                                        )
                                    },
                                    modifier = Modifier
                                        .align(Alignment.Start)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add Lesson", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onModulesChanged(
                                modules.map { mod ->
                                    if (mod.id == module.id) {
                                        mod.copy(
                                            sections = mod.sections + CourseSectionDraft(
                                                title = "Section ${mod.sections.size + 1}",
                                                items = listOf(CourseLectureDraft(title = "Lesson 1"))
                                            )
                                        )
                                    } else mod
                                }
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Section to Module ${modIndex + 1}", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Publish Review Summary Card (matches Web CourseUpload.tsx Review block)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = BackpackPrimaryBlue.copy(alpha = 0.07f)),
            border = BorderStroke(1.dp, BackpackPrimaryBlue.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.FactCheck, contentDescription = null, tint = BackpackPrimaryBlue)
                    Text(
                        text = "Ready to Submit for Review",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = BackpackPrimaryBlue
                    )
                }
                Text(
                    text = "Title: ${courseTitle.ifBlank { "Untitled Course" }}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Institution: ${orgName.ifBlank { "Independent" }} • Category: $category",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Funding: ${if (fundingModel == "donations_sponsorships") "Donations / Sponsorships (Free for Students)" else "Direct Tuition ($priceLabel)"} • Pacing: ${pacing.replace("-", " ")}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (instructorName.isNotBlank()) {
                    Text(
                        text = "Instructor: $instructorName",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = BackpackStatusGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Submitted courses enter pending admin approval, synced instantly with Backpack Web.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun updateLectureInModules(
    modules: List<CourseModuleDraft>,
    moduleId: String,
    sectionId: String,
    lectureId: String,
    transform: (CourseLectureDraft) -> CourseLectureDraft
): List<CourseModuleDraft> {
    return modules.map { mod ->
        if (mod.id != moduleId) mod
        else mod.copy(
            sections = mod.sections.map { sec ->
                if (sec.id != sectionId) sec
                else sec.copy(
                    items = sec.items.map { lec ->
                        if (lec.id != lectureId) lec else transform(lec)
                    }
                )
            }
        )
    }
}
