package com.germanflow.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.germanflow.app.core.Analytics
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.core.ReminderScheduler
import com.germanflow.app.data.auth.AuthUser
import com.germanflow.app.data.cloud.ProgressSnapshot
import com.germanflow.app.data.db.ExamAttemptEntity
import com.germanflow.app.data.db.SavedConceptEntity
import com.germanflow.app.data.db.UserStateEntity
import com.germanflow.app.data.settings.AppSettings
import com.germanflow.app.data.settings.ThemeMode
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfileUiState(
    val user: UserStateEntity = UserStateEntity(),
    val sectionsDone: Int = 0,
    val chaptersDone: Int = 0
)

sealed interface BackupState {
    data object Idle : BackupState
    data class Working(val label: String) : BackupState
    data class Success(val message: String) : BackupState
    data class Failed(val message: String) : BackupState
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(private val c: AppContainer) : ViewModel() {

    var authUser by mutableStateOf<AuthUser?>(null)
        private set
    var backupState by mutableStateOf<BackupState>(BackupState.Idle)
        private set
    /** Null until a backup happens this session. */
    var lastBackupAt by mutableStateOf<Long?>(null)
        private set
    var restorePreview by mutableStateOf<ProgressSnapshot?>(null)
        private set

    val settings: StateFlow<AppSettings> = c.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val concepts: StateFlow<List<SavedConceptEntity>> = c.progress.observeConcepts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val attempts: StateFlow<List<ExamAttemptEntity>> = c.progress.observeAllExamAttempts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val state: StateFlow<ProfileUiState> = c.progress.observeChapters().flatMapLatest { chapters ->
        if (chapters.isEmpty()) flowOf(ProfileUiState())
        else combine(chapters.map { ch -> c.progress.observeSections(ch.chapterId) }) { arr ->
            val sections = arr.flatMap { it.toList() }
            ProfileUiState(
                sectionsDone = sections.count { it.status == "DONE" },
                chaptersDone = chapters.count { it.status == "DONE" }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    /** userState merged in for the header stats. */
    val fullState: StateFlow<ProfileUiState> = combine(
        state,
        c.progress.observeUserState().map { it ?: UserStateEntity() }
    ) { base, user -> base.copy(user = user) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    init {
        authUser = c.auth.currentUser()
        // Re-arm the daily reminder on every app start (alarms die on reboot).
        viewModelScope.launch {
            val s = c.settings.settings.first()
            if (s.reminderEnabled) {
                ReminderScheduler.schedule(c.appContext, s.reminderHour, s.reminderMinute)
            }
        }
    }

    // ── Auth ──────────────────────────────────────────────────────

    fun signIn() {
        viewModelScope.launch {
            when (val r = c.auth.signInAnonymously()) {
                is AppResult.Success -> {
                    authUser = r.data
                    Analytics.log(Analytics.SIGN_IN, "method" to "anonymous")
                }
                is AppResult.Failure ->
                    Logger.w(TAG, "signIn failed: ${r.error.message}")
            }
        }
    }

    fun signOut() {
        c.auth.signOut()
        authUser = null
    }

    // ── Backup / restore ─────────────────────────────────────────

    fun backup() {
        if (backupState is BackupState.Working) return
        if (authUser == null) {
            signIn()
            return
        }
        backupState = BackupState.Working("Backing up…")
        viewModelScope.launch {
            backupState = when (val r = c.cloudSync.upload()) {
                is AppResult.Success -> {
                    lastBackupAt = r.data
                    BackupState.Success("Progress backed up")
                }
                is AppResult.Failure -> BackupState.Failed(r.error.message)
            }
        }
    }

    /** Step 1: fetch the cloud snapshot for the confirmation dialog. */
    fun prepareRestore() {
        backupState = BackupState.Working("Fetching backup…")
        viewModelScope.launch {
            when (val r = c.cloudSync.download()) {
                is AppResult.Success -> {
                    val snapshot = r.data
                    if (snapshot == null) {
                        backupState = BackupState.Failed("No backup found for this account")
                    } else {
                        restorePreview = snapshot
                        backupState = BackupState.Idle
                    }
                }
                is AppResult.Failure -> backupState = BackupState.Failed(r.error.message)
            }
        }
    }

    /** Step 2: user confirmed — replace local state. */
    fun confirmRestore() {
        val snapshot = restorePreview ?: return
        restorePreview = null
        backupState = BackupState.Working("Restoring…")
        viewModelScope.launch {
            backupState = when (val r = c.cloudSync.restore(snapshot)) {
                is AppResult.Success -> BackupState.Success("Backup restored")
                is AppResult.Failure -> BackupState.Failed(r.error.message)
            }
        }
    }

    fun dismissRestore() {
        restorePreview = null
    }

    fun clearBackupResult() {
        backupState = BackupState.Idle
    }

    // ── Settings ─────────────────────────────────────────────────

    fun setThemeMode(mode: ThemeMode) = launchSetting { c.settings.setThemeMode(mode) }

    fun setReduceBlur(reduce: Boolean) = launchSetting { c.settings.setReduceDynamicBlur(reduce) }

    fun setDailyGoal(minutes: Int) = launchSetting { c.settings.setDailyGoalMinutes(minutes) }

    fun setReminder(enabled: Boolean, hour: Int = 19, minute: Int = 0) {
        launchSetting { c.settings.setReminder(enabled, hour, minute) }
        if (enabled) ReminderScheduler.schedule(c.appContext, hour, minute)
        else ReminderScheduler.cancel(c.appContext)
    }

    private fun launchSetting(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onFailure { Logger.w(TAG, "setting write failed", it) }
        }
    }

    companion object {
        private const val TAG = "Profile"
    }
}
