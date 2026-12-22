package com.example.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.preferences.AppUserPreferences
import com.example.core.preferences.FontScaleOption
import com.example.core.preferences.ThemeMode
import com.example.core.security.BiometricAuthHelper
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusOrange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPreferencesSheet(
    preferences: AppUserPreferences,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectFontScale: (FontScaleOption) -> Unit,
    onToggleCompactDensity: (Boolean) -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onUpdateDefaultCallMedia: (micOn: Boolean, camOn: Boolean) -> Unit,
    onUpdateQuietHours: (enabled: Boolean, startHour: Int, endHour: Int) -> Unit = { _, _, _ -> },
    onUpdateNotificationCategories: (liveEvents: Boolean, polls: Boolean, journal: Boolean, courseDeadlines: Boolean) -> Unit = { _, _, _, _ -> },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val biometricSupported = remember { BiometricAuthHelper.isDeviceSecurityAvailable(context) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "App Preferences & Security",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "Saved locally on this device",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("prefs_close_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close preferences")
                }
            }

            statusNotice?.let { note ->
                Surface(
                    color = BackpackStatusOrange.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = note,
                        color = BackpackStatusOrange,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Theme Mode Section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Appearance", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = preferences.themeMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectThemeMode(mode) },
                            label = { Text(mode.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (mode) {
                                        ThemeMode.SYSTEM -> Icons.Default.SettingsBrightness
                                        ThemeMode.LIGHT -> Icons.Default.LightMode
                                        ThemeMode.DARK -> Icons.Default.DarkMode
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("prefs_theme_${mode.key}")
                        )
                    }
                }
            }

            // Text Size Section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reading Text Size", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FontScaleOption.entries.forEach { option ->
                        val selected = preferences.fontScale == option
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectFontScale(option) },
                            label = { Text(option.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("prefs_font_${option.key}")
                        )
                    }
                }
            }

            HorizontalDivider()

            // Layout Density
            PreferenceToggleRow(
                icon = Icons.Default.ViewAgenda,
                title = "Compact Card Layout",
                subtitle = "Fit more courses, events, and posts on screen",
                checked = preferences.compactDensity,
                testTag = "prefs_compact_switch",
                onCheckedChange = onToggleCompactDensity
            )

            HorizontalDivider()

            // Smart Notifications & Quiet Hours
            Text("Smart Notifications & Quiet Hours", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            PreferenceToggleRow(
                icon = Icons.Default.Bedtime,
                title = "Quiet Hours",
                subtitle = "Silence alerts from ${formatHourLabel(preferences.quietStartHour)} to ${formatHourLabel(preferences.quietEndHour)}",
                checked = preferences.quietHoursEnabled,
                testTag = "prefs_quiet_hours_switch",
                onCheckedChange = { enabled ->
                    onUpdateQuietHours(enabled, preferences.quietStartHour, preferences.quietEndHour)
                }
            )
            if (preferences.quietHoursEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val presets = listOf(
                        Triple(22, 7, "10 PM – 7 AM"),
                        Triple(23, 6, "11 PM – 6 AM"),
                        Triple(21, 8, "9 PM – 8 AM")
                    )
                    presets.forEach { (start, end, label) ->
                        val isSelected = preferences.quietStartHour == start && preferences.quietEndHour == end
                        FilterChip(
                            selected = isSelected,
                            onClick = { onUpdateQuietHours(true, start, end) },
                            label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("prefs_quiet_preset_${start}_${end}")
                        )
                    }
                }
            }
            PreferenceToggleRow(
                icon = Icons.Default.Videocam,
                title = "Live Events Alerts",
                subtitle = "Notify when campus events go live",
                checked = preferences.notifyLiveEvents,
                testTag = "prefs_notify_events_switch",
                onCheckedChange = {
                    onUpdateNotificationCategories(it, preferences.notifyPolls, preferences.notifyJournal, preferences.notifyCourseDeadlines)
                }
            )
            PreferenceToggleRow(
                icon = Icons.Default.Poll,
                title = "Polls Alerts",
                subtitle = "Notify on new community & class polls",
                checked = preferences.notifyPolls,
                testTag = "prefs_notify_polls_switch",
                onCheckedChange = {
                    onUpdateNotificationCategories(preferences.notifyLiveEvents, it, preferences.notifyJournal, preferences.notifyCourseDeadlines)
                }
            )
            PreferenceToggleRow(
                icon = Icons.Default.MenuBook,
                title = "Journal Updates",
                subtitle = "Notify on newly published Journal stories",
                checked = preferences.notifyJournal,
                testTag = "prefs_notify_journal_switch",
                onCheckedChange = {
                    onUpdateNotificationCategories(preferences.notifyLiveEvents, preferences.notifyPolls, it, preferences.notifyCourseDeadlines)
                }
            )
            PreferenceToggleRow(
                icon = Icons.Default.School,
                title = "Course Deadlines & Classes",
                subtitle = "Notify for schedules, grades & assignments",
                checked = preferences.notifyCourseDeadlines,
                testTag = "prefs_notify_courses_switch",
                onCheckedChange = {
                    onUpdateNotificationCategories(preferences.notifyLiveEvents, preferences.notifyPolls, preferences.notifyJournal, it)
                }
            )

            HorizontalDivider()

            // Live Event Defaults
            Text("Live Event Call Defaults", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            PreferenceToggleRow(
                icon = Icons.Default.Mic,
                title = "Join with Microphone On",
                subtitle = "Default mic state in the pre-join green room",
                checked = preferences.defaultJoinMicOn,
                testTag = "prefs_default_mic_switch",
                onCheckedChange = { onUpdateDefaultCallMedia(it, preferences.defaultJoinCamOn) }
            )
            PreferenceToggleRow(
                icon = Icons.Default.Videocam,
                title = "Join with Camera On",
                subtitle = "Default camera state in the pre-join green room",
                checked = preferences.defaultJoinCamOn,
                testTag = "prefs_default_cam_switch",
                onCheckedChange = { onUpdateDefaultCallMedia(preferences.defaultJoinMicOn, it) }
            )

            HorizontalDivider()

            // Biometric / Device PIN Lock
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, BackpackPrimaryBlue.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    PreferenceToggleRow(
                        icon = Icons.Default.Fingerprint,
                        title = "Biometric App Lock",
                        subtitle = if (biometricSupported) {
                            "Require fingerprint, face, or PIN when reopening Backpack"
                        } else {
                            "Set up a screen lock in Android Settings to enable"
                        },
                        checked = preferences.biometricLockEnabled,
                        enabled = biometricSupported,
                        testTag = "prefs_biometric_switch",
                        onCheckedChange = { wantEnable ->
                            if (wantEnable) {
                                BiometricAuthHelper.authenticate(
                                    context = context,
                                    title = "Enable Backpack App Lock",
                                    subtitle = "Confirm your identity to protect your Backpack session",
                                    onSuccess = {
                                        statusNotice = null
                                        onToggleBiometricLock(true)
                                    },
                                    onError = { err -> statusNotice = err }
                                )
                            } else {
                                statusNotice = null
                                onToggleBiometricLock(false)
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private fun formatHourLabel(hour24: Int): String {
    val h = hour24.coerceIn(0, 23)
    return when {
        h == 0 -> "12 AM"
        h < 12 -> "$h AM"
        h == 12 -> "12 PM"
        else -> "${h - 12} PM"
    }
}

@Composable
private fun PreferenceToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = BackpackPrimaryBlue,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
