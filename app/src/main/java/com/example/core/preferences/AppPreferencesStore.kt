package com.example.core.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Calendar

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class FontScaleOption(val key: String, val label: String, val multiplier: Float) {
    NORMAL("normal", "Standard", 1.0f),
    LARGE("large", "Large", 1.15f),
    EXTRA_LARGE("extra_large", "Extra Large", 1.30f);

    companion object {
        fun fromKey(key: String?): FontScaleOption = entries.firstOrNull { it.key == key } ?: NORMAL
    }
}

data class AppUserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val fontScale: FontScaleOption = FontScaleOption.NORMAL,
    val compactDensity: Boolean = false,
    val biometricLockEnabled: Boolean = false,
    val defaultJoinMicOn: Boolean = true,
    val defaultJoinCamOn: Boolean = true,
    val reminderIds: Set<String> = emptySet(),
    val recentSearches: List<String> = emptyList(),
    // Saved Bookmarks Hub (client-only)
    val bookmarkedJournalIds: Set<String> = emptySet(),
    val bookmarkedCourseIds: Set<String> = emptySet(),
    val bookmarkedPollIds: Set<String> = emptySet(),
    // Smart Notification Digest & Quiet Hours (client-only)
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 7,
    val notifyLiveEvents: Boolean = true,
    val notifyPolls: Boolean = true,
    val notifyJournal: Boolean = true,
    val notifyCourseDeadlines: Boolean = true,
    // Weekly study goal target (minutes) & active streak days (yyyy-MM-dd)
    val weeklyGoalMinutes: Int = 180,
    val activeStudyDates: Set<String> = emptySet(),
    // Universal Accessibility & Special Needs Suite (exact Web AccessibilityContext.tsx parity)
    val dyslexicFont: Boolean = false,
    val textScalePercent: Int = 100, // 100 | 115 | 130 | 145
    val lineSpacing: String = "normal", // "normal" | "relaxed" | "loose"
    val reducedMotion: Boolean = false,
    val highContrast: Boolean = false,
    val colorFilter: String = "none", // "none" | "soft-yellow" | "warm-sepia" | "calm-sage" | "high-contrast" | "dark-high-contrast"
    val colorFilterIntensity: Float = 0.22f, // 0.1f..0.6f
    val readingRulerEnabled: Boolean = false,
    val readingRulerHeightDp: Int = 64, // 40 | 64 | 96 | 120
    val readingRulerDim: Float = 0.40f, // 0.15f..0.75f
    val ttsEnabled: Boolean = false,
    val ttsRate: Float = 1.0f, // 0.75f | 1.0f | 1.25f | 1.5f | 2.0f
    val ttsPitch: Float = 1.0f,
    val examTimeMultiplier: Double = 1.0 // 1.0 | 1.25 | 1.5 | 2.0
) {
    fun effectiveFontMultiplier(): Float {
        return if (textScalePercent != 100) {
            (textScalePercent / 100f).coerceIn(1.0f, 1.5f)
        } else {
            fontScale.multiplier
        }
    }

    val hasActiveAccessibilityFeatures: Boolean
        get() = dyslexicFont ||
            textScalePercent != 100 ||
            lineSpacing != "normal" ||
            reducedMotion ||
            highContrast ||
            colorFilter != "none" ||
            readingRulerEnabled ||
            ttsEnabled ||
            examTimeMultiplier > 1.0

    fun isCurrentlyInQuietHours(nowHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean {
        if (!quietHoursEnabled) return false
        return if (quietStartHour <= quietEndHour) {
            nowHour in quietStartHour until quietEndHour
        } else {
            nowHour >= quietStartHour || nowHour < quietEndHour
        }
    }
}

val LocalAppPreferences = staticCompositionLocalOf { AppUserPreferences() }

/**
 * Local-only device preference store (SharedPreferences + StateFlow).
 * Persists theme, security, bookmarks, notification digest, and the Universal Accessibility Suite.
 */
class AppPreferencesStore private constructor(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _preferences = MutableStateFlow(loadInitial())
    val preferences: StateFlow<AppUserPreferences> = _preferences.asStateFlow()

    private fun loadInitial(): AppUserPreferences {
        val recentRaw = prefs.getString(KEY_RECENT_SEARCHES, "").orEmpty()
        val recents = recentRaw.split("||").map { it.trim() }.filter { it.isNotBlank() }.take(8)
        val savedFontScale = FontScaleOption.fromKey(prefs.getString(KEY_FONT_SCALE, FontScaleOption.NORMAL.key))
        val defaultPct = when (savedFontScale) {
            FontScaleOption.NORMAL -> 100
            FontScaleOption.LARGE -> 115
            FontScaleOption.EXTRA_LARGE -> 130
        }
        return AppUserPreferences(
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key)),
            fontScale = savedFontScale,
            compactDensity = prefs.getBoolean(KEY_COMPACT_DENSITY, false),
            biometricLockEnabled = prefs.getBoolean(KEY_BIOMETRIC_LOCK, false),
            defaultJoinMicOn = prefs.getBoolean(KEY_DEFAULT_MIC_ON, true),
            defaultJoinCamOn = prefs.getBoolean(KEY_DEFAULT_CAM_ON, true),
            reminderIds = prefs.getStringSet(KEY_REMINDER_IDS, emptySet())?.toSet().orEmpty(),
            recentSearches = recents,
            bookmarkedJournalIds = prefs.getStringSet(KEY_BOOKMARK_JOURNAL, emptySet())?.toSet().orEmpty(),
            bookmarkedCourseIds = prefs.getStringSet(KEY_BOOKMARK_COURSES, emptySet())?.toSet().orEmpty(),
            bookmarkedPollIds = prefs.getStringSet(KEY_BOOKMARK_POLLS, emptySet())?.toSet().orEmpty(),
            quietHoursEnabled = prefs.getBoolean(KEY_QUIET_HOURS_ENABLED, false),
            quietStartHour = prefs.getInt(KEY_QUIET_START_HOUR, 22).coerceIn(0, 23),
            quietEndHour = prefs.getInt(KEY_QUIET_END_HOUR, 7).coerceIn(0, 23),
            notifyLiveEvents = prefs.getBoolean(KEY_NOTIFY_LIVE_EVENTS, true),
            notifyPolls = prefs.getBoolean(KEY_NOTIFY_POLLS, true),
            notifyJournal = prefs.getBoolean(KEY_NOTIFY_JOURNAL, true),
            notifyCourseDeadlines = prefs.getBoolean(KEY_NOTIFY_COURSE_DEADLINES, true),
            weeklyGoalMinutes = prefs.getInt(KEY_WEEKLY_GOAL_MINUTES, 180).coerceIn(30, 1200),
            activeStudyDates = prefs.getStringSet(KEY_ACTIVE_STUDY_DATES, emptySet())?.toSet().orEmpty(),
            dyslexicFont = prefs.getBoolean(KEY_A11Y_DYSLEXIC_FONT, false),
            textScalePercent = prefs.getInt(KEY_A11Y_TEXT_SCALE_PCT, defaultPct).coerceIn(100, 145),
            lineSpacing = prefs.getString(KEY_A11Y_LINE_SPACING, "normal").orEmpty().ifBlank { "normal" },
            reducedMotion = prefs.getBoolean(KEY_A11Y_REDUCED_MOTION, false),
            highContrast = prefs.getBoolean(KEY_A11Y_HIGH_CONTRAST, false),
            colorFilter = prefs.getString(KEY_A11Y_COLOR_FILTER, "none").orEmpty().ifBlank { "none" },
            colorFilterIntensity = prefs.getFloat(KEY_A11Y_COLOR_INTENSITY, 0.22f).coerceIn(0.10f, 0.60f),
            readingRulerEnabled = prefs.getBoolean(KEY_A11Y_RULER_ENABLED, false),
            readingRulerHeightDp = prefs.getInt(KEY_A11Y_RULER_HEIGHT, 64).coerceIn(40, 140),
            readingRulerDim = prefs.getFloat(KEY_A11Y_RULER_DIM, 0.40f).coerceIn(0.15f, 0.75f),
            ttsEnabled = prefs.getBoolean(KEY_A11Y_TTS_ENABLED, false),
            ttsRate = prefs.getFloat(KEY_A11Y_TTS_RATE, 1.0f).coerceIn(0.5f, 2.0f),
            ttsPitch = prefs.getFloat(KEY_A11Y_TTS_PITCH, 1.0f).coerceIn(0.5f, 1.5f),
            examTimeMultiplier = prefs.getFloat(KEY_A11Y_EXAM_MULTIPLIER, 1.0f).toDouble().coerceIn(1.0, 2.0)
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
        _preferences.update { it.copy(themeMode = mode) }
    }

    fun toggleDarkTheme(currentlyDark: Boolean) {
        setThemeMode(if (currentlyDark) ThemeMode.LIGHT else ThemeMode.DARK)
    }

    fun setFontScale(option: FontScaleOption) {
        val pct = when (option) {
            FontScaleOption.NORMAL -> 100
            FontScaleOption.LARGE -> 115
            FontScaleOption.EXTRA_LARGE -> 130
        }
        prefs.edit()
            .putString(KEY_FONT_SCALE, option.key)
            .putInt(KEY_A11Y_TEXT_SCALE_PCT, pct)
            .apply()
        _preferences.update { it.copy(fontScale = option, textScalePercent = pct) }
    }

    fun setTextScalePercent(percent: Int) {
        val clamped = percent.coerceIn(100, 145)
        val mappedOption = when {
            clamped >= 130 -> FontScaleOption.EXTRA_LARGE
            clamped >= 115 -> FontScaleOption.LARGE
            else -> FontScaleOption.NORMAL
        }
        prefs.edit()
            .putInt(KEY_A11Y_TEXT_SCALE_PCT, clamped)
            .putString(KEY_FONT_SCALE, mappedOption.key)
            .apply()
        _preferences.update { it.copy(textScalePercent = clamped, fontScale = mappedOption) }
    }

    fun setDyslexicFont(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_A11Y_DYSLEXIC_FONT, enabled).apply()
        _preferences.update { it.copy(dyslexicFont = enabled) }
    }

    fun setLineSpacing(spacing: String) {
        val clean = if (spacing in listOf("normal", "relaxed", "loose")) spacing else "normal"
        prefs.edit().putString(KEY_A11Y_LINE_SPACING, clean).apply()
        _preferences.update { it.copy(lineSpacing = clean) }
    }

    fun setReducedMotion(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_A11Y_REDUCED_MOTION, enabled).apply()
        _preferences.update { it.copy(reducedMotion = enabled) }
    }

    fun setHighContrast(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_A11Y_HIGH_CONTRAST, enabled).apply()
        _preferences.update { it.copy(highContrast = enabled) }
    }

    fun setColorFilter(filter: String) {
        prefs.edit().putString(KEY_A11Y_COLOR_FILTER, filter).apply()
        _preferences.update { it.copy(colorFilter = filter) }
    }

    fun setColorFilterIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0.10f, 0.60f)
        prefs.edit().putFloat(KEY_A11Y_COLOR_INTENSITY, clamped).apply()
        _preferences.update { it.copy(colorFilterIntensity = clamped) }
    }

    fun setReadingRulerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_A11Y_RULER_ENABLED, enabled).apply()
        _preferences.update { it.copy(readingRulerEnabled = enabled) }
    }

    fun setReadingRulerHeightDp(heightDp: Int) {
        val clamped = heightDp.coerceIn(40, 140)
        prefs.edit().putInt(KEY_A11Y_RULER_HEIGHT, clamped).apply()
        _preferences.update { it.copy(readingRulerHeightDp = clamped) }
    }

    fun setReadingRulerDim(dim: Float) {
        val clamped = dim.coerceIn(0.15f, 0.75f)
        prefs.edit().putFloat(KEY_A11Y_RULER_DIM, clamped).apply()
        _preferences.update { it.copy(readingRulerDim = clamped) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_A11Y_TTS_ENABLED, enabled).apply()
        _preferences.update { it.copy(ttsEnabled = enabled) }
    }

    fun setTtsRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat(KEY_A11Y_TTS_RATE, clamped).apply()
        _preferences.update { it.copy(ttsRate = clamped) }
    }

    fun setTtsPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 1.5f)
        prefs.edit().putFloat(KEY_A11Y_TTS_PITCH, clamped).apply()
        _preferences.update { it.copy(ttsPitch = clamped) }
    }

    fun setExamTimeMultiplier(multiplier: Double) {
        val clamped = multiplier.coerceIn(1.0, 2.0)
        prefs.edit().putFloat(KEY_A11Y_EXAM_MULTIPLIER, clamped.toFloat()).apply()
        _preferences.update { it.copy(examTimeMultiplier = clamped) }
    }

    fun resetAccessibilityToDefaults() {
        prefs.edit()
            .putBoolean(KEY_A11Y_DYSLEXIC_FONT, false)
            .putInt(KEY_A11Y_TEXT_SCALE_PCT, 100)
            .putString(KEY_FONT_SCALE, FontScaleOption.NORMAL.key)
            .putString(KEY_A11Y_LINE_SPACING, "normal")
            .putBoolean(KEY_A11Y_REDUCED_MOTION, false)
            .putBoolean(KEY_A11Y_HIGH_CONTRAST, false)
            .putString(KEY_A11Y_COLOR_FILTER, "none")
            .putFloat(KEY_A11Y_COLOR_INTENSITY, 0.22f)
            .putBoolean(KEY_A11Y_RULER_ENABLED, false)
            .putInt(KEY_A11Y_RULER_HEIGHT, 64)
            .putFloat(KEY_A11Y_RULER_DIM, 0.40f)
            .putBoolean(KEY_A11Y_TTS_ENABLED, false)
            .putFloat(KEY_A11Y_TTS_RATE, 1.0f)
            .putFloat(KEY_A11Y_TTS_PITCH, 1.0f)
            .putFloat(KEY_A11Y_EXAM_MULTIPLIER, 1.0f)
            .apply()
        _preferences.update {
            it.copy(
                fontScale = FontScaleOption.NORMAL,
                dyslexicFont = false,
                textScalePercent = 100,
                lineSpacing = "normal",
                reducedMotion = false,
                highContrast = false,
                colorFilter = "none",
                colorFilterIntensity = 0.22f,
                readingRulerEnabled = false,
                readingRulerHeightDp = 64,
                readingRulerDim = 0.40f,
                ttsEnabled = false,
                ttsRate = 1.0f,
                ttsPitch = 1.0f,
                examTimeMultiplier = 1.0
            )
        }
    }

    fun setCompactDensity(compact: Boolean) {
        prefs.edit().putBoolean(KEY_COMPACT_DENSITY, compact).apply()
        _preferences.update { it.copy(compactDensity = compact) }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_LOCK, enabled).apply()
        _preferences.update { it.copy(biometricLockEnabled = enabled) }
    }

    fun setDefaultCallMedia(micOn: Boolean, camOn: Boolean) {
        prefs.edit()
            .putBoolean(KEY_DEFAULT_MIC_ON, micOn)
            .putBoolean(KEY_DEFAULT_CAM_ON, camOn)
            .apply()
        _preferences.update { it.copy(defaultJoinMicOn = micOn, defaultJoinCamOn = camOn) }
    }

    fun markReminderSaved(reminderId: String, saved: Boolean) {
        val next = if (saved) {
            _preferences.value.reminderIds + reminderId
        } else {
            _preferences.value.reminderIds - reminderId
        }
        prefs.edit().putStringSet(KEY_REMINDER_IDS, next).apply()
        _preferences.update { it.copy(reminderIds = next) }
    }

    fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        val next = (listOf(clean) + _preferences.value.recentSearches.filterNot { it.equals(clean, ignoreCase = true) })
            .take(6)
        prefs.edit().putString(KEY_RECENT_SEARCHES, next.joinToString("||")).apply()
        _preferences.update { it.copy(recentSearches = next) }
    }

    fun clearRecentSearches() {
        prefs.edit().remove(KEY_RECENT_SEARCHES).apply()
        _preferences.update { it.copy(recentSearches = emptyList()) }
    }

    fun toggleJournalBookmark(postId: String): Boolean {
        val cur = _preferences.value.bookmarkedJournalIds
        val saved = postId !in cur
        val next = if (saved) cur + postId else cur - postId
        prefs.edit().putStringSet(KEY_BOOKMARK_JOURNAL, next).apply()
        _preferences.update { it.copy(bookmarkedJournalIds = next) }
        return saved
    }

    fun toggleCourseBookmark(courseId: String): Boolean {
        val cur = _preferences.value.bookmarkedCourseIds
        val saved = courseId !in cur
        val next = if (saved) cur + courseId else cur - courseId
        prefs.edit().putStringSet(KEY_BOOKMARK_COURSES, next).apply()
        _preferences.update { it.copy(bookmarkedCourseIds = next) }
        return saved
    }

    fun togglePollBookmark(pollId: String): Boolean {
        val cur = _preferences.value.bookmarkedPollIds
        val saved = pollId !in cur
        val next = if (saved) cur + pollId else cur - pollId
        prefs.edit().putStringSet(KEY_BOOKMARK_POLLS, next).apply()
        _preferences.update { it.copy(bookmarkedPollIds = next) }
        return saved
    }

    fun setQuietHours(enabled: Boolean, startHour: Int = _preferences.value.quietStartHour, endHour: Int = _preferences.value.quietEndHour) {
        val s = startHour.coerceIn(0, 23)
        val e = endHour.coerceIn(0, 23)
        prefs.edit()
            .putBoolean(KEY_QUIET_HOURS_ENABLED, enabled)
            .putInt(KEY_QUIET_START_HOUR, s)
            .putInt(KEY_QUIET_END_HOUR, e)
            .apply()
        _preferences.update { it.copy(quietHoursEnabled = enabled, quietStartHour = s, quietEndHour = e) }
    }

    fun setNotificationCategories(
        liveEvents: Boolean = _preferences.value.notifyLiveEvents,
        polls: Boolean = _preferences.value.notifyPolls,
        journal: Boolean = _preferences.value.notifyJournal,
        courseDeadlines: Boolean = _preferences.value.notifyCourseDeadlines
    ) {
        prefs.edit()
            .putBoolean(KEY_NOTIFY_LIVE_EVENTS, liveEvents)
            .putBoolean(KEY_NOTIFY_POLLS, polls)
            .putBoolean(KEY_NOTIFY_JOURNAL, journal)
            .putBoolean(KEY_NOTIFY_COURSE_DEADLINES, courseDeadlines)
            .apply()
        _preferences.update {
            it.copy(
                notifyLiveEvents = liveEvents,
                notifyPolls = polls,
                notifyJournal = journal,
                notifyCourseDeadlines = courseDeadlines
            )
        }
    }

    fun setWeeklyGoalMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(30, 1200)
        prefs.edit().putInt(KEY_WEEKLY_GOAL_MINUTES, clamped).apply()
        _preferences.update { it.copy(weeklyGoalMinutes = clamped) }
    }

    fun recordTodayStudyActivity() {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val today = sdf.format(java.util.Date())
        val cur = _preferences.value.activeStudyDates
        if (today in cur) return
        val next = (cur + today).sortedDescending().take(60).toSet()
        prefs.edit().putStringSet(KEY_ACTIVE_STUDY_DATES, next).apply()
        _preferences.update { it.copy(activeStudyDates = next) }
    }

    companion object {
        private const val PREFS_NAME = "backpack_user_prefs_v1"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_FONT_SCALE = "font_scale"
        private const val KEY_COMPACT_DENSITY = "compact_density"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        private const val KEY_DEFAULT_MIC_ON = "default_call_mic_on"
        private const val KEY_DEFAULT_CAM_ON = "default_call_cam_on"
        private const val KEY_REMINDER_IDS = "reminder_ids"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_BOOKMARK_JOURNAL = "bookmark_journal_ids"
        private const val KEY_BOOKMARK_COURSES = "bookmark_course_ids"
        private const val KEY_BOOKMARK_POLLS = "bookmark_poll_ids"
        private const val KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled"
        private const val KEY_QUIET_START_HOUR = "quiet_start_hour"
        private const val KEY_QUIET_END_HOUR = "quiet_end_hour"
        private const val KEY_NOTIFY_LIVE_EVENTS = "notify_live_events"
        private const val KEY_NOTIFY_POLLS = "notify_polls"
        private const val KEY_NOTIFY_JOURNAL = "notify_journal"
        private const val KEY_NOTIFY_COURSE_DEADLINES = "notify_course_deadlines"
        private const val KEY_WEEKLY_GOAL_MINUTES = "weekly_goal_minutes"
        private const val KEY_ACTIVE_STUDY_DATES = "active_study_dates"
        private const val KEY_A11Y_DYSLEXIC_FONT = "a11y_dyslexic_font"
        private const val KEY_A11Y_TEXT_SCALE_PCT = "a11y_text_scale_pct"
        private const val KEY_A11Y_LINE_SPACING = "a11y_line_spacing"
        private const val KEY_A11Y_REDUCED_MOTION = "a11y_reduced_motion"
        private const val KEY_A11Y_HIGH_CONTRAST = "a11y_high_contrast"
        private const val KEY_A11Y_COLOR_FILTER = "a11y_color_filter"
        private const val KEY_A11Y_COLOR_INTENSITY = "a11y_color_intensity"
        private const val KEY_A11Y_RULER_ENABLED = "a11y_ruler_enabled"
        private const val KEY_A11Y_RULER_HEIGHT = "a11y_ruler_height"
        private const val KEY_A11Y_RULER_DIM = "a11y_ruler_dim"
        private const val KEY_A11Y_TTS_ENABLED = "a11y_tts_enabled"
        private const val KEY_A11Y_TTS_RATE = "a11y_tts_rate"
        private const val KEY_A11Y_TTS_PITCH = "a11y_tts_pitch"
        private const val KEY_A11Y_EXAM_MULTIPLIER = "a11y_exam_multiplier"

        @Volatile
        private var instance: AppPreferencesStore? = null

        fun getInstance(context: Context): AppPreferencesStore {
            return instance ?: synchronized(this) {
                instance ?: AppPreferencesStore(context).also { instance = it }
            }
        }
    }
}
