package com.example.ui.journal

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.sharing.CalendarAndShareHelper
import com.example.data.model.*
import com.example.ui.courses.BackpackImagePreview
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalDetailScreen(
    post: JournalPost,
    userProfile: UserProfile?,
    canManage: Boolean,
    isSubmitting: Boolean,
    onNavigateBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleLike: () -> Unit,
    onAddComment: (String, () -> Unit) -> Unit,
    onDeleteComment: (String) -> Unit,
    onShareRecorded: () -> Unit,
    isEmbeddedTab: Boolean = true
) {
    val context = LocalContext.current
    val uid = userProfile?.userId.orEmpty()
    val hasLiked = uid.isNotBlank() && uid in post.likes
    val cleanBody = remember(post.content) { LiveClassHelpers.stripHtmlToPlainText(post.content) }
    val readTime = remember(post.content) { LiveClassHelpers.estimateReadingTime(post.content) }

    var commentDraft by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }

    BackHandler { onNavigateBack() }

    Scaffold(
        contentWindowInsets = if (isEmbeddedTab) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            TopAppBar(
                windowInsets = if (isEmbeddedTab) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets,
                title = { Text("Journal", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("journal_detail_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (post.isApproved) {
                        IconButton(
                            onClick = {
                                onShareRecorded()
                                CalendarAndShareHelper.shareJournalPost(context, post)
                            },
                            modifier = Modifier.testTag("journal_detail_share_btn")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share Journal")
                        }
                    }
                    if (canManage) {
                        IconButton(onClick = onEdit, modifier = Modifier.testTag("journal_detail_edit_btn")) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit")
                        }
                        IconButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.testTag("journal_detail_delete_btn")) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = BackpackStatusRed)
                        }
                    } else {
                        IconButton(onClick = { showReportDialog = true }, modifier = Modifier.testTag("journal_detail_report_btn")) {
                            Icon(Icons.Default.Flag, contentDescription = "Report Entry")
                        }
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
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!post.coverImage.isNullOrBlank()) {
                BackpackImagePreview(
                    imageUrl = post.coverImage,
                    contentDescription = post.title ?: "Journal Cover",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
            }

            // Badges Row
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = (post.category ?: "General").uppercase(),
                        color = BackpackPrimaryBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (post.postKind == "organization") "ORG" else "PERSONAL",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = post.visibilityLabel.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (post.isFeatured) {
                    Surface(color = BackpackStatusOrange.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "FEATURED",
                            color = BackpackStatusOrange,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (post.approvalStatus != "approved") {
                    val statusColor = if (post.approvalStatus == "rejected") BackpackStatusRed else BackpackStatusOrange
                    Surface(color = statusColor.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = post.approvalStatus.uppercase(),
                            color = statusColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            post.title?.ifBlank { null }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)
                )
            }

            post.subtitle?.ifBlank { null }?.let {
                Text(
                    text = it,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }

            // Author & Reading Time Row
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(BackpackPrimaryBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = post.authorName.take(1).uppercase().ifBlank { "B" },
                        fontWeight = FontWeight.ExtraBold,
                        color = BackpackPrimaryBlue
                    )
                }
                Column {
                    Text(
                        text = post.orgName?.ifBlank { null }?.let { "${post.authorName} • $it" } ?: post.authorName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "${post.createdAt.take(10).ifBlank { "Recent" }} • $readTime",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Pending Editorial Approval Banner
            if (post.approvalStatus == "pending") {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = BackpackStatusOrange.copy(alpha = 0.12f))
                ) {
                    Text(
                        text = "Pending Editorial Approval — Only you can view this entry until it is approved.",
                        color = BackpackStatusOrange,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (post.approvalStatus == "rejected" && !post.rejectionReason.isNullOrBlank()) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = BackpackStatusRed.copy(alpha = 0.1f))
                ) {
                    Text(
                        text = "Editorial Note: ${post.rejectionReason}",
                        color = BackpackStatusRed,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            HorizontalDivider()

            // Main Article Content
            Text(
                text = cleanBody,
                fontSize = 15.sp,
                lineHeight = 24.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Extra Media Gallery
            val imageMedia = remember(post.media) { post.media.filter { it.type == "image" } }
            if (imageMedia.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(imageMedia, key = { it.id.ifBlank { it.url } }) { item ->
                        BackpackImagePreview(
                            imageUrl = item.url,
                            contentDescription = item.caption ?: "Journal Image",
                            modifier = Modifier
                                .width(220.dp)
                                .height(150.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                }
            }

            // Attachments
            if (post.attachments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Attachments", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    post.attachments.forEach { att ->
                        OutlinedButton(
                            onClick = {
                                if (att.url.startsWith("http", ignoreCase = true)) {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(att.url))) }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(att.name, maxLines = 1)
                        }
                    }
                }
            }

            // Tags
            if (post.tags.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(post.tags) { tag ->
                        AssistChip(
                            onClick = {},
                            label = { Text("#$tag", fontSize = 11.sp) }
                        )
                    }
                }
            }

            HorizontalDivider()

            // Engagement Bar (Like, Comment Count, Share)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = onToggleLike,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("journal_detail_like_btn"),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (hasLiked) BackpackStatusRed.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Icon(
                            imageVector = if (hasLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Like",
                            tint = if (hasLiked) BackpackStatusRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("${post.likes.size}", fontWeight = FontWeight.Bold)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("${post.comments.size} comments", fontSize = 13.sp)
                    }
                }
                Text(
                    text = "${post.sharesCount} shares",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Comment Composer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it },
                    placeholder = { Text("Add a comment...", fontSize = 13.sp) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("journal_comment_input"),
                    shape = RoundedCornerShape(14.dp),
                    maxLines = 3
                )
                FilledIconButton(
                    onClick = {
                        val txt = commentDraft.trim()
                        if (txt.isNotBlank()) {
                            onAddComment(txt) { commentDraft = "" }
                        }
                    },
                    enabled = !isSubmitting && commentDraft.trim().isNotBlank(),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = BackpackPrimaryBlue),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("journal_comment_send_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send Comment", tint = Color.White)
                }
            }

            // Comments List
            if (post.comments.isEmpty()) {
                Text(
                    text = "No comments yet. Start the discussion!",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    post.comments.forEach { cmt ->
                        val canDeleteComment = cmt.authorId == uid || canManage
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = cmt.authorName,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = cmt.createdAt.take(10),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (canDeleteComment) {
                                            IconButton(
                                                onClick = { onDeleteComment(cmt.id) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.DeleteOutline,
                                                    contentDescription = "Delete Comment",
                                                    tint = BackpackStatusRed,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(text = cmt.text, fontSize = 13.sp, lineHeight = 19.sp)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Journal Entry?") },
            text = { Text("This entry will be permanently deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusRed)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showReportDialog) {
        com.example.ui.profile.ReportAbuseDialog(
            reporter = userProfile,
            targetType = "journal",
            targetId = post.id,
            targetTitle = post.title?.ifBlank { null } ?: "Journal Entry",
            targetOwnerId = post.orgId ?: post.authorId,
            targetOwnerName = post.orgName ?: post.authorName,
            onDismiss = { showReportDialog = false }
        )
    }
}
