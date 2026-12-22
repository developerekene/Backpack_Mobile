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
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.delay

/**
 * Native Backpack Launch Box (matches Web's `/lunch` -> `LunchGames.tsx`).
 * Study break brain games, focus breathing reset, and local Launch Points & Badges store.
 * Purely device-local via SharedPreferences (`backpack_launchbox_prefs`) — zero new backend collections.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaunchBoxScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("backpack_launchbox_prefs", Context.MODE_PRIVATE) }

    var points by remember { mutableIntStateOf(prefs.getInt("points", 0)) }
    var unlockedBadges by remember {
        mutableStateOf(prefs.getStringSet("unlocked_badges", emptySet()).orEmpty().toSet())
    }
    var activeTab by remember { mutableStateOf("memory") } // memory | trivia | reflex | breathe | rewards
    val snackbarHostState = remember { SnackbarHostState() }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    fun addPoints(delta: Int, reason: String) {
        points += delta
        prefs.edit().putInt("points", points).apply()
        toastMessage = "+$delta Launch Points — $reason"
    }

    fun redeemBadge(badgeId: String, cost: Int, name: String) {
        if (badgeId in unlockedBadges) return
        if (points < cost) {
            toastMessage = "Need ${cost - points} more Launch Points to unlock $name."
            return
        }
        points -= cost
        val next = unlockedBadges + badgeId
        unlockedBadges = next
        prefs.edit()
            .putInt("points", points)
            .putStringSet("unlocked_badges", next)
            .apply()
        toastMessage = "Unlocked badge: $name!"
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        toastMessage = null
    }

    BackHandler { onNavigateBack() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.RocketLaunch, contentDescription = null, tint = BackpackPrimaryBlue)
                        Column {
                            Text("Launch Box", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("Study Break Games & Focus Reset", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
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
                            Text("$points pts", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = BackpackPrimaryBlue)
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
            // Game selector strip
            val tabs = listOf(
                Triple("memory", "Memory", Icons.Default.GridView),
                Triple("trivia", "Trivia", Icons.Default.Quiz),
                Triple("reflex", "Reflex", Icons.Default.Bolt),
                Triple("breathe", "Focus Breath", Icons.Default.SelfImprovement),
                Triple("rewards", "Rewards", Icons.Default.EmojiEvents)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEach { (id, label, icon) ->
                    FilterChip(
                        selected = activeTab == id,
                        onClick = { activeTab = id },
                        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(label, fontWeight = FontWeight.SemiBold) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("launchbox_tab_$id")
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (activeTab) {
                    "memory" -> MemoryMatchGame(onWin = { moves ->
                        val earned = (60 - moves).coerceAtLeast(25)
                        addPoints(earned, "Memory Match cleared in $moves moves!")
                    })
                    "trivia" -> StudyTriviaGame(onCorrect = { addPoints(20, "Correct Trivia answer!") })
                    "reflex" -> ReflexTapGame(onFinish = { score ->
                        val earned = (score * 3).coerceAtLeast(10)
                        addPoints(earned, "Reflex score: $score hits!")
                    })
                    "breathe" -> FocusBreathingReset(onCompleteCycle = {
                        addPoints(15, "Completed focus breathing session!")
                    })
                    "rewards" -> LaunchBoxRewardsStore(
                        points = points,
                        unlockedBadges = unlockedBadges,
                        onRedeem = { id, cost, name -> redeemBadge(id, cost, name) }
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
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
private fun StudyTriviaGame(onCorrect: () -> Unit) {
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
                Text("Streak: $streak 🔥", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BackpackStatusOrange)
            }

            Text(q.question, fontWeight = FontWeight.Bold, fontSize = 16.sp)

            q.options.forEachIndexed { idx, opt ->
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

@Composable
private fun LaunchBoxRewardsStore(
    points: Int,
    unlockedBadges: Set<String>,
    onRedeem: (String, Int, String) -> Unit
) {
    val badges = remember {
        listOf(
            Triple("focus_rookie", 30, "Focus Rookie 🧠"),
            Triple("trivia_scholar", 60, "Trivia Scholar 🎓"),
            Triple("memory_ace", 100, "Memory Ace ⚡"),
            Triple("launch_champion", 200, "Launch Champion 🚀")
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Launch Box Badges", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(
                text = "You have $points Launch Points. Earn more by playing study break games!",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            badges.forEach { (id, cost, title) ->
                val isUnlocked = id in unlockedBadges
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                text = if (isUnlocked) "Unlocked on your device" else "$cost Launch Points",
                                fontSize = 12.sp,
                                color = if (isUnlocked) BackpackStatusGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isUnlocked) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Unlocked", tint = BackpackStatusGreen)
                        } else {
                            OutlinedButton(
                                onClick = { onRedeem(id, cost, title) },
                                enabled = points >= cost,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Unlock", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
