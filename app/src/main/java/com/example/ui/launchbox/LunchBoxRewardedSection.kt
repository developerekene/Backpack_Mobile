package com.example.ui.launchbox

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ads.AdMobManager
import com.example.core.ads.FamiliesAdHeaderBadge
import com.example.core.ads.findActivity
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange

/**
 * Families-policy-compliant AdMob Rewarded Ad card for Lunch Box
 * (`ca-app-pub-5528750606185925/7114218895`).
 * Clearly labeled as a Sponsored Advertisement and 100% opt-in.
 */
@Composable
fun LunchBoxWatchAdCard(
    adsWatchedToday: Int,
    onRewardEarned: (Int) -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val isRewardedReady by AdMobManager.isRewardedReady.collectAsStateWithLifecycle()
    val isRewardedLoading by AdMobManager.isRewardedLoading.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        AdMobManager.preloadRewarded(context)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lunchbox_rewarded_ad_card"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FamiliesAdHeaderBadge(subtitle = "Sponsored Rewarded Video Ad · Optional")

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(BackpackStatusGreen.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.OndemandVideo,
                        contentDescription = null,
                        tint = BackpackStatusGreen,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Watch a Sponsored Ad for Lunch Points",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "Earn +50 Lunch Points when you finish watching a short, family-safe AdMob video.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stars,
                            contentDescription = null,
                            tint = BackpackStatusOrange,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Reward: +50 Lunch Points",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                    Text(
                        text = "Watched: $adsWatchedToday",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        AdMobManager.showRewardedAd(
                            activity = activity,
                            onRewardEarned = { amount ->
                                val awarded = amount.coerceAtLeast(50)
                                onRewardEarned(awarded)
                            },
                            onClosedWithoutReward = {
                                onStatusMessage("Ad closed before completion — finish watching to earn Lunch Points.")
                            },
                            onUnavailable = { msg ->
                                onStatusMessage(msg)
                            }
                        )
                    },
                    enabled = !isRewardedLoading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRewardedReady) BackpackStatusGreen else BackpackPrimaryBlue,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lunchbox_watch_rewarded_ad_btn")
                ) {
                    if (isRewardedLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Loading Sponsored Ad...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    } else {
                        Icon(
                            imageVector = Icons.Default.PlayCircleOutline,
                            contentDescription = "Watch Sponsored Ad",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRewardedReady) "Watch Ad (+50 PTS)" else "Load & Watch Ad (+50 PTS)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                if (!isRewardedReady && !isRewardedLoading) {
                    OutlinedButton(
                        onClick = {
                            AdMobManager.preloadRewarded(context)
                            onStatusMessage("Refreshing sponsored video ad...")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("lunchbox_reload_ad_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reload Ad",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = "Optional sponsored advertisement powered by Google AdMob (G-rated, child-safe). You can also earn Lunch Points for free by playing any Lunch Box game.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class LunchBoxPerkItem(
    val id: String,
    val title: String,
    val description: String,
    val cost: Int,
    val icon: ImageVector
)

/**
 * Web LunchGames.tsx Points Shop parity — strictly virtual Lunch Points only (no real money / no IAP).
 */
@Composable
fun LunchBoxPointsShopCard(
    points: Int,
    unlockedPerks: Set<String>,
    onRedeem: (String, Int, String) -> Unit,
    onJumpToWatchAd: () -> Unit
) {
    val perks = remember {
        listOf(
            LunchBoxPerkItem(
                id = "campus_snack_voucher",
                title = "Campus Snack Voucher",
                description = "Unlocks a fun campus break voucher badge for your study streak.",
                cost = 300,
                icon = Icons.Default.LocalCafe
            ),
            LunchBoxPerkItem(
                id = "assignment_grace_pass",
                title = "Assignment Grace Pass",
                description = "24-hour study break grace pass badge for course modules.",
                cost = 500,
                icon = Icons.Default.ConfirmationNumber
            ),
            LunchBoxPerkItem(
                id = "golden_avatar_glow",
                title = "Golden Avatar Glow",
                description = "Unlocks a golden scholar highlight badge in Lunch Box.",
                cost = 750,
                icon = Icons.Default.AutoAwesome
            ),
            LunchBoxPerkItem(
                id = "distinction_scholar",
                title = "Distinction Scholar Badge",
                description = "Unlocks the Lunch Box Distinction Scholar achievement.",
                cost = 1000,
                icon = Icons.Default.WorkspacePremium
            ),
            LunchBoxPerkItem(
                id = "focus_rookie",
                title = "Focus Rookie",
                description = "Starter badge for taking mindful study breaks.",
                cost = 30,
                icon = Icons.Default.Psychology
            ),
            LunchBoxPerkItem(
                id = "trivia_scholar",
                title = "Trivia Scholar",
                description = "Earned by sharpening your knowledge in Trivia Dash.",
                cost = 60,
                icon = Icons.Default.School
            ),
            LunchBoxPerkItem(
                id = "memory_ace",
                title = "Memory Ace",
                description = "Awarded for quick pair matching in Memory Match.",
                cost = 100,
                icon = Icons.Default.Bolt
            ),
            LunchBoxPerkItem(
                id = "lunch_champion",
                title = "Lunch Champion",
                description = "Master of Backpack Lunch Box study break games.",
                cost = 200,
                icon = Icons.Default.EmojiEvents
            )
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Lunch Points Perks Shop", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        text = "Balance: $points Lunch Points (virtual points only — no real-money purchase).",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedButton(
                onClick = onJumpToWatchAd,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("lunchbox_shop_watch_ad_shortcut")
            ) {
                Icon(Icons.Default.OndemandVideo, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Need Points? Watch Optional Ad (+50 PTS)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            perks.forEach { perk ->
                val isUnlocked = perk.id in unlockedPerks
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BackpackPrimaryBlue.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = perk.icon,
                                    contentDescription = null,
                                    tint = BackpackPrimaryBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(perk.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    text = perk.description,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (isUnlocked) "Claimed on your device" else "${perk.cost} Lunch Points",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isUnlocked) BackpackStatusGreen else BackpackStatusOrange
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (isUnlocked) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Claimed", tint = BackpackStatusGreen)
                        } else {
                            OutlinedButton(
                                onClick = { onRedeem(perk.id, perk.cost, perk.title) },
                                enabled = points >= perk.cost,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("lunchbox_redeem_${perk.id}")
                            ) {
                                Text("Claim", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
