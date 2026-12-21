package com.example.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BackpackDarkBorder
import com.example.ui.theme.BackpackLightCardBorder
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackPrimaryBrightBlue
import com.example.ui.theme.BackpackSkyAccent
import com.example.ui.theme.BackpackStatusRed

/**
 * Floating pill-style bottom navigation dock with 20.dp outer margin all around,
 * Backpack brand gradient active tab pills, smooth spring motion, and system gesture-bar safety.
 */
@Composable
fun BackpackBottomNavigationBar(
    tabs: List<NavTab>,
    selectedTab: Int,
    liveEventsCount: Int,
    isDarkMode: Boolean,
    onSelectTab: (NavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val dockContainerColor = if (isDarkMode) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val dockBorderColor = if (isDarkMode) {
        BackpackDarkBorder.copy(alpha = 0.9f)
    } else {
        BackpackLightCardBorder
    }
    val activePillBrush = if (isDarkMode) {
        Brush.linearGradient(
            colors = listOf(
                BackpackPrimaryBlue,
                BackpackPrimaryBrightBlue
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                BackpackPrimaryBlue,
                BackpackPrimaryBrightBlue
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag("bottom_navigation_bar"),
            shape = RoundedCornerShape(28.dp),
            color = dockContainerColor,
            shadowElevation = if (isDarkMode) 14.dp else 10.dp,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, dockBorderColor)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val isSelected = selectedTab == tab.index
                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.08f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "tab_icon_scale_${tab.index}"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        label = "tab_content_color_${tab.index}"
                    )
                    val itemShape = RoundedCornerShape(22.dp)

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 54.dp)
                            .clip(itemShape)
                            .then(
                                if (isSelected) {
                                    Modifier.background(brush = activePillBrush, shape = itemShape)
                                } else {
                                    Modifier.background(Color.Transparent, shape = itemShape)
                                }
                            )
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 4.dp, vertical = 7.dp)
                            .testTag("nav_tab_${tab.label.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label,
                                    tint = contentColor,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .scale(iconScale)
                                )
                                if (tab.index == 2 && liveEventsCount > 0) {
                                    Surface(
                                        color = BackpackStatusRed,
                                        shape = CircleShape,
                                        border = BorderStroke(
                                            width = 1.5.dp,
                                            color = if (isSelected) BackpackPrimaryBrightBlue else dockContainerColor
                                        ),
                                        modifier = Modifier
                                            .offset(x = 8.dp, y = (-5).dp)
                                            .heightIn(min = 16.dp)
                                    ) {
                                        Text(
                                            text = if (liveEventsCount > 9) "9+" else "$liveEventsCount",
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tab.label,
                                color = contentColor,
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = if (isSelected) 0.2.sp else 0.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isSelected) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(width = 14.dp, height = 2.5.dp)
                                        .clip(CircleShape)
                                        .background(BackpackSkyAccent.copy(alpha = 0.9f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
