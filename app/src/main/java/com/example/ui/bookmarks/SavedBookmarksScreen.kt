package com.example.ui.bookmarks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.offline.OfflineArticleItem
import com.example.core.preferences.AppUserPreferences
import com.example.core.ui.BackpackHaptics
import com.example.data.model.CourseItem
import com.example.data.model.JournalPost
import com.example.data.model.LiveClassHelpers
import com.example.data.model.PlatformPoll
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedBookmarksScreen(
    courses: List<CourseItem>,
    journalPosts: List<JournalPost>,
    polls: List<PlatformPoll>,
    appPrefs: AppUserPreferences,
    offlineItems: List<OfflineArticleItem>,
    onNavigateBack: () -> Unit,
    onOpenCourse: (String) -> Unit,
    onOpenJournalPost: (String) -> Unit,
    onOpenPoll: (String) -> Unit,
    onRemoveJournalBookmark: (String) -> Unit,
    onRemoveCourseBookmark: (String) -> Unit,
    onRemovePollBookmark: (String) -> Unit,
    onRemoveOfflineItem: (id: String, type: String) -> Unit
) {
    val view = LocalView.current
    var selectedTab by remember { mutableStateOf("offline") } // offline | journal | courses | polls
    var readingOfflineItem by remember { mutableStateOf<OfflineArticleItem?>(null) }

    val bookmarkedJournal = remember(journalPosts, appPrefs.bookmarkedJournalIds) {
        journalPosts.filter { it.id in appPrefs.bookmarkedJournalIds }
    }
    val bookmarkedCourses = remember(courses, appPrefs.bookmarkedCourseIds) {
        courses.filter { it.id in appPrefs.bookmarkedCourseIds }
    }
    val bookmarkedPolls = remember(polls, appPrefs.bookmarkedPollIds) {
        polls.filter { it.id in appPrefs.bookmarkedPollIds }
    }

    BackHandler {
        if (readingOfflineItem != null) {
            readingOfflineItem = null
        } else {
            onNavigateBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Saved & Offline", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            text = "${offlineItems.size} offline • ${bookmarkedJournal.size + bookmarkedCourses.size + bookmarkedPolls.size} bookmarks",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("saved_bookmarks_back_button")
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
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tabs = listOf(
                    "offline" to "Offline (${offlineItems.size})",
                    "journal" to "Journal (${bookmarkedJournal.size})",
                    "courses" to "Courses (${bookmarkedCourses.size})",
                    "polls" to "Polls (${bookmarkedPolls.size})"
                )
                items(tabs) { (key, label) ->
                    FilterChip(
                        selected = selectedTab == key,
                        onClick = {
                            BackpackHaptics.lightTap(view)
                            selectedTab = key
                        },
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BackpackPrimaryBlue,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("saved_tab_$key")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("saved_bookmarks_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    "offline" -> {
                        if (offlineItems.isEmpty()) {
                            item {
                                SavedEmptyStateCard(
                                    icon = Icons.Default.OfflinePin,
                                    title = "No Offline Reading Yet",
                                    message = "Bookmark any Journal article or Course card to save its notes & outline for offline reading without internet."
                                )
                            }
                        } else {
                            items(offlineItems, key = { "${it.type}_${it.id}" }) { cached ->
                                OfflineItemCard(
                                    item = cached,
                                    onRead = {
                                        BackpackHaptics.lightTap(view)
                                        readingOfflineItem = cached
                                    },
                                    onDelete = {
                                        BackpackHaptics.toggle(view)
                                        onRemoveOfflineItem(cached.id, cached.type)
                                    }
                                )
                            }
                        }
                    }

                    "journal" -> {
                        if (bookmarkedJournal.isEmpty()) {
                            item {
                                SavedEmptyStateCard(
                                    icon = Icons.Default.MenuBook,
                                    title = "No Saved Journal Posts",
                                    message = "Tap the bookmark icon on any Backpack Journal story to keep it here."
                                )
                            }
                        } else {
                            items(bookmarkedJournal, key = { it.id }) { post ->
                                val snippet = remember(post.content) {
                                    LiveClassHelpers.stripHtmlToPlainText(post.content)
                                }
                                SavedEntryCard(
                                    badge = (post.category ?: "JOURNAL").uppercase(),
                                    badgeColor = BackpackPrimaryBlue,
                                    title = post.title?.ifBlank { null } ?: "Backpack Journal Story",
                                    subtitle = "By ${post.authorName} • ${post.createdAt.take(10)}",
                                    body = snippet,
                                    onOpen = { onOpenJournalPost(post.id) },
                                    onRemove = {
                                        BackpackHaptics.toggle(view)
                                        onRemoveJournalBookmark(post.id)
                                    }
                                )
                            }
                        }
                    }

                    "courses" -> {
                        if (bookmarkedCourses.isEmpty()) {
                            item {
                                SavedEmptyStateCard(
                                    icon = Icons.Default.School,
                                    title = "No Saved Courses",
                                    message = "Bookmark your favorite courses to quickly jump back into modules or read outlines offline."
                                )
                            }
                        } else {
                            items(bookmarkedCourses, key = { it.id }) { course ->
                                SavedEntryCard(
                                    badge = "${course.modules.size} MODULES",
                                    badgeColor = BackpackStatusGreen,
                                    title = course.title,
                                    subtitle = course.instructorName?.ifBlank { null }?.let { "Instructor: $it" }
                                        ?: course.category.orEmpty().ifBlank { "Backpack Course" },
                                    body = course.description,
                                    onOpen = { onOpenCourse(course.id) },
                                    onRemove = {
                                        BackpackHaptics.toggle(view)
                                        onRemoveCourseBookmark(course.id)
                                    }
                                )
                            }
                        }
                    }

                    "polls" -> {
                        if (bookmarkedPolls.isEmpty()) {
                            item {
                                SavedEmptyStateCard(
                                    icon = Icons.Default.Poll,
                                    title = "No Saved Polls",
                                    message = "Bookmark any poll on the Dashboard or Polls screen to follow its live results here."
                                )
                            }
                        } else {
                            items(bookmarkedPolls, key = { it.id }) { poll ->
                                SavedEntryCard(
                                    badge = "${poll.totalVotes} VOTES",
                                    badgeColor = BackpackStatusOrange,
                                    title = poll.question,
                                    subtitle = "By ${poll.authorName} • ${poll.formatLabel}",
                                    body = poll.description.orEmpty(),
                                    onOpen = { onOpenPoll(poll.id) },
                                    onRemove = {
                                        BackpackHaptics.toggle(view)
                                        onRemovePollBookmark(poll.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    readingOfflineItem?.let { item ->
        OfflineReaderDialog(
            item = item,
            onDismiss = { readingOfflineItem = null }
        )
    }
}

@Composable
private fun OfflineItemCard(
    item: OfflineArticleItem,
    onRead: () -> Unit,
    onDelete: () -> Unit
) {
    val dateLabel = remember(item.savedAtMs) {
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(item.savedAtMs))
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRead)
            .testTag("offline_item_${item.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = BackpackStatusGreen.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OfflinePin,
                                contentDescription = null,
                                tint = BackpackStatusGreen,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = item.type.uppercase(),
                                color = BackpackStatusGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = "Saved $dateLabel",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("offline_remove_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Remove offline copy",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = item.title,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    fontSize = 12.sp,
                    color = BackpackPrimaryBlue,
                    fontWeight = FontWeight.Medium
                )
            }

            Text(
                text = item.body,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun SavedEntryCard(
    badge: String,
    badgeColor: Color,
    title: String,
    subtitle: String,
    body: String,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = badgeColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = badge,
                        color = badgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Default.BookmarkRemove,
                        contentDescription = "Remove bookmark",
                        tint = BackpackPrimaryBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (body.isNotBlank()) {
                Text(
                    text = body,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SavedEmptyStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    message: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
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
                imageVector = icon,
                contentDescription = null,
                tint = BackpackPrimaryBlue.copy(alpha = 0.55f),
                modifier = Modifier.size(44.dp)
            )
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                text = message,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OfflineReaderDialog(
    item: OfflineArticleItem,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    color = BackpackStatusGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "OFFLINE READER • ${item.type.uppercase()}",
                        color = BackpackStatusGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = item.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BackpackPrimaryBlue
                    )
                }
                HorizontalDivider()
                Text(
                    text = item.body,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue)
            ) {
                Text("Done")
            }
        }
    )
}
