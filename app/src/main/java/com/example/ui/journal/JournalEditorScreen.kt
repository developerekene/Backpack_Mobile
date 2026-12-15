package com.example.ui.journal

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import com.example.data.model.*
import com.example.ui.courses.BackpackImagePreview
import com.example.ui.theme.BackpackPrimaryBlue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalEditorScreen(
    initialPost: JournalPost? = null,
    userProfile: UserProfile?,
    manageableOrgs: List<Organization>,
    affiliatedOrgs: List<Organization> = emptyList(),
    isSubmitting: Boolean,
    onUploadCover: (Uri, (String?) -> Unit) -> Unit,
    onSave: (JournalPost) -> Unit,
    onDismiss: () -> Unit
) {
    val isEditing = initialPost != null
    val canPostAsOrg = manageableOrgs.isNotEmpty() || userProfile?.userRole == UserRole.ORGANISATION
    val availableOrgsForVisibility = remember(manageableOrgs, affiliatedOrgs) {
        (manageableOrgs + affiliatedOrgs).distinctBy { it.id }
    }
    val hasAnyOrg = canPostAsOrg || availableOrgsForVisibility.isNotEmpty() || !userProfile?.orgId.isNullOrBlank()

    var title by remember(initialPost) { mutableStateOf(initialPost?.title.orEmpty()) }
    var subtitle by remember(initialPost) { mutableStateOf(initialPost?.subtitle.orEmpty()) }
    var content by remember(initialPost) {
        mutableStateOf(
            if (initialPost != null) LiveClassHelpers.stripHtmlToPlainText(initialPost.content) else ""
        )
    }
    var category by remember(initialPost) { mutableStateOf(initialPost?.category ?: "General") }
    var postKind by remember(initialPost, userProfile) {
        mutableStateOf(
            initialPost?.postKind
                ?: if (userProfile?.userRole == UserRole.ORGANISATION) "organization" else "personal"
        )
    }
    var selectedOrgId by remember(initialPost, availableOrgsForVisibility) {
        mutableStateOf(
            initialPost?.orgId
                ?: manageableOrgs.firstOrNull()?.id
                ?: availableOrgsForVisibility.firstOrNull()?.id
        )
    }
    var visibility by remember(initialPost) { mutableStateOf(initialPost?.visibility ?: "public") }
    var tagsInput by remember(initialPost) { mutableStateOf(initialPost?.tags?.joinToString(", ").orEmpty()) }
    var coverImage by remember(initialPost) { mutableStateOf(initialPost?.coverImage) }
    var orgMenuExpanded by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUploadCover(uri) { uploaded ->
                if (!uploaded.isNullOrBlank()) coverImage = uploaded
            }
        }
    }

    BackHandler { onDismiss() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEditing) "Edit Journal Entry" else "Write Journal Entry", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Editor")
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            val effectiveKind = if (canPostAsOrg) postKind else "personal"
                            val needsOrg = effectiveKind == "organization" || visibility == "organization"
                            val selectedOrg = availableOrgsForVisibility.firstOrNull { it.id == selectedOrgId }
                                ?: manageableOrgs.firstOrNull()
                                ?: availableOrgsForVisibility.firstOrNull()
                            val resolvedOrgId = if (needsOrg) {
                                selectedOrg?.id ?: userProfile?.orgId?.ifBlank { null }
                                    ?: if (userProfile?.userRole == UserRole.ORGANISATION) userProfile.userId else null
                            } else null
                            val resolvedOrgName = if (needsOrg) {
                                selectedOrg?.name ?: if (userProfile?.userRole == UserRole.ORGANISATION) userProfile.name else null
                            } else null
                            val effectiveVisibility = if (visibility == "organization" && resolvedOrgId.isNullOrBlank()) {
                                "members"
                            } else {
                                visibility
                            }
                            val parsedTags = tagsInput
                                .split(",")
                                .map { it.trim().removePrefix("#") }
                                .filter { it.isNotBlank() }
                                .distinct()
                            val draft = (initialPost ?: JournalPost()).copy(
                                title = title.trim().ifBlank { null },
                                subtitle = subtitle.trim().ifBlank { null },
                                content = content.trim(),
                                category = category,
                                postKind = effectiveKind,
                                isFeatured = false,
                                orgId = resolvedOrgId,
                                orgName = resolvedOrgName,
                                visibility = effectiveVisibility,
                                tags = parsedTags,
                                coverImage = coverImage
                            )
                            onSave(draft)
                        },
                        enabled = !isSubmitting && content.trim().isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("journal_editor_publish_btn")
                    ) {
                        Text(if (isEditing) "Save" else "Publish", fontWeight = FontWeight.Bold)
                    }
                }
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
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = BackpackPrimaryBlue.copy(alpha = 0.1f))
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = BackpackPrimaryBlue, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEditing) {
                            "Saving edits will re-submit this journal entry for editorial approval before it appears publicly."
                        } else {
                            "New journal entries require editorial approval before appearing in the public feed."
                        },
                        fontSize = 12.sp
                    )
                }
            }

            // Cover Image Picker
            if (!coverImage.isNullOrBlank()) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    BackpackImagePreview(
                        imageUrl = coverImage!!,
                        contentDescription = "Journal Cover Image",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    FilledTonalIconButton(
                        onClick = { coverImage = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove Cover Image")
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("journal_editor_cover_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (coverImage.isNullOrBlank()) "Add Cover Image" else "Change Cover Image")
            }

            // Post Kind (Personal vs Organization) — role-gated
            if (canPostAsOrg) {
                Text("Publish As", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = postKind == "personal",
                        onClick = { postKind = "personal" },
                        label = { Text("Personal Journal") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = postKind == "organization",
                        onClick = { postKind = "organization" },
                        label = { Text("Organization") },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (postKind == "organization" && manageableOrgs.isNotEmpty()) {
                    val selectedOrgName = manageableOrgs.firstOrNull { it.id == selectedOrgId }?.name
                        ?: manageableOrgs.first().name
                    ExposedDropdownMenuBox(
                        expanded = orgMenuExpanded,
                        onExpandedChange = { orgMenuExpanded = !orgMenuExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedOrgName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Organization") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = orgMenuExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = orgMenuExpanded,
                            onDismissRequest = { orgMenuExpanded = false }
                        ) {
                            manageableOrgs.forEach { org ->
                                DropdownMenuItem(
                                    text = { Text(org.name) },
                                    onClick = {
                                        selectedOrgId = org.id
                                        orgMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Headline / Title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("journal_editor_title_input")
            )

            OutlinedTextField(
                value = subtitle,
                onValueChange = { subtitle = it },
                label = { Text("Subtitle / Summary (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Category Selection
            Text("Category", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LiveClassHelpers.JOURNAL_CATEGORIES) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BackpackPrimaryBlue,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            // Visibility Selection
            Text("Audience Visibility", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            val visOptions = buildList {
                add("public" to "Public")
                add("members" to "Members")
                if (hasAnyOrg) add("organization" to "Org Only")
                add("private" to "Only Me")
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visOptions) { (key, label) ->
                    FilterChip(
                        selected = visibility == key,
                        onClick = { visibility = key },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }

            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("Journal Story / Content *") },
                minLines = 7,
                maxLines = 16,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("journal_editor_content_input")
            )

            OutlinedTextField(
                value = tagsInput,
                onValueChange = { tagsInput = it },
                label = { Text("Tags (comma separated, e.g. study, campus, science)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
