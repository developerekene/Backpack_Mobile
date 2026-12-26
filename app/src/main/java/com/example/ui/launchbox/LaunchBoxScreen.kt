package com.example.ui.launchbox

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ads.AdMobManager
import com.example.core.ads.BackpackBannerAd
import com.example.core.ads.findActivity
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.delay

/**
 * Native Backpack Lunch Box (matches Web's `/lunch` -> `LunchGames.tsx`).
 * Features Google AdMob Rewarded Ads (`ca-app-pub-5528750606185925/7114218895`),
 * study break brain games, mindful breathing reset, and virtual Lunch Points Perks Shop.
 * Purely device-local via SharedPreferences (`backpack_launchbox_prefs`) — zero new backend collections.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaunchBoxScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val prefs = remember { context.getSharedPreferences("backpack_launchbox_prefs", Context.MODE_PRIVATE) }

    var points by remember { mutableIntStateOf(prefs.getInt("points", 0)) }
    var adsWatched by remember { mutableIntStateOf(prefs.getInt("ads_watched", 0)) }
    var unlockedBadges by remember {
        mutableStateOf(prefs.getStringSet("unlocked_badges", emptySet()).orEmpty().toSet())
    }
    var hasCompletedActivity by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf("videos") } // videos | memory | trivia | reflex | breathe | rewards
    val snackbarHostState = remember { SnackbarHostState() }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    fun addPoints(delta: Int, reason: String) {
        points = (points + delta).coerceAtLeast(0)
        prefs.edit().putInt("points", points).apply()
        hasCompletedActivity = true
        toastMessage = if (delta >= 0) "+$delta Lunch Points — $reason" else "$delta Lunch Points — $reason"
    }

    fun redeemBadge(badgeId: String, cost: Int, name: String) {
        if (badgeId in unlockedBadges) return
        if (points < cost) {
            toastMessage = "Need ${cost - points} more Lunch Points to claim $name."
            return
        }
        points -= cost
        val next = unlockedBadges + badgeId
        unlockedBadges = next
        prefs.edit()
            .putInt("points", points)
            .putStringSet("unlocked_badges", next)
            .apply()
        toastMessage = "Claimed perk: $name!"
    }

    fun handleExit() {
        if (hasCompletedActivity) {
            AdMobManager.showInterstitialIfReady(activity) {
                onNavigateBack()
            }
        } else {
            onNavigateBack()
        }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        toastMessage = null
    }

    BackHandler { handleExit() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.LunchDining, contentDescription = null, tint = BackpackPrimaryBlue)
                        Column {
                            Text("Lunch Box", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("Casual Games, Sponsored Rewards & Focus Reset", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { handleExit() },
                        modifier = Modifier.testTag("launchbox_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Surface(
                        color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .testTag("launchbox_points_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Stars, contentDescription = null, tint = BackpackPrimaryBlue, modifier = Modifier.size(16.dp))
                            Text("$points PTS", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = BackpackPrimaryBlue)
                        }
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
            LunchBoxTabSelector(
                activeTab = activeTab,
                onSelectTab = { activeTab = it }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                LunchBoxTabBody(
                    activeTab = activeTab,
                    points = points,
                    adsWatched = adsWatched,
                    unlockedBadges = unlockedBadges,
                    onRewardedAdEarned = { awarded ->
                        adsWatched += 1
                        prefs.edit().putInt("ads_watched", adsWatched).apply()
                        addPoints(awarded, "Completed sponsored video ad!")
                    },
                    onAddPoints = { delta, reason -> addPoints(delta, reason) },
                    onStatusMessage = { msg -> toastMessage = msg },
                    onRedeem = { id, cost, name -> redeemBadge(id, cost, name) },
                    onJumpToWatchAd = { activeTab = "videos" }
                )

                Spacer(modifier = Modifier.height(8.dp))
                // Families-compliant clearly labeled AdMob Banner below game area
                BackpackBannerAd()
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/**
 * Embeddable Lunch Box section used inside Course Details ("Lunch Box" tab matching Web CourseDetails.tsx).
 */
@Composable
fun LunchBoxEmbeddedSection(
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("backpack_launchbox_prefs", Context.MODE_PRIVATE) }

    var points by remember { mutableIntStateOf(prefs.getInt("points", 0)) }
    var adsWatched by remember { mutableIntStateOf(prefs.getInt("ads_watched", 0)) }
    var unlockedBadges by remember {
        mutableStateOf(prefs.getStringSet("unlocked_badges", emptySet()).orEmpty().toSet())
    }
    var activeTab by remember { mutableStateOf("videos") }

    fun addPoints(delta: Int, reason: String) {
        points = (points + delta).coerceAtLeast(0)
        prefs.edit().putInt("points", points).apply()
        onShowMessage(if (delta >= 0) "+$delta Lunch Points — $reason" else "$delta Lunch Points — $reason")
    }

    fun redeemBadge(badgeId: String, cost: Int, name: String) {
        if (badgeId in unlockedBadges) return
        if (points < cost) {
            onShowMessage("Need ${cost - points} more Lunch Points to claim $name.")
            return
        }
        points -= cost
        val next = unlockedBadges + badgeId
        unlockedBadges = next
        prefs.edit()
            .putInt("points", points)
            .putStringSet("unlocked_badges", next)
            .apply()
        onShowMessage("Claimed perk: $name!")
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.LunchDining, contentDescription = null, tint = BackpackPrimaryBlue)
                    Column {
                        Text("Lunch Box & Casual Games", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Take a study break, watch optional ads, or play games", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Surface(
                    color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "$points PTS",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        color = BackpackPrimaryBlue,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        LunchBoxTabSelector(
            activeTab = activeTab,
            onSelectTab = { activeTab = it },
            horizontalPadding = 0.dp
        )

        LunchBoxTabBody(
            activeTab = activeTab,
            points = points,
            adsWatched = adsWatched,
            unlockedBadges = unlockedBadges,
            onRewardedAdEarned = { awarded ->
                adsWatched += 1
                prefs.edit().putInt("ads_watched", adsWatched).apply()
                addPoints(awarded, "Completed sponsored video ad!")
            },
            onAddPoints = { delta, reason -> addPoints(delta, reason) },
            onStatusMessage = onShowMessage,
            onRedeem = { id, cost, name -> redeemBadge(id, cost, name) },
            onJumpToWatchAd = { activeTab = "videos" }
        )

        BackpackBannerAd()
    }
}

@Composable
private fun LunchBoxTabSelector(
    activeTab: String,
    onSelectTab: (String) -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp
) {
    val tabs = remember {
        listOf(
            Triple("videos", "Watch Ad (+PTS)", Icons.Default.OndemandVideo),
            Triple("memory", "Memory Match", Icons.Default.GridView),
            Triple("trivia", "Trivia Dash", Icons.Default.Quiz),
            Triple("reflex", "Reflex Arcade", Icons.Default.Bolt),
            Triple("breathe", "Mindful Reset", Icons.Default.SelfImprovement),
            Triple("rewards", "Points Shop", Icons.Default.CardGiftcard)
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tabs.forEach { (id, label, icon) ->
            FilterChip(
                selected = activeTab == id,
                onClick = { onSelectTab(id) },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(label, fontWeight = FontWeight.SemiBold) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("launchbox_tab_$id")
            )
        }
    }
}

@Composable
private fun LunchBoxTabBody(
    activeTab: String,
    points: Int,
    adsWatched: Int,
    unlockedBadges: Set<String>,
    onRewardedAdEarned: (Int) -> Unit,
    onAddPoints: (Int, String) -> Unit,
    onStatusMessage: (String) -> Unit,
    onRedeem: (String, Int, String) -> Unit,
    onJumpToWatchAd: () -> Unit
) {
    when (activeTab) {
        "videos" -> LunchBoxWatchAdCard(
            adsWatchedToday = adsWatched,
            onRewardEarned = onRewardedAdEarned,
            onStatusMessage = onStatusMessage
        )
        "memory" -> MemoryMatchGame(onWin = { moves ->
            val earned = (160 - moves).coerceAtLeast(50)
            onAddPoints(earned, "Memory Match cleared in $moves moves!")
        })
        "trivia" -> StudyTriviaGame(
            points = points,
            onSpendPoints = { cost, reason -> onAddPoints(-cost, reason) },
            onCorrect = { onAddPoints(25, "Correct Trivia answer!") },
            onInsufficientPoints = { onStatusMessage("You need 50 Lunch Points for 50:50 Lifeline.") }
        )
        "reflex" -> ReflexTapGame(onFinish = { score ->
            val earned = (score * 4).coerceAtLeast(15)
            onAddPoints(earned, "Reflex Arcade score: $score hits!")
        })
        "breathe" -> FocusBreathingReset(onCompleteCycle = {
            onAddPoints(20, "Completed mindful breathing reset!")
        })
        "rewards" -> LunchBoxPointsShopCard(
            points = points,
            unlockedPerks = unlockedBadges,
            onRedeem = onRedeem,
            onJumpToWatchAd = onJumpToWatchAd
        )
    }
}

private data class MemoryCardModel(val id: Int, val symbol: String, val isFlipped: Boolean = false, val isMatched: Boolean = false)

@Composable
private fun MemoryMatchGame(onWin: (Int) -> Unit) {
    val symbols = remember { listOf("📚", "🔬", "🎓", "🌍", "💡", "🧮", "🚀", "🎨") }
    fun createDeck(): List<MemoryCardModel> =
        (symbols + symbols).shuffled().mapIndexed { idx, sym -> MemoryCardModel(id = idx, symbol = sym) }

    var cards by remember { mutableStateOf(createDeck()) }
    var firstIdx by remember { mutableStateOf<Int?>(null) }
    var secondIdx by remember { mutableStateOf<Int?>(null) }
    var moves by remember { mutableIntStateOf(0) }
    var won by remember { mutableStateOf(false) }

    LaunchedEffect(firstIdx, secondIdx) {
        val a = firstIdx
        val b = secondIdx
        if (a != null && b != null) {
            delay(650)
            val cardA = cards[a]
            val cardB = cards[b]
            cards = cards.mapIndexed { idx, card ->
                when (idx) {
                    a, b -> if (cardA.symbol == cardB.symbol) card.copy(isMatched = true, isFlipped = true)
                    else card.copy(isFlipped = false)
                    else -> card
                }
            }
            firstIdx = null
            secondIdx = null
            if (cards.all { it.isMatched } && !won) {
                won = true
                onWin(moves)
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Memory Match", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Match all 8 study pairs • Moves: $moves", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(
                    onClick = {
                        cards = createDeck()
                        firstIdx = null
                        secondIdx = null
                        moves = 0
                        won = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Reset", fontSize = 12.sp)
                }
            }

            if (won) {
                Surface(
                    color = BackpackStatusGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Board cleared in $moves moves! Tap Reset to play again.",
                        color = BackpackStatusGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in 0 until 4) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for (col in 0 until 4) {
                            val idx = row * 4 + col
                            val card = cards[idx]
                            val bgColor by animateColorAsState(
                                targetValue = when {
                                    card.isMatched -> BackpackStatusGreen.copy(alpha = 0.18f)
                                    card.isFlipped -> BackpackPrimaryBlue.copy(alpha = 0.16f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                label = "card_bg"
                            )
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !card.isFlipped && !card.isMatched && secondIdx == null) {
                                        cards = cards.mapIndexed { i, c -> if (i == idx) c.copy(isFlipped = true) else c }
                                        if (firstIdx == null) {
                                            firstIdx = idx
                                        } else {
                                            secondIdx = idx
                                            moves++
                                        }
                                    },
                                color = bgColor,
                                border = BorderStroke(
                                    1.dp,
                                    if (card.isMatched) BackpackStatusGreen else MaterialTheme.colorScheme.outlineVariant
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (card.isFlipped || card.isMatched) card.symbol else "?",
                                        fontSize = if (card.isFlipped || card.isMatched) 26.sp else 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (card.isFlipped || card.isMatched) Color.Unspecified else BackpackPrimaryBlue
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class TriviaQuestion(val question: String, val options: List<String>, val answerIndex: Int, val category: String)

@Composable
private fun StudyTriviaGame(
    points: Int,
    onSpendPoints: (Int, String) -> Unit,
    onCorrect: () -> Unit,
    onInsufficientPoints: () -> Unit
) {
    val questions = remember {
        listOf(
            TriviaQuestion("Which planet is known as the Red Planet?", listOf("Venus", "Mars", "Jupiter", "Mercury"), 1, "Astronomy"),
            TriviaQuestion("What is the chemical symbol for Gold?", listOf("Gd", "Ag", "Au", "Go"), 2, "Chemistry"),
            TriviaQuestion("Which data structure uses LIFO (Last In, First Out)?", listOf("Queue", "Stack", "Linked List", "Heap"), 1, "Computer Science"),
            TriviaQuestion("In what year did the World Wide Web become publicly available?", listOf("1985", "1991", "1998", "2001"), 1, "History"),
            TriviaQuestion("What is the derivative of x² with respect to x?", listOf("x", "2x", "x²", "2"), 1, "Mathematics"),
            TriviaQuestion("Which organ in the human body produces insulin?", listOf("Liver", "Kidney", "Pancreas", "Spleen"), 2, "Biology"),
            TriviaQuestion("Which continent has the largest number of countries?", listOf("Asia", "Europe", "Africa", "South America"), 2, "Geography"),
            TriviaQuestion("What does HTTP stand for?", listOf("HyperText Transfer Protocol", "High Transmission Text Path", "Host Terminal Transfer Process", "Hyperlink Text Tool Protocol"), 0, "Technology")
        )
    }

    var currentIndex by remember { mutableIntStateOf(0) }
    var selectedOption by remember { mutableStateOf<Int?>(null) }
    var hiddenOptions by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var streak by remember { mutableIntStateOf(0) }

    val q = questions[currentIndex % questions.size]

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = BackpackPrimaryBlue.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = q.category.uppercase(),
                        color = BackpackPrimaryBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (points < 50) {
                                onInsufficientPoints()
                            } else {
                                val wrong = q.options.indices.filter { it != q.answerIndex }.shuffled().take(2).toSet()
                                hiddenOptions = wrong
                                onSpendPoints(50, "Used 50:50 Lifeline")
                            }
                        },
                        enabled = selectedOption == null && hiddenOptions.isEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("50:50 (50 PTS)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Streak: $streak", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BackpackStatusOrange)
                }
            }

            Text(q.question, fontWeight = FontWeight.Bold, fontSize = 16.sp)

            q.options.forEachIndexed { idx, opt ->
                if (idx in hiddenOptions) return@forEachIndexed
                val isSelected = selectedOption == idx
                val isCorrect = idx == q.answerIndex
                val containerColor = when {
                    selectedOption == null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    isCorrect -> BackpackStatusGreen.copy(alpha = 0.2f)
                    isSelected -> BackpackStatusRed.copy(alpha = 0.2f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = selectedOption == null) {
                            selectedOption = idx
                            if (idx == q.answerIndex) {
                                streak++
                                onCorrect()
                            } else {
                                streak = 0
                            }
                        },
                    color = containerColor,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(opt, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (selectedOption != null && isCorrect) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Correct", tint = BackpackStatusGreen)
                        } else if (isSelected && !isCorrect) {
                            Icon(Icons.Default.Cancel, contentDescription = "Incorrect", tint = BackpackStatusRed)
                        }
                    }
                }
            }

            if (selectedOption != null) {
                Button(
                    onClick = {
                        selectedOption = null
                        hiddenOptions = emptySet()
                        currentIndex = (currentIndex + 1) % questions.size
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text("Next Question", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ReflexTapGame(onFinish: (Int) -> Unit) {
    var running by remember { mutableStateOf(false) }
    var timeLeft by remember { mutableIntStateOf(20) }
    var score by remember { mutableIntStateOf(0) }
    var activeCell by remember { mutableIntStateOf(4) }

    LaunchedEffect(running) {
        if (running) {
            timeLeft = 20
            score = 0
            activeCell = (0..8).random()
            while (timeLeft > 0 && running) {
                delay(1000)
                timeLeft--
            }
            if (running) {
                running = false
                onFinish(score)
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Reflex Arcade", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Tap the lit blue target as fast as you can!", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = if (running) "${timeLeft}s • $score" else "Score: $score",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    color = BackpackPrimaryBlue
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (r in 0 until 3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        for (c in 0 until 3) {
                            val idx = r * 3 + c
                            val isTarget = running && idx == activeCell
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(76.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = running) {
                                        if (idx == activeCell) {
                                            score++
                                            var next = (0..8).random()
                                            if (next == activeCell) next = (activeCell + 1) % 9
                                            activeCell = next
                                        }
                                    },
                                color = if (isTarget) BackpackPrimaryBlue else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isTarget) {
                                        Icon(Icons.Default.Bolt, contentDescription = "Target", tint = Color.White, modifier = Modifier.size(32.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { running = !running },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (running) BackpackStatusRed else BackpackPrimaryBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(if (running) "Stop Round" else "Start 20s Round", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FocusBreathingReset(onCompleteCycle: () -> Unit) {
    var active by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("Ready") }
    var countdown by remember { mutableIntStateOf(4) }
    var cyclesCompleted by remember { mutableIntStateOf(0) }

    LaunchedEffect(active) {
        if (!active) {
            phase = "Ready"
            countdown = 4
            return@LaunchedEffect
        }
        val phases = listOf("Inhale Slowly", "Hold Calmly", "Exhale Gently")
        while (active) {
            for (p in phases) {
                phase = p
                for (sec in 4 downTo 1) {
                    if (!active) break
                    countdown = sec
                    delay(1000)
                }
            }
            if (active) {
                cyclesCompleted++
                if (cyclesCompleted % 2 == 0) {
                    onCompleteCycle()
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("4-4-4 Focus Breathing", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(
                text = "Reset your mind between lectures. Complete 2 full cycles to earn +15 Launch Points.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Box(
                modifier = Modifier
                    .size(148.dp)
                    .clip(CircleShape)
                    .background(BackpackPrimaryBlue.copy(alpha = if (active) 0.2f else 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (active) "$countdown" else "4-4-4",
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = BackpackPrimaryBlue
                    )
                    Text(
                        text = phase,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Text("Cycles completed: $cyclesCompleted", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = { active = !active },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (active) BackpackStatusOrange else BackpackPrimaryBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(if (active) "Pause Breathing" else "Begin Focus Reset", fontWeight = FontWeight.Bold)
            }
        }
    }
}
