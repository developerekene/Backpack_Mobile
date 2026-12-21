package com.example.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AppEvent
import com.example.data.model.CourseItem
import com.example.data.model.JournalPost
import com.example.data.model.ScheduleEvent
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed

/**
 * Zero-extra-Firestore-query Global Quick Search overlay filtering already-loaded
 * Courses, Live Events, Timetable Classes, and Journal Articles instantaneously.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchOverlay(
    courses: List<CourseItem>,
    events: List<AppEvent>,
    scheduleEvents: List<ScheduleEvent>,
    journalPosts: List<JournalPost>,
    recentSearches: List<String>,
    onSaveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onSelectCourse: (CourseItem) -> Unit,
    onSelectEvent: (AppEvent) -> Unit,
    onSelectScheduleClass: (ScheduleEvent) -> Unit,
    onSelectJournalPost: (JournalPost) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Courses", "Events", "Classes", "Journal")

    BackHandler { onDismiss() }

    val trimmed = query.trim().lowercase()

    val matchedCourses = remember(courses, trimmed, selectedFilter) {
        if (trimmed.isBlank() || (selectedFilter != "All" && selectedFilter != "Courses")) emptyList()
        else courses.filter {
            it.title.lowercase().contains(trimmed) ||
                it.description.lowercase().contains(trimmed) ||
                it.instructorName.orEmpty().lowercase().contains(trimmed)
        }.take(12)
    }

    val matchedEvents = remember(events, trimmed, selectedFilter) {
        if (trimmed.isBlank() || (selectedFilter != "All" && selectedFilter != "Events")) emptyList()
        else events.filter {
            it.title.lowercase().contains(trimmed) ||
                it.description.orEmpty().lowercase().contains(trimmed) ||
                it.subject.lowercase().contains(trimmed) ||
                it.orgName.orEmpty().lowercase().contains(trimmed)
        }.take(12)
    }

    val matchedClasses = remember(scheduleEvents, trimmed, selectedFilter) {
        if (trimmed.isBlank() || (selectedFilter != "All" && selectedFilter != "Classes")) emptyList()
        else scheduleEvents.filter {
            it.title.lowercase().contains(trimmed) ||
                it.date.lowercase().contains(trimmed)
        }.take(12)
    }

    val matchedPosts = remember(journalPosts, trimmed, selectedFilter) {
        if (trimmed.isBlank() || (selectedFilter != "All" && selectedFilter != "Journal")) emptyList()
        else journalPosts.filter {
            it.title.orEmpty().lowercase().contains(trimmed) ||
                it.content.lowercase().contains(trimmed) ||
                it.authorName.lowercase().contains(trimmed) ||
                it.category.orEmpty().lowercase().contains(trimmed)
        }.take(12)
    }

    val totalCount = matchedCourses.size + matchedEvents.size + matchedClasses.size + matchedPosts.size

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("global_search_overlay"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Search Input Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("global_search_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close Search")
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search courses, events, classes, journal...", fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = BackpackPrimaryBlue) },
                    trailingIcon = {
                        if (query.isNotBlank()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("global_search_input")
                )
            }

            // Category Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filters.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(top = 6.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (trimmed.isBlank()) {
                    if (recentSearches.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Recent Searches", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                TextButton(onClick = onClearRecentSearches) {
                                    Text("Clear", fontSize = 12.sp)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                recentSearches.forEach { term ->
                                    AssistChip(
                                        onClick = { query = term },
                                        label = { Text(term, fontSize = 12.sp) },
                                        leadingIcon = {
                                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Instant Backpack Search", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    text = "Search across ${courses.size} courses, ${events.size} events, ${scheduleEvents.size} classes, and ${journalPosts.size} journal entries instantly.",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else if (totalCount == 0) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SearchOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text("No results for \"$query\"", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(
                                    text = "Try a different course name, event topic, or author.",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    if (matchedCourses.isNotEmpty()) {
                        item { SearchSectionTitle("Courses (${matchedCourses.size})") }
                        items(matchedCourses, key = { "c_${it.id}" }) { course ->
                            SearchResultCard(
                                icon = Icons.Default.Class,
                                iconColor = BackpackPrimaryBlue,
                                title = course.title,
                                subtitle = course.instructorName?.ifBlank { null } ?: "Backpack Course",
                                badge = "COURSE",
                                onClick = {
                                    onSaveRecentSearch(query)
                                    onSelectCourse(course)
                                }
                            )
                        }
                    }

                    if (matchedEvents.isNotEmpty()) {
                        item { SearchSectionTitle("Live Events (${matchedEvents.size})") }
                        items(matchedEvents, key = { "e_${it.id}" }) { evt ->
                            SearchResultCard(
                                icon = Icons.Default.Event,
                                iconColor = if (evt.liveSessionActive) BackpackStatusRed else BackpackPrimaryBlue,
                                title = evt.title,
                                subtitle = "${evt.date.ifBlank { "Scheduled" }} • ${evt.orgName?.ifBlank { null } ?: evt.categoryLabel}",
                                badge = if (evt.liveSessionActive) "LIVE" else "EVENT",
                                onClick = {
                                    onSaveRecentSearch(query)
                                    onSelectEvent(evt)
                                }
                            )
                        }
                    }

                    if (matchedClasses.isNotEmpty()) {
                        item { SearchSectionTitle("Scheduled Classes (${matchedClasses.size})") }
                        items(matchedClasses, key = { "s_${it.id}" }) { sched ->
                            SearchResultCard(
                                icon = Icons.Default.Schedule,
                                iconColor = BackpackStatusOrange,
                                title = sched.title,
                                subtitle = "${sched.date} • ${sched.time} (${sched.durationMins}m)",
                                badge = "CLASS",
                                onClick = {
                                    onSaveRecentSearch(query)
                                    onSelectScheduleClass(sched)
                                }
                            )
                        }
                    }

                    if (matchedPosts.isNotEmpty()) {
                        item { SearchSectionTitle("Backpack Journal (${matchedPosts.size})") }
                        items(matchedPosts, key = { "j_${it.id}" }) { post ->
                            SearchResultCard(
                                icon = Icons.Default.MenuBook,
                                iconColor = BackpackPrimaryBlue,
                                title = post.title?.ifBlank { null } ?: "Journal Entry",
                                subtitle = "By ${post.authorName} • ${post.category ?: "Article"}",
                                badge = "JOURNAL",
                                onClick = {
                                    onSaveRecentSearch(query)
                                    onSelectJournalPost(post)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSectionTitle(title: String) {
    Text(
        text = title,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 13.sp,
        color = BackpackPrimaryBlue,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun SearchResultCard(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    subtitle: String,
    badge: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = iconColor.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = badge,
                    color = iconColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
