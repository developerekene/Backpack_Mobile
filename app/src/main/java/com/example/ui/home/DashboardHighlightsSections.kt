package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.preferences.LocalAppPreferences
import com.example.core.ui.BackpackHaptics
import com.example.data.model.AppEvent
import com.example.data.model.JournalPost
import com.example.data.model.PlatformPoll
import com.example.data.model.PollVoteRecord
import com.example.ui.courses.BackpackImagePreview
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusRed

/**
 * Shared Dashboard Highlights rendered as smooth horizontal carousels across Student,
 * Instructor, and Organization dashboards:
 * 1. Events Happening Now
 * 2. Top 3 Latest Polls (View, Vote & Share only — poll creation stays exclusively in Menu -> Polls)
 * 3. Top 3 Latest Published Journal Posts (with quick bookmarking)
 */
fun LazyListScope.dashboardHighlightsSections(
    liveEventsNow: List<AppEvent>,
    latestPolls: List<PlatformPoll>,
    pollVotes: Map<String, PollVoteRecord> = emptyMap(),
    isPollSubmitting: Boolean = false,
    latestJournalPosts: List<JournalPost>,
    onOpenEvent: (AppEvent) -> Unit,
    onOpenAllEvents: () -> Unit,
    onCastPollVote: (PlatformPoll, List<String>, Int?) -> Unit = { _, _, _ -> },
    onSharePoll: (PlatformPoll) -> Unit = {},
    onTogglePollBookmark: (PlatformPoll) -> Unit = {},
    onOpenJournalPost: (JournalPost) -> Unit,
    onToggleJournalBookmark: (JournalPost) -> Unit = {},
    onOpenAllJournal: () -> Unit
) {
    // 1. Events Happening Now Carousel
    item(key = "dash_live_events_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (liveEventsNow.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(BackpackStatusRed)
                    )
                }
                Text(
                    text = "Events Happening Now",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            TextButton(
                onClick = onOpenAllEvents,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("dashboard_view_all_events_btn")
            ) {
                Text("All Events", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }

    if (liveEventsNow.isEmpty()) {
        item(key = "dash_live_events_empty") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAllEvents)
                    .testTag("dashboard_live_events_empty_card"),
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = BackpackPrimaryBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Event,
                                contentDescription = null,
                                tint = BackpackPrimaryBlue,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "No live events right now",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Tap to view upcoming live sessions & campus events",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Open Events",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        item(key = "dash_live_events_carousel") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_live_events_carousel")
            ) {
                items(liveEventsNow, key = { "dash_live_evt_${it.id}" }) { evt ->
                    val widthMod = if (liveEventsNow.size == 1) Modifier.fillParentMaxWidth() else Modifier.width(296.dp)
                    DashboardLiveEventNowCard(
                        event = evt,
                        onOpen = { onOpenEvent(evt) },
                        modifier = widthMod
                    )
                }
            }
        }
    }

    // 2. Top 3 Latest Polls Horizontal Carousel (View, Vote & Share only — no create CTA on Dashboard)
    item(key = "dash_polls_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Latest Polls",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            if (latestPolls.isNotEmpty()) {
                val count = latestPolls.take(3).size
                Text(
                    text = if (count > 1) "Swipe • $count polls" else "1 poll",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (latestPolls.isEmpty()) {
        item(key = "dash_polls_empty") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_polls_empty_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = BackpackPrimaryBlue.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Poll,
                            contentDescription = null,
                            tint = BackpackPrimaryBlue,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("No polls yet", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = "Polls created in the Polls menu will appear here for everyone to vote.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    } else {
        item(key = "dash_polls_carousel") {
            val topPolls = latestPolls.take(3)
            val prefs = LocalAppPreferences.current
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_polls_carousel")
            ) {
                items(topPolls, key = { "dash_poll_${it.id}" }) { poll ->
                    val widthMod = if (topPolls.size == 1) Modifier.fillParentMaxWidth() else Modifier.width(310.dp)
                    Box(modifier = widthMod) {
                        com.example.ui.polls.PlatformPollCardView(
                            poll = poll,
                            existingVote = pollVotes[poll.id],
                            canManage = false,
                            isSubmitting = isPollSubmitting,
                            isBookmarked = poll.id in prefs.bookmarkedPollIds,
                            onToggleBookmark = { onTogglePollBookmark(poll) },
                            onCastVote = { optIds, rating -> onCastPollVote(poll, optIds, rating) },
                            onToggleClose = {},
                            onDelete = {},
                            onShare = { onSharePoll(poll) }
                        )
                    }
                }
            }
        }
    }

    // 3. Top 3 Latest Published Journal Posts Horizontal Carousel
    item(key = "dash_journal_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Latest on Backpack Journal",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            TextButton(
                onClick = onOpenAllJournal,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("dashboard_view_all_journal_btn")
            ) {
                Text("All Posts", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }

    if (latestJournalPosts.isEmpty()) {
        item(key = "dash_journal_empty") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAllJournal)
                    .testTag("dashboard_journal_empty_card"),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text("No published stories yet", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = "Open Backpack Journal to read updates or publish your own post.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = "Open Journal", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    } else {
        item(key = "dash_journal_carousel") {
            val topPosts = latestJournalPosts.take(3)
            val prefs = LocalAppPreferences.current
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_journal_carousel")
            ) {
                items(topPosts, key = { "dash_journal_${it.id}" }) { post ->
                    val widthMod = if (topPosts.size == 1) Modifier.fillParentMaxWidth() else Modifier.width(292.dp)
                    DashboardJournalPostCard(
                        post = post,
                        isBookmarked = post.id in prefs.bookmarkedJournalIds,
                        onToggleBookmark = { onToggleJournalBookmark(post) },
                        onClick = { onOpenJournalPost(post) },
                        modifier = widthMod
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardLiveEventNowCard(
    event: AppEvent,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    Card(
        modifier = modifier
            .clickable {
                BackpackHaptics.lightTap(view)
                onOpen()
            }
            .testTag("dashboard_live_event_card_${event.id}"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = BackpackStatusRed,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                        Text(
                            text = "LIVE NOW",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                Text(
                    text = "${event.attendees.size.coerceAtLeast(1)} watching",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = event.title,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                event.subject.ifBlank { null },
                event.orgName?.ifBlank { null }
            ).joinToString(" • ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = {
                    BackpackHaptics.confirm(view)
                    onOpen()
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Join Live Event", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun DashboardJournalPostCard(
    post: JournalPost,
    isBookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    Card(
        modifier = modifier
            .clickable {
                BackpackHaptics.lightTap(view)
                onClick()
            }
            .testTag("dashboard_journal_card_${post.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val cover = post.coverImage?.ifBlank { null }
                if (cover != null) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                    ) {
                        BackpackImagePreview(
                            imageUrl = cover,
                            contentDescription = post.title ?: "Journal cover",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Surface(
                        color = BackpackPrimaryBlue.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Article,
                                contentDescription = null,
                                tint = BackpackPrimaryBlue,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val categoryText = post.category?.ifBlank { null } ?: "Journal"
                    Text(
                        text = categoryText.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = BackpackPrimaryBlue
                    )
                    Text(
                        text = post.title?.ifBlank { null } ?: post.content.take(70),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        BackpackHaptics.toggle(view)
                        onToggleBookmark()
                    },
                    modifier = Modifier.testTag("dashboard_journal_bookmark_${post.id}")
                ) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = if (isBookmarked) "Remove bookmark" else "Save for later",
                        tint = if (isBookmarked) BackpackPrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val meta = listOfNotNull(
                post.authorName.ifBlank { null },
                post.createdAt.take(10).ifBlank { null }
            ).joinToString(" • ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
