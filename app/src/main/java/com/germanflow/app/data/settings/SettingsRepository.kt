package com.germanflow.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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
    val onboardingSeen: Boolean = false,
    /**
     * Epoch millis of the last SUCCESSFUL cloud upload, 0 = never.
     *
     * Only ever written after an upload actually succeeded, so a failed or
     * skipped backup cannot push the next automatic one a day out. This is
     * also shown in Profile as "Last backup", which used to be session-only
     * and therefore blank after every restart.
     */
    val lastBackupAt: Long = 0L,
    /**
     * Analytics answer, where **null means "not asked yet"**.
     *
     * Three states, not two: null (the first-run prompt has never been
     * answered — it must be shown) is a different fact from false (asked,
     * declined — never ask again, never collect). Collapsing them would
     * either re-prompt a declined user on every launch or treat a user who
     * has never been asked as if they had refused. Firebase Analytics is
     * only ever enabled when this is exactly `true`
     * (see [com.germanflow.app.core.Analytics.setEnabled]).
     */
    val analyticsConsent: Boolean? = null,
    /**
     * The uid whose automatic restore question has ALREADY been settled,
     * "" = nobody yet.
     *
     * A Google link that turns up an existing cloud backup is asked about
     * exactly once per uid ([com.germanflow.app.ui.screens.ProfileViewModel]).
     * Without this latch the learner is re-offered the same restore on
     * every app open for as long as they keep their local copy — a prompt
     * that keeps coming back after they answered it once is worse than one
     * they can only trigger by hand.
     *
     * Written whatever the user chose (restore, keep-local, or walking
     * away and signing out), because "asked and not answered" still counts
     * as asked: re-asking someone who dismissed by leaving is the nagging
     * this key exists to prevent. Never written for guests — an anonymous
     * uid is device-local and can never own a cloud backup, so a latch
     * keyed to one could only ever suppress a prompt that was never
     * coming, while putting a meaningless device-local id in settings.
     */
    val restoreOfferedUid: String = ""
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
        val LAST_BACKUP = longPreferencesKey("last_backup_at")
        // Absent key = NOT asked yet, read back as null rather than false —
        // `false` is reserved for "asked and declined".
        val ANALYTICS_CONSENT = booleanPreferencesKey("analytics_consent")
        // Absent key = no restore question has been settled for anyone yet.
        val RESTORE_OFFERED_UID = stringPreferencesKey("restore_offered_uid")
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
            onboardingSeen = prefs[Keys.ONBOARDING] ?: false,
            lastBackupAt = prefs[Keys.LAST_BACKUP] ?: 0L,
            // Deliberately no `?: false`: an absent key is "not asked yet"
            // and has to survive the mapping as null (see the field's KDoc).
            analyticsConsent = prefs[Keys.ANALYTICS_CONSENT],
            restoreOfferedUid = prefs[Keys.RESTORE_OFFERED_UID] ?: ""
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

    /** Call ONLY after an upload actually succeeded. */
    suspend fun setLastBackupAt(epochMillis: Long) =
        context.settingsStore.edit { it[Keys.LAST_BACKUP] = epochMillis }

    /**
     * Records the analytics consent answer.
     *
     * `null` REMOVES the key rather than writing a value, because null is
     * a real state of its own — "not asked yet" — while `false` means
     * "asked and declined". Writing nothing for null is what lets the
     * first-run prompt tell the two apart on the next launch (and it is
     * also how a future "reset consent" affordance would work).
     */
    suspend fun setAnalyticsConsent(granted: Boolean?) =
        context.settingsStore.edit { prefs ->
            if (granted == null) {
                prefs.remove(Keys.ANALYTICS_CONSENT)
            } else {
                prefs[Keys.ANALYTICS_CONSENT] = granted
            }
        }

    /**
     * Settle the automatic restore question for [uid] — see
     * [AppSettings.restoreOfferedUid] for why it is a one-way latch.
     *
     * A blank uid is REFUSED rather than written: "" is the "nobody has
     * been asked yet" sentinel, and writing one for a guest would both
     * lose that sentinel and persist a device-local id for an identity
     * that can never own a cloud backup.
     */
    suspend fun setRestoreOfferedUid(uid: String) {
        if (uid.isBlank()) return
        context.settingsStore.edit { it[Keys.RESTORE_OFFERED_UID] = uid }
    }
}
