package com.example.ui.journal

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalView
import com.example.core.ads.BackpackNativeAdCard
import com.example.core.offline.OfflineArticleItem
import com.example.core.offline.OfflineReadingCache
import com.example.core.preferences.AppPreferencesStore
import com.example.core.ui.BackpackHaptics
import com.example.core.ui.BackpackPullToRefreshBox
import com.example.core.ui.CardListSkeletonLoader
import com.example.data.model.*
import com.example.ui.courses.BackpackImagePreview
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalScreen(
    viewModel: JournalViewModel,
    onNavigateBack: () -> Unit = {},
    isEmbeddedTab: Boolean = false,
    initialSelectedPostId: String? = null,
    onInitialPostHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val prefsStore = remember(context) { AppPreferencesStore.getInstance(context) }
    val appPrefs by prefsStore.preferences.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val visiblePosts by viewModel.visiblePosts.collectAsStateWithLifecycle()
    val manageableOrgs by viewModel.manageableOrgs.collectAsStateWithLifecycle()
    val affiliatedOrgs by viewModel.affiliatedOrgs.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val isLoaded by viewModel.isLoaded.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    val uid = userProfile?.userId.orEmpty()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFeed by remember { mutableStateOf("All") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedPostId by remember { mutableStateOf<String?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var editingPost by remember { mutableStateOf<JournalPost?>(null) }

    LaunchedEffect(initialSelectedPostId) {
        if (!initialSelectedPostId.isNullOrBlank()) {
            selectedPostId = initialSelectedPostId
            onInitialPostHandled()
        }
    }

    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }

    // Editor view
    if (showEditor || editingPost != null) {
        JournalEditorScreen(
            initialPost = editingPost,
            userProfile = userProfile,
            manageableOrgs = manageableOrgs,
            affiliatedOrgs = affiliatedOrgs,
            isSubmitting = isSubmitting,
            onUploadCover = { uri, cb -> viewModel.uploadCoverImage(uri, cb) },
            onSave = { draft ->
                if (editingPost != null) {
                    viewModel.updatePost(draft) { editingPost = null }
                } else {
                    viewModel.createPost(draft) { showEditor = false }
                }
            },
            onDismiss = {
                showEditor = false
                editingPost = null
            }
        )
        return
    }

    // Detail view
    val selectedPost = remember(visiblePosts, selectedPostId) {
        visiblePosts.firstOrNull { it.id == selectedPostId }
    }
    if (selectedPost != null) {
        JournalDetailScreen(
            post = selectedPost,
            userProfile = userProfile,
            canManage = viewModel.canManagePost(selectedPost),
            isSubmitting = isSubmitting,
            onNavigateBack = { selectedPostId = null },
            onEdit = { editingPost = selectedPost },
            onDelete = { viewModel.deletePost(selectedPost.id) { selectedPostId = null } },
            onToggleLike = { viewModel.toggleLike(selectedPost) },
            onAddComment = { text, onSent -> viewModel.addComment(selectedPost.id, text, onSent) },
            onDeleteComment = { commentId -> viewModel.deleteComment(selectedPost, commentId) },
            onShareRecorded = { viewModel.recordShare(selectedPost.id) },
            isEmbeddedTab = isEmbeddedTab
        )
        return
    }

    if (!isEmbeddedTab) {
        BackHandler { onNavigateBack() }
    }

    val pendingCount = remember(visiblePosts) { visiblePosts.count { it.approvalStatus == "pending" } }
    val feedTabs = remember {
        listOf("All", "Organization", "Personal", "My Posts")
    }

    val filteredPosts = remember(visiblePosts, selectedFeed, selectedCategory, searchQuery, uid) {
        val q = searchQuery.trim().lowercase()
        visiblePosts.filter { post ->
            val matchesFeed = when (selectedFeed) {
                "Organization" -> post.postKind == "organization" && post.isApproved
                "Personal" -> post.postKind == "personal" && post.isApproved
                "My Posts" -> post.authorId == uid
                else -> post.isApproved || post.authorId == uid
            }
            val matchesCategory = selectedCategory == "All" ||
                (post.category ?: "General").equals(selectedCategory, ignoreCase = true)
            val matchesQuery = q.isBlank() ||
                (post.title?.lowercase()?.contains(q) == true) ||
                (post.subtitle?.lowercase()?.contains(q) == true) ||
                post.authorName.lowercase().contains(q) ||
                post.content.lowercase().contains(q) ||
                post.tags.any { it.lowercase().contains(q) }
            matchesFeed && matchesCategory && matchesQuery
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = if (isEmbeddedTab) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!isEmbeddedTab) {
                TopAppBar(
                    title = {
                        Column {
                            Text("Backpack Journal", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(
                                text = "${visiblePosts.size} stories & campus updates",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("journal_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        Button(
                            onClick = { showEditor = true },
                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("journal_write_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Write", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isEmbeddedTab) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Journal",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                        )
                        Text(
                            text = "${visiblePosts.size} stories & campus updates",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { showEditor = true },
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("journal_write_button")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Write", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search journal articles, authors, tags...", fontSize = 14.sp) },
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
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("journal_search_input")
            )

            // Feed Tabs
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(feedTabs) { tab ->
                    val label = if (tab == "Pending" && pendingCount > 0) "Pending ($pendingCount)" else tab
                    FilterChip(
                        selected = selectedFeed == tab,
                        onClick = { selectedFeed = tab },
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BackpackPrimaryBlue,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("journal_feed_${tab.lowercase().replace(" ", "_")}")
                    )
                }
            }

            // Category Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(listOf("All") + LiveClassHelpers.JOURNAL_CATEGORIES) { cat ->
                    AssistChip(
                        onClick = { selectedCategory = cat },
                        label = {
                            Text(
                                text = cat,
                                fontSize = 11.sp,
                                fontWeight = if (selectedCategory == cat) FontWeight.Bold else FontWeight.Normal,
                                color = if (selectedCategory == cat) BackpackPrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    )
                }
            }

            BackpackPullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        isRefreshing = true
                        delay(500L)
                        isRefreshing = false
                        snackbarHostState.showSnackbar("Journal synced")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (!isLoaded && visiblePosts.isEmpty()) {
                    CardListSkeletonLoader(itemCount = 4)
                } else if (filteredPosts.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MenuBook,
                                contentDescription = null,
                                tint = BackpackPrimaryBlue.copy(alpha = 0.45f),
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) "No Matching Journal Entries" else "No Journal Entries Yet",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Share study notes, research highlights, or campus announcements by tapping Write.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val nativeAdSlotIndex = if (filteredPosts.size >= 2) 1 else filteredPosts.lastIndex
                    items(filteredPosts.size, key = { idx -> filteredPosts[idx].id }) { idx ->
                        val post = filteredPosts[idx]
                        val hasLiked = uid.isNotBlank() && uid in post.likes
                        val isSaved = post.id in appPrefs.bookmarkedJournalIds
                        JournalPostCard(
                            post = post,
                            hasLiked = hasLiked,
                            isBookmarked = isSaved,
                            onClick = { selectedPostId = post.id },
                            onToggleLike = {
                                BackpackHaptics.lightTap(view)
                                viewModel.toggleLike(post)
                            },
                            onToggleBookmark = {
                                BackpackHaptics.toggle(view)
                                val nowSaved = !isSaved
                                prefsStore.toggleJournalBookmark(post.id)
                                if (nowSaved) {
                                    OfflineReadingCache.saveItem(
                                        context,
                                        OfflineArticleItem(
                                            id = post.id,
                                            type = "journal",
                                            title = post.title?.ifBlank { null } ?: "Backpack Journal Story",
                                            subtitle = "By ${post.authorName} • ${post.category ?: "General"}",
                                            body = LiveClassHelpers.stripHtmlToPlainText(post.content),
                                            savedAtMs = System.currentTimeMillis()
                                        )
                                    )
                                } else {
                                    OfflineReadingCache.removeItem(context, post.id, "journal")
                                }
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (nowSaved) "Saved to Bookmarks & Offline Reader" else "Removed from Saved"
                                    )
                                }
                            },
                            onShare = {
                                viewModel.recordShare(post.id)
                                com.example.core.sharing.CalendarAndShareHelper.shareJournalPost(context, post)
                            }
                        )
                        if (idx == nativeAdSlotIndex) {
                            Spacer(modifier = Modifier.height(6.dp))
                            BackpackNativeAdCard()
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun JournalPostCard(
    post: JournalPost,
    hasLiked: Boolean,
    isBookmarked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleBookmark: () -> Unit,
    onShare: () -> Unit
) {
    val snippet = remember(post.content) { LiveClassHelpers.stripHtmlToPlainText(post.content) }
    val readTime = remember(post.content) { LiveClassHelpers.estimateReadingTime(post.content) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("journal_card_${post.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!post.coverImage.isNullOrBlank()) {
                BackpackImagePreview(
                    imageUrl = post.coverImage,
                    contentDescription = post.title ?: "Journal Cover",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(165.dp)
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                )
            }

            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = (post.category ?: "General").uppercase(),
                                color = BackpackPrimaryBlue,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (post.postKind == "organization") {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = post.orgName?.take(18) ?: "ORG",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (post.isFeatured) {
                            Surface(color = BackpackStatusOrange.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = "FEATURED",
                                    color = BackpackStatusOrange,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (post.approvalStatus != "approved") {
                            val c = if (post.approvalStatus == "rejected") BackpackStatusRed else BackpackStatusOrange
                            Surface(color = c.copy(alpha = 0.15f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = post.approvalStatus.uppercase(),
                                    color = c,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = readTime,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                post.title?.ifBlank { null }?.let {
                    Text(
                        text = it,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (snippet.isNotBlank()) {
                    Text(
                        text = snippet,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 19.sp
                    )
                }

                Text(
                    text = "By ${post.authorName} • ${post.createdAt.take(10).ifBlank { "Recent" }}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable(onClick = onToggleLike)
                                .padding(vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (hasLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Like",
                                tint = if (hasLiked) BackpackStatusRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("${post.likes.size}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ChatBubbleOutline,
                                contentDescription = "Comments",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("${post.comments.size}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleBookmark,
                            modifier = Modifier.testTag("journal_bookmark_${post.id}")
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = if (isBookmarked) "Remove bookmark" else "Save for offline reading",
                                tint = if (isBookmarked) BackpackPrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        if (post.isApproved) {
                            TextButton(
                                onClick = onShare,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
