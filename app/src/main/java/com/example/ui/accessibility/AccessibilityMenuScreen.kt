package com.example.ui.accessibility

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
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
import com.example.core.preferences.AppPreferencesStore
import com.example.core.preferences.AppUserPreferences
import com.example.data.model.SpecialNeedsAccommodations
import com.example.data.model.UserProfile
import com.example.ui.profile.ProfileAlertsViewModel
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusOrange
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

private data class A11yCategoryOption(val id: String, val label: String, val desc: String)
private data class A11yServiceOption(val id: String, val label: String)
private data class ColorFilterPreset(val id: String, val label: String, val desc: String, val swatch: Color)

private val DISABILITY_CATEGORIES = listOf(
    A11yCategoryOption("visual_impairment", "Visual Impairment", "Low vision, photophobia, colour blindness, or partial sight"),
    A11yCategoryOption("hearing_impairment", "Hearing Impairment", "Deaf, hard of hearing, requires captions/transcripts"),
    A11yCategoryOption("adhd_neurodivergent", "ADHD & Neurodivergent", "Executive function, sensory processing, or pacing support"),
    A11yCategoryOption("dyslexia_reading", "Dyslexia & Reading", "Phonological decoding, reading processing, or visual fatigue"),
    A11yCategoryOption("motor_mobility", "Motor & Mobility", "Dexterity, switch/touch navigation, or physical mobility support"),
    A11yCategoryOption("chronic_illness", "Chronic Health Condition", "Fatigue, pain, frequent medical breaks or flare-ups"),
    A11yCategoryOption("mental_health", "Mental Health & Anxiety", "Test anxiety, panic conditions, sensory overstimulation"),
    A11yCategoryOption("temporary_injury", "Temporary Medical Injury", "Concussion, broken wrist/hand, surgery recovery"),
    A11yCategoryOption("other", "Other Health Need", "Custom health or special learning need")
)

private val SUPPORT_SERVICE_OPTIONS = listOf(
    A11yServiceOption("captions_transcripts", "Live Captions & Audio Transcripts"),
    A11yServiceOption("extra_exam_time", "Extra Time on Quizzes & Assessments"),
    A11yServiceOption("dyslexia_formatting", "Dyslexia-Friendly & Large-Print Formats"),
    A11yServiceOption("flexible_deadlines", "Flexible Assignment Submission Windows"),
    A11yServiceOption("peer_notetaker", "Notetaking Assistance / AI Transcripts"),
    A11yServiceOption("screen_reader_opt", "TalkBack & High-Contrast Optimisation")
)

private val COLOR_FILTER_PRESETS = listOf(
    ColorFilterPreset("none", "No Filter (Normal)", "Standard Android display colours", Color(0xFFCBD5E1)),
    ColorFilterPreset("soft-yellow", "Soft Yellow Overlay", "Reduces harsh glare & photophobia", Color(0xFFFDE68A)),
    ColorFilterPreset("warm-sepia", "Warm Sepia Overlay", "Cuts blue light & eases night eye strain", Color(0xFFD97706)),
    ColorFilterPreset("calm-sage", "Calm Sage Overlay", "Soft green tint for ADHD focus & soothing", Color(0xFF6EE7B7)),
    ColorFilterPreset("high-contrast", "High Contrast Blue-Wash", "Crisp letter edges for low vision", Color(0xFF1E3A8A)),
    ColorFilterPreset("dark-high-contrast", "Dark High Contrast Tone", "Dim dark overlay for OLED screens", Color(0xFF0F172A))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessibilityMenuScreen(
    userProfile: UserProfile?,
    preferences: AppUserPreferences = AppUserPreferences(),
    preferencesStore: AppPreferencesStore? = null,
    profileAlertsViewModel: ProfileAlertsViewModel? = null,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val isSavingAccommodations by (profileAlertsViewModel?.isSavingAccommodations
        ?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) })
    val saveMessage by (profileAlertsViewModel?.accommodationsSaveMessage
        ?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<String?>(null) })

    LaunchedEffect(saveMessage) {
        val msg = saveMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        profileAlertsViewModel?.clearAccommodationsSaveMessage()
    }

    // Native Android Text-to-Speech controller (disposed cleanly when leaving screen)
    val ttsController = remember(context) { AndroidTtsController(context) }
    val isTtsSpeaking by ttsController.isSpeaking.collectAsStateWithLifecycle()
    val ttsStatusText by ttsController.statusText.collectAsStateWithLifecycle()
    DisposableEffect(ttsController) {
        onDispose { ttsController.release() }
    }

    var activeTab by remember { mutableStateOf("visual") } // "visual" | "filter" | "reading" | "accommodations"
    var sampleTtsText by remember {
        mutableStateOf("Welcome to the Backpack Special Needs and Accessibility Suite. Your Android Text-to-Speech reader is active and ready.")
    }

    // Local editable state for Exam & Health Accommodations synced with userProfile.accommodations
    val existingAcc = userProfile?.accommodations
    var selectedCategories by remember(existingAcc) {
        mutableStateOf(existingAcc?.disabilityCategories.orEmpty())
    }
    var otherCategoryDesc by remember(existingAcc) {
        mutableStateOf(existingAcc?.otherCategoryDescription.orEmpty())
    }
    var selectedServices by remember(existingAcc) {
        mutableStateOf(existingAcc?.requestedServices.orEmpty())
    }
    var medicalNotes by remember(existingAcc) {
        mutableStateOf(existingAcc?.medicalNotes.orEmpty())
    }
    var emergencyNotice by remember(existingAcc) {
        mutableStateOf(existingAcc?.emergencyHealthNotice.orEmpty())
    }
    var examMultiplier by remember(existingAcc, preferences.examTimeMultiplier) {
        mutableDoubleStateOf(
            existingAcc?.examTimeMultiplier?.takeIf { it > 1.0 }
                ?: preferences.examTimeMultiplier
        )
    }
    var allowInstructorVisibility by remember(existingAcc) {
        mutableStateOf(existingAcc?.allowInstructorVisibility ?: true)
    }
    var allowReviewerVisibility by remember(existingAcc) {
        mutableStateOf(existingAcc?.allowReviewerVisibility ?: true)
    }

    BackHandler { onNavigateBack() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Accessibility & Special Needs", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("accessibility_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            ttsController.stop()
                            preferencesStore?.resetAccessibilityToDefaults()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("accessibility_reset_btn")
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Card (preserves Backpack's signature blue header card aesthetic)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = BackpackPrimaryBlue)
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Accessible,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Special Needs & Accessibility Suite",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Tailor typography, eye-strain filters, Android speech reader, and exam accommodations.",
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }

            // 4-Tab Bar matching Web UniversalAccessibilityModal.tsx
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple("visual", "Visual", Icons.Default.TextFields),
                        Triple("filter", "Eye Filters", Icons.Default.Visibility),
                        Triple("reading", "Reading & TTS", Icons.AutoMirrored.Filled.VolumeUp),
                        Triple("accommodations", "Accommodations", Icons.Default.Schedule)
                    ).forEach { (key, label, icon) ->
                        val selected = activeTab == key
                        FilterChip(
                            selected = selected,
                            onClick = { activeTab = key },
                            leadingIcon = {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("a11y_tab_$key")
                        )
                    }
                }
            }

            when (activeTab) {
                // =============================================================
                // TAB 1: VISUAL & TYPOGRAPHY
                // =============================================================
                "visual" -> {
                    item {
                        A11yToggleCard(
                            title = "Dyslexia-Friendly Typography",
                            subtitle = "Optimises letter spacing, baseline clarity, and character distinction to ease reading fatigue.",
                            checked = preferences.dyslexicFont,
                            testTag = "a11y_dyslexic_font_switch",
                            onCheckedChange = { preferencesStore?.setDyslexicFont(it) }
                        )
                    }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Text Scaling (Font Size)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            "Magnify application text cleanly across Backpack screens.",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "${preferences.textScalePercent}%",
                                        fontWeight = FontWeight.ExtraBold,
                                        color = BackpackPrimaryBlue,
                                        fontSize = 14.sp
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(100, 115, 130, 145).forEach { pct ->
                                        val isSel = preferences.textScalePercent == pct
                                        OutlinedButton(
                                            onClick = { preferencesStore?.setTextScalePercent(pct) },
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = if (isSel) BackpackPrimaryBlue else Color.Transparent,
                                                contentColor = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("a11y_text_scale_$pct")
                                        ) {
                                            Text("$pct%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Custom Line Spacing", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "Increase vertical line height to prevent visual crowding.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        "normal" to "Standard\n(1.5)",
                                        "relaxed" to "Relaxed\n(1.85)",
                                        "loose" to "Loose\n(2.2)"
                                    ).forEach { (id, label) ->
                                        val isSel = preferences.lineSpacing == id
                                        OutlinedButton(
                                            onClick = { preferencesStore?.setLineSpacing(id) },
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = if (isSel) BackpackPrimaryBlue else Color.Transparent,
                                                contentColor = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 52.dp)
                                                .testTag("a11y_line_spacing_$id")
                                        ) {
                                            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        A11yToggleCard(
                            title = "Reduced Motion",
                            subtitle = "Minimises animations and quickens screen transitions.",
                            checked = preferences.reducedMotion,
                            testTag = "a11y_reduced_motion_switch",
                            onCheckedChange = { preferencesStore?.setReducedMotion(it) }
                        )
                    }

                    item {
                        A11yToggleCard(
                            title = "High Contrast Mode (WCAG AAA)",
                            subtitle = "Boosts foreground/background contrast ratio for maximum legibility.",
                            checked = preferences.highContrast,
                            testTag = "a11y_high_contrast_switch",
                            onCheckedChange = { preferencesStore?.setHighContrast(it) }
                        )
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("a11y_open_android_settings_btn")
                        ) {
                            Icon(Icons.Default.SettingsAccessibility, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open Android Accessibility & TalkBack Settings", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }

                // =============================================================
                // TAB 2: EYE-STRAIN COLOUR FILTER OVERLAYS
                // =============================================================
                "filter" -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Eye-Strain Colour Filter Overlays", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    "Applies a non-blocking full-screen tint overlay across Android to reduce photophobia, migraine triggers, and visual stress.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 17.sp
                                )

                                COLOR_FILTER_PRESETS.forEach { preset ->
                                    val selected = preferences.colorFilter == preset.id
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) BackpackPrimaryBlue.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        border = BorderStroke(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) BackpackPrimaryBlue else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { preferencesStore?.setColorFilter(preset.id) }
                                            .testTag("a11y_color_filter_${preset.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(preset.swatch)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(preset.label, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                Text(
                                                    preset.desc,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (selected) {
                                                Icon(
                                                    Icons.Default.CheckCircle,
                                                    contentDescription = "Selected",
                                                    tint = BackpackPrimaryBlue,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (preferences.colorFilter != "none") {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Overlay Tint Intensity", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            "${(preferences.colorFilterIntensity * 100).roundToInt()}%",
                                            fontWeight = FontWeight.Bold,
                                            color = BackpackPrimaryBlue,
                                            fontSize = 13.sp
                                        )
                                    }
                                    Slider(
                                        value = preferences.colorFilterIntensity,
                                        onValueChange = { preferencesStore?.setColorFilterIntensity(it) },
                                        valueRange = 0.10f..0.60f,
                                        modifier = Modifier.testTag("a11y_color_filter_intensity_slider")
                                    )
                                }
                            }
                        }
                    }
                }

                // =============================================================
                // TAB 3: READING FOCUS RULER & ANDROID TEXT-TO-SPEECH (TTS)
                // =============================================================
                "reading" -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Interactive Reading Focus Ruler", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            "Highlights a focused reading band and dims surrounding text. Drag the side handle on your screen to follow lines.",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            lineHeight = 17.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = preferences.readingRulerEnabled,
                                        onCheckedChange = { preferencesStore?.setReadingRulerEnabled(it) },
                                        modifier = Modifier.testTag("a11y_reading_ruler_switch")
                                    )
                                }

                                if (preferences.readingRulerEnabled) {
                                    HorizontalDivider()
                                    Text("Focus Band Height", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(40, 64, 96, 120).forEach { h ->
                                            val isSel = preferences.readingRulerHeightDp == h
                                            OutlinedButton(
                                                onClick = { preferencesStore?.setReadingRulerHeightDp(h) },
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = if (isSel) BackpackPrimaryBlue else Color.Transparent,
                                                    contentColor = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface
                                                ),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                            ) {
                                                Text("${h}dp", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Surrounding Dimness", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text("${(preferences.readingRulerDim * 100).roundToInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Slider(
                                        value = preferences.readingRulerDim,
                                        onValueChange = { preferencesStore?.setReadingRulerDim(it) },
                                        valueRange = 0.15f..0.72f
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Android Text-to-Speech (TTS) Reader", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            ttsStatusText,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = preferences.ttsEnabled,
                                        onCheckedChange = { enabled ->
                                            if (!enabled) ttsController.stop()
                                            preferencesStore?.setTtsEnabled(enabled)
                                        },
                                        modifier = Modifier.testTag("a11y_tts_enabled_switch")
                                    )
                                }

                                if (preferences.ttsEnabled) {
                                    HorizontalDivider()
                                    Text("Playback Speed", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { rate ->
                                            val isSel = kotlin.math.abs(preferences.ttsRate - rate) < 0.05f
                                            OutlinedButton(
                                                onClick = { preferencesStore?.setTtsRate(rate) },
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = if (isSel) BackpackPrimaryBlue else Color.Transparent,
                                                    contentColor = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface
                                                ),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                            ) {
                                                Text("${rate}x", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = sampleTtsText,
                                        onValueChange = { sampleTtsText = it },
                                        label = { Text("Read Aloud Text") },
                                        minLines = 2,
                                        maxLines = 4,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                ttsController.speak(
                                                    text = sampleTtsText,
                                                    rate = preferences.ttsRate,
                                                    pitch = preferences.ttsPitch
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("a11y_tts_test_btn")
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                if (isTtsSpeaking) "Speaking..." else "Test Speech Audio",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }

                                        OutlinedButton(
                                            onClick = { ttsController.stop() },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("a11y_tts_stop_btn")
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Stop", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // =============================================================
                // TAB 4: EXAM & HEALTH ACCOMMODATIONS (Synced with Firestore)
                // =============================================================
                "accommodations" -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Automatic Exam Timer Multiplier", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            "Automatically extends countdown timers across quizzes, proctored tests, and exams.",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Surface(
                                        color = BackpackPrimaryBlue.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(99.dp)
                                    ) {
                                        Text(
                                            text = if (examMultiplier == 1.0) "1.0x" else "${examMultiplier}x",
                                            color = BackpackPrimaryBlue,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        1.0 to "1.0x\nStd",
                                        1.25 to "1.25x\n+25%",
                                        1.5 to "1.5x\n+50%",
                                        2.0 to "2.0x\n+100%"
                                    ).forEach { (valMult, label) ->
                                        val isSel = kotlin.math.abs(examMultiplier - valMult) < 0.01
                                        OutlinedButton(
                                            onClick = {
                                                examMultiplier = valMult
                                                preferencesStore?.setExamTimeMultiplier(valMult)
                                            },
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = if (isSel) BackpackPrimaryBlue else Color.Transparent,
                                                contentColor = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 52.dp)
                                                .testTag("a11y_exam_mult_${(valMult * 100).roundToInt()}")
                                        ) {
                                            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Health & Disability Categories (all 9 Web categories)
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Special Needs & Health Conditions", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "Select any learning, sensory, mobility, or health conditions so instructors can support your plan.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                DISABILITY_CATEGORIES.forEach { cat ->
                                    val isSelected = cat.id in selectedCategories
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) BackpackPrimaryBlue.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (isSelected) BackpackPrimaryBlue else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedCategories = if (isSelected) {
                                                    selectedCategories - cat.id
                                                } else {
                                                    selectedCategories + cat.id
                                                }
                                            }
                                            .testTag("a11y_cat_${cat.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Checkbox(
                                                checked = isSelected,
                                                onCheckedChange = null
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(cat.label, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                Text(
                                                    cat.desc,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                                if ("other" in selectedCategories) {
                                    OutlinedTextField(
                                        value = otherCategoryDesc,
                                        onValueChange = { otherCategoryDesc = it },
                                        label = { Text("Specify Other Health or Learning Condition") },
                                        placeholder = { Text("e.g., Auditory processing delay, vestibular condition...") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("a11y_other_category_input")
                                    )
                                }
                            }
                        }
                    }

                    // Requested Academic & Classroom Services (all 6 Web services)
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Requested Academic & Classroom Services", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                SUPPORT_SERVICE_OPTIONS.forEach { svc ->
                                    val isSelected = svc.id in selectedServices
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) BackpackPrimaryBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (isSelected) BackpackPrimaryBlue else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedServices = if (isSelected) {
                                                    selectedServices - svc.id
                                                } else {
                                                    selectedServices + svc.id
                                                }
                                            }
                                            .testTag("a11y_service_${svc.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                                contentDescription = null,
                                                tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = svc.label,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Confidential Notes, Emergency Health Notice & Visibility
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = BackpackStatusGreen, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Confidential Instructor & Reviewer Notes", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                OutlinedTextField(
                                    value = medicalNotes,
                                    onValueChange = { medicalNotes = it },
                                    placeholder = { Text("Describe specific accommodations needed for exams, assignments, or live sessions...") },
                                    minLines = 3,
                                    maxLines = 5,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("a11y_medical_notes_input")
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.WarningAmber, contentDescription = null, tint = BackpackStatusOrange, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Emergency Health Notice (Optional)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                OutlinedTextField(
                                    value = emergencyNotice,
                                    onValueChange = { emergencyNotice = it },
                                    placeholder = { Text("e.g., Epilepsy protocol, sensory overstimulation response...") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("a11y_emergency_notice_input")
                                )

                                HorizontalDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Share plan with course instructors", fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = allowInstructorVisibility,
                                        onCheckedChange = { allowInstructorVisibility = it }
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Attach plan to admission applications", fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = allowReviewerVisibility,
                                        onCheckedChange = { allowReviewerVisibility = it }
                                    )
                                }

                                Button(
                                    onClick = {
                                        val nowIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                                            timeZone = TimeZone.getTimeZone("UTC")
                                        }.format(Date())
                                        val isEnabled = selectedCategories.isNotEmpty() ||
                                            selectedServices.isNotEmpty() ||
                                            examMultiplier > 1.0 ||
                                            medicalNotes.isNotBlank() ||
                                            emergencyNotice.isNotBlank()
                                        preferencesStore?.setExamTimeMultiplier(examMultiplier)
                                        val updatedPlan = SpecialNeedsAccommodations(
                                            enabled = isEnabled,
                                            disabilityCategories = selectedCategories,
                                            otherCategoryDescription = otherCategoryDesc.trim().ifBlank { null },
                                            examTimeMultiplier = examMultiplier,
                                            preferredFormatting = existingAcc?.preferredFormatting.orEmpty(),
                                            medicalNotes = medicalNotes.trim().ifBlank { null },
                                            emergencyHealthNotice = emergencyNotice.trim().ifBlank { null },
                                            requestedServices = selectedServices,
                                            allowInstructorVisibility = allowInstructorVisibility,
                                            allowReviewerVisibility = allowReviewerVisibility,
                                            updatedAt = nowIso
                                        )
                                        profileAlertsViewModel?.saveUserAccommodations(updatedPlan)
                                    },
                                    enabled = !isSavingAccommodations && profileAlertsViewModel != null,
                                    colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("a11y_save_accommodations_btn")
                                ) {
                                    if (isSavingAccommodations) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Saving Plan...", fontWeight = FontWeight.Bold)
                                    } else {
                                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Save Accommodations Plan", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Universal Accommodation Standards (WCAG 2.1 AAA Compliant) • Synced with your Backpack Profile",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun A11yToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}
