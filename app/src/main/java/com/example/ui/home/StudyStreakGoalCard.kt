package com.example.ui.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.preferences.LocalAppPreferences
import com.example.core.ui.BackpackHaptics
import com.example.data.model.Submission
import com.example.data.model.UserProgress
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Smart Study Streak & Weekly Goal Ring card for Student Dashboard.
 * Derives progress directly from existing completed modules, submissions, and local study days
 * with zero backend schema changes.
 */
@Composable
fun StudyStreakGoalCard(
    userProgressList: List<UserProgress>,
    submissions: List<Submission>,
    onUpdateGoalMinutes: (Int) -> Unit = {}
) {
    val prefs = LocalAppPreferences.current
    val view = LocalView.current
    var showGoalPicker by remember { mutableStateOf(false) }

    val completedModules = remember(userProgressList) {
        userProgressList.sumOf { it.completedModuleIds.size }
    }
    val completedSubmissions = remember(submissions) { submissions.size }

    // Derive estimated study minutes from real backend learning activity (25m/module + 20m/submission + 15m/active day)
    val activeDaysCount = remember(prefs.activeStudyDates) {
        prefs.activeStudyDates.size.coerceAtLeast(1)
    }
    val streakDays = remember(prefs.activeStudyDates) {
        computeConsecutiveDayStreak(prefs.activeStudyDates)
    }
    val studyMinutes = remember(completedModules, completedSubmissions, activeDaysCount) {
        (completedModules * 25 + completedSubmissions * 20 + activeDaysCount * 15).coerceAtLeast(15)
    }
    val targetMinutes = prefs.weeklyGoalMinutes.coerceAtLeast(30)
    val rawProgress = (studyMinutes.toFloat() / targetMinutes.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "study_goal_ring"
    )
    val pct = (rawProgress * 100f).roundToInt()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("student_study_streak_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Animated Weekly Goal Ring
            Box(
                modifier = Modifier.size(78.dp),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = MaterialTheme.colorScheme.surfaceVariant
                val ringColor = if (rawProgress >= 1f) BackpackStatusGreen else BackpackPrimaryBlue
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 8.dp.toPx()
                    val diameter = size.minDimension - strokeWidth
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    val arcSize = Size(diameter, diameter)
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$pct%",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = if (rawProgress >= 1f) BackpackStatusGreen else BackpackPrimaryBlue
                    )
                    Text(
                        text = "Goal",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Weekly Study Goal",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Surface(
                        color = BackpackStatusOrange.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalFireDepartment,
                                contentDescription = null,
                                tint = BackpackStatusOrange,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$streakDays-day streak",
                                color = BackpackStatusOrange,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = "$studyMinutes / $targetMinutes learning mins this week",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (rawProgress >= 1f) "Target achieved!" else "${(targetMinutes - studyMinutes).coerceAtLeast(0)}m left to reach goal",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (rawProgress >= 1f) BackpackStatusGreen else BackpackPrimaryBlue
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable {
                                BackpackHaptics.lightTap(view)
                                showGoalPicker = !showGoalPicker
                            }
                            .testTag("study_goal_adjust_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Adjust weekly goal",
                            tint = BackpackPrimaryBlue,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Adjust", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BackpackPrimaryBlue)
                    }
                }

                if (showGoalPicker) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(120, 180, 300, 450).forEach { mins ->
                            FilterChip(
                                selected = targetMinutes == mins,
                                onClick = {
                                    BackpackHaptics.confirm(view)
                                    onUpdateGoalMinutes(mins)
                                    showGoalPicker = false
                                },
                                label = { Text("${mins / 60}h", fontSize = 11.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun computeConsecutiveDayStreak(dates: Set<String>): Int {
    if (dates.isEmpty()) return 1
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val cal = Calendar.getInstance()
    var streak = 0
    for (i in 0 until 60) {
        val key = sdf.format(cal.time)
        if (key in dates || i == 0) {
            streak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        } else {
            break
        }
    }
    return streak.coerceAtLeast(1)
}
