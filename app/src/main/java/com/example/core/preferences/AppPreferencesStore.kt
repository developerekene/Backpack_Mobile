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
    LARGE("large", "Large", 1.12f),
    EXTRA_LARGE("extra_large", "Extra Large", 1.24f);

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
    val activeStudyDates: Set<String> = emptySet()
) {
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
 * Completely client-side — never writes to or modifies the Firebase backend.
 */
class AppPreferencesStore private constructor(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _preferences = MutableStateFlow(loadInitial())
    val preferences: StateFlow<AppUserPreferences> = _preferences.asStateFlow()

    private fun loadInitial(): AppUserPreferences {
        val recentRaw = prefs.getString(KEY_RECENT_SEARCHES, "").orEmpty()
        val recents = recentRaw.split("||").map { it.trim() }.filter { it.isNotBlank() }.take(8)
        return AppUserPreferences(
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key)),
            fontScale = FontScaleOption.fromKey(prefs.getString(KEY_FONT_SCALE, FontScaleOption.NORMAL.key)),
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
            activeStudyDates = prefs.getStringSet(KEY_ACTIVE_STUDY_DATES, emptySet())?.toSet().orEmpty()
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
        prefs.edit().putString(KEY_FONT_SCALE, option.key).apply()
        _preferences.update { it.copy(fontScale = option) }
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

        @Volatile
        private var instance: AppPreferencesStore? = null

        fun getInstance(context: Context): AppPreferencesStore {
            return instance ?: synchronized(this) {
                instance ?: AppPreferencesStore(context).also { instance = it }
            }
        }
    }
}
