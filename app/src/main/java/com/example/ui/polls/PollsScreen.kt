package com.example.ui.polls

import android.content.Intent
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
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.platform.LocalView
import com.example.core.preferences.AppPreferencesStore
import com.example.core.ui.BackpackHaptics
import com.example.core.ui.BackpackPullToRefreshBox
import com.example.core.ui.CardListSkeletonLoader
import com.example.data.model.*
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PollsScreen(
    viewModel: PollsViewModel,
    onNavigateBack: () -> Unit,
    initialSelectedPollId: String? = null,
    onInitialPollHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val prefsStore = remember(context) { AppPreferencesStore.getInstance(context) }
    val appPrefs by prefsStore.preferences.collectAsStateWithLifecycle()
    val visiblePolls by viewModel.visiblePolls.collectAsStateWithLifecycle()
    val allPolls by viewModel.allPolls.collectAsStateWithLifecycle()
    val myVotes by viewModel.myVotes.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val manageableOrgIds by viewModel.manageableOrgIds.collectAsStateWithLifecycle()
    val isLoaded by viewModel.isLoaded.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val pollVoters by viewModel.pollVoters.collectAsStateWithLifecycle()
    val isLoadingVoters by viewModel.isLoadingVoters.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("all") } // all | open | mine
    var pinnedPollId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var votersPoll by remember { mutableStateOf<PlatformPoll?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(actionMessage) {
        val msg = actionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessage()
    }

    LaunchedEffect(initialSelectedPollId) {
        if (!initialSelectedPollId.isNullOrBlank()) {
            selectedFilter = "all"
            pinnedPollId = initialSelectedPollId
            onInitialPollHandled()
        }
    }

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            delay(500)
            isRefreshing = false
        }
    }

    BackHandler { onNavigateBack() }

    val filteredPolls = remember(visiblePolls, allPolls, searchQuery, selectedFilter, userProfile, pinnedPollId) {
        val q = searchQuery.trim().lowercase()
        val uid = userProfile?.userId.orEmpty()
        val base = visiblePolls.toMutableList()
        val targetId = pinnedPollId
        if (!targetId.isNullOrBlank() && base.none { it.id == targetId }) {
            allPolls.firstOrNull { it.id == targetId }?.let { base.add(0, it) }
        }
        val filtered = base.filter { poll ->
            if (!targetId.isNullOrBlank() && poll.id == targetId && q.isBlank()) return@filter true
            val matchesFilter = when (selectedFilter) {
                "open" -> !PollHelpers.isPollClosed(poll)
                "mine" -> poll.authorId == uid
                else -> true
            }
            val matchesQuery = q.isBlank() ||
                poll.question.lowercase().contains(q) ||
                poll.description.orEmpty().lowercase().contains(q) ||
                poll.category.orEmpty().lowercase().contains(q) ||
                poll.authorName.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
        if (!targetId.isNullOrBlank()) {
            filtered.sortedByDescending { it.id == targetId }
        } else {
            filtered
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Backpack Polls",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("polls_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.testTag("polls_create_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddCircleOutline,
                            contentDescription = "Create Poll",
                            tint = BackpackPrimaryBlue
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        BackpackPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { isRefreshing = true },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!isLoaded) {
                CardListSkeletonLoader(itemCount = 4, modifier = Modifier.padding(16.dp))
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("polls_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search polls, topics, or authors...", fontSize = 13.sp) },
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
                                .testTag("polls_search_input")
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "all" to "All Polls (${visiblePolls.size})",
                                "open" to "Open",
                                "mine" to "My Polls"
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = selectedFilter == key,
                                    onClick = { selectedFilter = key },
                                    label = { Text(label, fontSize = 12.sp) },
                                    modifier = Modifier.testTag("polls_filter_$key")
                                )
                            }
                        }
                    }

                    if (filteredPolls.isEmpty()) {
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
                                        imageVector = Icons.Default.Poll,
                                        contentDescription = null,
                                        tint = BackpackPrimaryBlue,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Text(
                                        text = "No polls yet",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                    Text(
                                        text = "Create the first poll so all users can vote and share results.",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Button(
                                        onClick = { showCreateDialog = true },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("polls_empty_create_button")
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Create Poll", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredPolls, key = { it.id }) { poll ->
                            val existingVote = myVotes[poll.id]
                            val canManage = PollHelpers.canUserManagePoll(poll, userProfile, manageableOrgIds)
                            PlatformPollCardView(
                                poll = poll,
                                existingVote = existingVote,
                                canManage = canManage,
                                isSubmitting = isSubmitting,
                                isBookmarked = poll.id in appPrefs.bookmarkedPollIds,
                                onToggleBookmark = {
                                    BackpackHaptics.toggle(view)
                                    prefsStore.togglePollBookmark(poll.id)
                                },
                                onViewVoters = if (canManage) {
                                    {
                                        votersPoll = poll
                                        viewModel.loadPollVoters(poll.id)
                                    }
                                } else null,
                                onCastVote = { optIds, rating ->
                                    viewModel.castVote(poll, optIds, rating)
                                },
                                onToggleClose = { viewModel.toggleClosePoll(poll) },
                                onDelete = { viewModel.deletePoll(poll.id) },
                                onShare = {
                                    viewModel.recordShare(poll.id)
                                    val shareText = buildString {
                                        append(poll.question)
                                        append("\n\nVote on Backpack Polls:\nhttps://backpack-edu.com/polls/${poll.id}")
                                    }
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, poll.question)
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(sendIntent, "Share Poll"))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreatePollDialog(
            isSubmitting = isSubmitting,
            onDismiss = { showCreateDialog = false },
            onCreate = { draft ->
                viewModel.createPoll(draft) {
                    showCreateDialog = false
                }
            }
        )
    }

    votersPoll?.let { target ->
        PollVotersBreakdownSheet(
            poll = target,
            voters = pollVoters,
            isLoading = isLoadingVoters,
            onDismiss = {
                votersPoll = null
                viewModel.clearPollVoters()
            }
        )
    }
}

@Composable
fun PlatformPollCardView(
    poll: PlatformPoll,
    existingVote: PollVoteRecord?,
    canManage: Boolean,
    isSubmitting: Boolean,
    onCastVote: (List<String>, Int?) -> Unit,
    onToggleClose: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    darkSurface: Boolean = false,
    isBookmarked: Boolean = false,
    onToggleBookmark: (() -> Unit)? = null,
    onViewVoters: (() -> Unit)? = null
) {
    val view = LocalView.current
    val isClosed = PollHelpers.isPollClosed(poll)
    val hasVoted = existingVote != null && existingVote.optionIds.isNotEmpty()
    val showResults = PollHelpers.shouldShowResults(poll, hasVoted, canManage)
    val canEditVote = !isClosed && (!hasVoted || poll.allowVoteChange)

    var selectedOptionIds by remember(poll.id, existingVote?.optionIds) {
        mutableStateOf(existingVote?.optionIds ?: emptyList())
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val cardBg = if (darkSurface) Color(0xFF1E293B) else MaterialTheme.colorScheme.surface
    val titleColor = if (darkSurface) Color.White else MaterialTheme.colorScheme.onSurface
    val mutedColor = if (darkSurface) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant

    val totalCounts = remember(poll.options, poll.totalVotes) {
        val sum = poll.options.sumOf { it.voteCount }
        maxOf(sum, poll.totalVotes, 1)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("poll_card_${poll.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(
            1.dp,
            if (darkSurface) Color(0xFF334155) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = poll.formatLabel.uppercase(),
                            color = BackpackPrimaryBlue,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        color = (if (isClosed) BackpackStatusRed else BackpackStatusGreen).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = PollHelpers.formatTimeRemaining(poll).uppercase(),
                            color = if (isClosed) BackpackStatusRed else BackpackStatusGreen,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (poll.approvalStatus == "pending") {
                        Surface(
                            color = BackpackStatusOrange.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "PENDING",
                                color = BackpackStatusOrange,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onToggleBookmark != null) {
                        IconButton(
                            onClick = {
                                BackpackHaptics.toggle(view)
                                onToggleBookmark()
                            },
                            modifier = Modifier.testTag("poll_bookmark_${poll.id}")
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = if (isBookmarked) "Remove poll bookmark" else "Bookmark poll",
                                tint = if (isBookmarked) BackpackPrimaryBlue else mutedColor,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            BackpackHaptics.lightTap(view)
                            onShare()
                        },
                        modifier = Modifier.testTag("poll_share_${poll.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share poll",
                            tint = mutedColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = poll.question,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = titleColor
            )

            if (!poll.description.isNullOrBlank()) {
                Text(
                    text = poll.description,
                    fontSize = 12.sp,
                    color = mutedColor
                )
            }

            Text(
                text = "By ${poll.authorName} • ${poll.visibilityLabel}" +
                    if (poll.isAnonymous) " • Anonymous" else "",
                fontSize = 11.sp,
                color = mutedColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                poll.options.forEachIndexed { idx, opt ->
                    val isSelected = opt.id in selectedOptionIds
                    val pct = if (poll.totalVotes > 0) {
                        ((opt.voteCount * 100.0) / totalCounts).toInt().coerceIn(0, 100)
                    } else {
                        0
                    }

                    val animatedFraction by animateFloatAsState(
                        targetValue = pct / 100f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "poll_bar_${opt.id}"
                    )

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = canEditVote && !isSubmitting) {
                                if (poll.format == "multiple_choice") {
                                    BackpackHaptics.lightTap(view)
                                    val maxSel = poll.maxSelections ?: poll.options.size
                                    selectedOptionIds = if (isSelected) {
                                        selectedOptionIds - opt.id
                                    } else if (selectedOptionIds.size < maxSel) {
                                        selectedOptionIds + opt.id
                                    } else {
                                        selectedOptionIds
                                    }
                                } else {
                                    BackpackHaptics.confirm(view)
                                    selectedOptionIds = listOf(opt.id)
                                    val ratingVal = if (poll.format == "rating") idx + 1 else null
                                    onCastVote(listOf(opt.id), ratingVal)
                                }
                            }
                            .testTag("poll_option_${poll.id}_${opt.id}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) {
                            BackpackPrimaryBlue.copy(alpha = if (darkSurface) 0.25f else 0.12f)
                        } else {
                            if (darkSurface) Color(0xFF0F172A) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) BackpackPrimaryBlue else Color.Transparent
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = when {
                                            poll.format == "multiple_choice" && isSelected -> Icons.Default.CheckBox
                                            poll.format == "multiple_choice" -> Icons.Default.CheckBoxOutlineBlank
                                            isSelected -> Icons.Default.RadioButtonChecked
                                            else -> Icons.Default.RadioButtonUnchecked
                                        },
                                        contentDescription = null,
                                        tint = if (isSelected) BackpackPrimaryBlue else mutedColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = opt.label,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = titleColor
                                    )
                                }
                                if (showResults) {
                                    Text(
                                        text = "$pct% (${opt.voteCount})",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) BackpackPrimaryBlue else mutedColor
                                    )
                                }
                            }
                            if (showResults) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(mutedColor.copy(alpha = 0.2f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(animatedFraction.coerceIn(0f, 1f))
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(if (isSelected) BackpackPrimaryBlue else BackpackPrimaryBlue.copy(alpha = 0.6f))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (poll.format == "multiple_choice" && canEditVote) {
                Button(
                    onClick = {
                        BackpackHaptics.confirm(view)
                        onCastVote(selectedOptionIds, null)
                    },
                    enabled = selectedOptionIds.isNotEmpty() && !isSubmitting,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("poll_submit_multi_${poll.id}")
                ) {
                    Text(if (hasVoted) "Update Vote" else "Submit Vote", fontSize = 13.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${poll.totalVotes} ${if (poll.totalVotes == 1) "vote" else "votes"}" +
                        if (hasVoted) " • You voted" else "",
                    fontSize = 11.sp,
                    color = mutedColor
                )

                if (canManage) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (onViewVoters != null) {
                            TextButton(
                                onClick = {
                                    BackpackHaptics.lightTap(view)
                                    onViewVoters()
                                },
                                modifier = Modifier.testTag("poll_voters_${poll.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PeopleOutline,
                                    contentDescription = null,
                                    tint = BackpackPrimaryBlue,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Voters",
                                    fontSize = 12.sp,
                                    color = BackpackPrimaryBlue
                                )
                            }
                        }
                        TextButton(onClick = onToggleClose) {
                            Text(
                                text = if (isClosed) "Reopen" else "Close",
                                fontSize = 12.sp,
                                color = BackpackPrimaryBlue
                            )
                        }
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Text(
                                text = "Delete",
                                fontSize = 12.sp,
                                color = BackpackStatusRed
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Poll?") },
            text = { Text("This will permanently remove this poll and all recorded votes.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    }
                ) {
                    Text("Delete", color = BackpackStatusRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CreatePollDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onCreate: (PlatformPoll) -> Unit
) {
    var question by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("single_choice") }
    var visibility by remember { mutableStateOf("members") }
    var isAnonymous by remember { mutableStateOf(false) }
    var optionTexts by remember { mutableStateOf(listOf("", "")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Backpack Poll", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Poll Question") },
                    placeholder = { Text("Ask your class or community...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_poll_question_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Context (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Format", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PollHelpers.POLL_FORMATS.forEach { (key, label) ->
                        FilterChip(
                            selected = format == key,
                            onClick = {
                                format = key
                                if (key == "yes_no") optionTexts = listOf("Yes", "No")
                                else if (key == "rating") optionTexts = listOf("1 — Poor", "2 — Fair", "3 — Good", "4 — Very Good", "5 — Excellent")
                                else if (optionTexts.size < 2 || optionTexts == listOf("Yes", "No")) optionTexts = listOf("", "")
                            },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }

                if (format == "single_choice" || format == "multiple_choice") {
                    Text("Options", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    optionTexts.forEachIndexed { index, value ->
                        OutlinedTextField(
                            value = value,
                            onValueChange = { updated ->
                                optionTexts = optionTexts.toMutableList().also { it[index] = updated }
                            },
                            label = { Text("Option ${index + 1}") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (optionTexts.size < 6) {
                        TextButton(
                            onClick = { optionTexts = optionTexts + "" }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Option")
                        }
                    }
                }

                Text("Audience", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("members" to "Members", "public" to "Public").forEach { (key, label) ->
                        FilterChip(
                            selected = visibility == key,
                            onClick = { visibility = key },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }

                Text(
                    text = "Responses are saved with each voter's name and ID.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            val cleanOptions = remember(format, optionTexts) {
                if (format == "yes_no" || format == "rating") {
                    PollHelpers.defaultOptionsForFormat(format, "opt_${System.currentTimeMillis()}")
                } else {
                    optionTexts.mapIndexedNotNull { i, text ->
                        val clean = text.trim()
                        if (clean.isBlank()) null
                        else PollOption(id = "opt_${System.currentTimeMillis()}_${i + 1}", label = clean, voteCount = 0)
                    }
                }
            }
            Button(
                onClick = {
                    onCreate(
                        PlatformPoll(
                            question = question.trim(),
                            description = description.trim().ifBlank { null },
                            format = format,
                            options = cleanOptions,
                            maxSelections = if (format == "multiple_choice") minOf(3, cleanOptions.size) else null,
                            visibility = visibility,
                            resultVisibility = "always",
                            isAnonymous = isAnonymous,
                            allowVoteChange = true
                        )
                    )
                },
                enabled = !isSubmitting && question.trim().isNotBlank() && cleanOptions.size >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                modifier = Modifier.testTag("create_poll_submit_button")
            ) {
                Text("Publish Poll")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
