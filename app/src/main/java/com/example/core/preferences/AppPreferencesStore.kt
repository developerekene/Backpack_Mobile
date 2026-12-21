package com.example.core.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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
    val recentSearches: List<String> = emptyList()
)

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
            recentSearches = recents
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

        @Volatile
        private var instance: AppPreferencesStore? = null

        fun getInstance(context: Context): AppPreferencesStore {
            return instance ?: synchronized(this) {
                instance ?: AppPreferencesStore(context).also { instance = it }
            }
        }
    }
}
