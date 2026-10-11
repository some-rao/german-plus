package com.germanflow.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "settings")

/** Immutable snapshot of everything in settings — collect one Flow. */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val reduceDynamicBlur: Boolean = false,
    val dailyGoalMinutes: Int = 15,
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 19,
    val reminderMinute: Int = 0,
    // false on purpose: a fresh install AND an upgrading user (who never had
    // a tour) both see the first-run onboarding exactly once.
    val onboardingSeen: Boolean = false
)

enum class ThemeMode { SYSTEM, LIGHT, DARK, OLED }

/**
 * DataStore-backed preferences. Single DataStore instance per process
 * (the `by preferencesDataStore` delegate enforces it — constructing a
 * second one throws at runtime, so this class is created once in
 * AppContainer).
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val REDUCE_BLUR = booleanPreferencesKey("reduce_dynamic_blur")
        val GOAL = intPreferencesKey("daily_goal_minutes")
        val REMINDER_ON = booleanPreferencesKey("reminder_enabled")
        val REMINDER_H = intPreferencesKey("reminder_hour")
        val REMINDER_M = intPreferencesKey("reminder_minute")
        val ONBOARDING = booleanPreferencesKey("onboarding_seen")
    }

    val settings: Flow<AppSettings> = context.settingsStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME]?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrNull()
            } ?: ThemeMode.SYSTEM,
            reduceDynamicBlur = prefs[Keys.REDUCE_BLUR] ?: false,
            dailyGoalMinutes = prefs[Keys.GOAL] ?: 15,
            reminderEnabled = prefs[Keys.REMINDER_ON] ?: false,
            reminderHour = prefs[Keys.REMINDER_H] ?: 19,
            reminderMinute = prefs[Keys.REMINDER_M] ?: 0,
            onboardingSeen = prefs[Keys.ONBOARDING] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) =
        context.settingsStore.edit { it[Keys.THEME] = mode.name }

    suspend fun setReduceDynamicBlur(reduce: Boolean) =
        context.settingsStore.edit { it[Keys.REDUCE_BLUR] = reduce }

    suspend fun setDailyGoalMinutes(minutes: Int) =
        context.settingsStore.edit { it[Keys.GOAL] = minutes.coerceIn(5, 240) }

    suspend fun setReminder(enabled: Boolean, hour: Int, minute: Int) =
        context.settingsStore.edit {
            it[Keys.REMINDER_ON] = enabled
            it[Keys.REMINDER_H] = hour.coerceIn(0, 23)
            it[Keys.REMINDER_M] = minute.coerceIn(0, 59)
        }

    /** One-way latch: set true when the first-run tour is skipped or finished. */
    suspend fun setOnboardingSeen(seen: Boolean) =
        context.settingsStore.edit { it[Keys.ONBOARDING] = seen }
}
