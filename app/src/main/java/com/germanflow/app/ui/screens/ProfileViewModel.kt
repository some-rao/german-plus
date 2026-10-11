package com.germanflow.app.ui.screens

import android.content.Context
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
import com.germanflow.app.data.auth.GoogleAuth
import com.germanflow.app.data.auth.GoogleSignInResult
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

/**
 * Backup/restore status as *data*, not as English copy.
 *
 * The payloads used to hold user-facing sentences ("Backing up…",
 * "Progress backed up"), so by the time the state reached the screen the
 * words were already committed and there was nothing left to translate.
 * [Working] and [Success] now carry only which operation they belong to —
 * enough for the screen to pick a string.
 *
 * [Failed] still carries free text: that message comes from the data layer
 * (an auth or network error) and no key can cover arbitrary text. [NotFound]
 * is split out because "no backup exists" is a *expected* outcome with its
 * own string, not an error sentence.
 */
sealed interface BackupState {
    data object Idle : BackupState
    data class Working(val kind: Step) : BackupState
    data class Success(val kind: Step) : BackupState
    data object NotFound : BackupState
    data class Failed(val message: String) : BackupState

    /** Which operation the status belongs to — enough to pick a string. */
    enum class Step { BACKUP, FETCH, RESTORE }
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

    /**
     * Whether Google sign-in is even possible on this build.
     *
     * Driven by the runtime lookup of the generated web client id (see
     * [GoogleAuth.isAvailable]) — without it the account chooser cannot
     * mint a token, so the whole affordance is hidden rather than shown
     * broken. Guest mode is the product; sign-in is an enhancement.
     */
    val googleAvailable: Boolean = GoogleAuth.isAvailable(c.appContext)

    /** True while the Google chooser/link call is in flight. */
    var googleSignInBusy by mutableStateOf(false)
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
        // Drive authUser from the AUTH STATE FLOW, not a one-shot read.
        // A snapshot taken here would freeze at "anonymous, unlinked" and
        // never notice the Google link landing — the Account section would
        // keep offering "Continue with Google" after a successful sign-in.
        viewModelScope.launch {
            c.auth.observeAuthState().collect { authUser = it }
        }
        // Re-arm the daily reminder on every app start (alarms die on reboot).
        viewModelScope.launch {
            val s = c.settings.settings.first()
            if (s.reminderEnabled) {
                ReminderScheduler.schedule(c.appContext, s.reminderHour, s.reminderMinute)
            }
        }
    }

    // ── Auth ──────────────────────────────────────────────────────

    /**
     * Runs [block] with a live session, signing in anonymously first if
     * needed — so backup/restore are one tap, not "tap to sign in, tap again
     * to actually do it". Auth failure lands in [onError].
     */
    private fun withAuth(onError: (String) -> Unit, block: suspend () -> Unit) {
        viewModelScope.launch {
            if (authUser == null) {
                when (val r = c.auth.signInAnonymously()) {
                    is AppResult.Success -> {
                        // The state flow above is the source of truth; this
                        // assignment only closes the round-trip so a
                        // backup-immediately-after-signin tap does not race
                        // the listener and re-enter signInAnonymously.
                        authUser = r.data
                        Analytics.log(Analytics.SIGN_IN, "method" to "anonymous")
                    }
                    is AppResult.Failure -> {
                        Logger.w(TAG, "signIn failed: ${r.error.message}")
                        onError(r.error.message)
                        return@launch
                    }
                }
            }
            block()
        }
    }

    /**
     * Link the session to Google so backup is keyed to an id the user can
     * recover on another phone.
     *
     * This replaces the old "Sign in for backup" stub, which signed in
     * ANONYMOUSLY and did nothing else: an anonymous uid is device-local
     * and unrecoverable, so everything "backed up" under one could never
     * be restored anywhere else — cross-device sync silently never worked.
     * [GoogleAuth.signInAndLink] LINKS rather than replaces, so progress
     * tied to the anonymous uid survives the upgrade.
     *
     * [context] should be an Activity so the credential UI opens inside
     * this task. Never blocks the tour or the tab: a dismissal is a silent
     * no-op, a failure only paints the backup status line.
     */
    fun signInWithGoogle(context: Context) {
        if (googleSignInBusy) return
        googleSignInBusy = true
        withAuth({ backupState = BackupState.Failed(it); googleSignInBusy = false }) {
            try {
                when (val result = GoogleAuth.signInAndLink(context, c.auth)) {
                    GoogleSignInResult.Cancelled ->
                        Logger.i(TAG, "Google sign-in dismissed")
                    is GoogleSignInResult.Success ->
                        Analytics.log(Analytics.SIGN_IN, "method" to "google")
                    is GoogleSignInResult.Failed -> {
                        Logger.w(TAG, "Google link failed: ${result.error.message}")
                        backupState = BackupState.Failed(result.error.message)
                    }
                }
            } finally {
                googleSignInBusy = false
            }
        }
    }

    /** Cloud backup only — never deletes local progress. */
    fun signOut() {
        c.auth.signOut()
        authUser = null
    }

    // ── Backup / restore ─────────────────────────────────────────

    fun backup() {
        if (backupState is BackupState.Working) return
        backupState = BackupState.Working(BackupState.Step.BACKUP)
        withAuth({ backupState = BackupState.Failed(it) }) {
            backupState = when (val r = c.cloudSync.upload()) {
                is AppResult.Success -> {
                    lastBackupAt = r.data
                    BackupState.Success(BackupState.Step.BACKUP)
                }
                is AppResult.Failure -> BackupState.Failed(r.error.message)
            }
        }
    }

    /** Step 1: fetch the cloud snapshot for the confirmation dialog. */
    fun prepareRestore() {
        if (backupState is BackupState.Working) return
        backupState = BackupState.Working(BackupState.Step.FETCH)
        withAuth({ backupState = BackupState.Failed(it) }) {
            backupState = when (val r = c.cloudSync.download()) {
                is AppResult.Success -> {
                    val snapshot = r.data
                    if (snapshot == null) {
                        BackupState.NotFound
                    } else {
                        restorePreview = snapshot
                        BackupState.Idle
                    }
                }
                is AppResult.Failure -> BackupState.Failed(r.error.message)
            }
        }
    }

    /** Step 2: user confirmed — replace local state. */
    fun confirmRestore() {
        val snapshot = restorePreview ?: return
        restorePreview = null
        backupState = BackupState.Working(BackupState.Step.RESTORE)
        viewModelScope.launch {
            backupState = when (val r = c.cloudSync.restore(snapshot)) {
                is AppResult.Success -> BackupState.Success(BackupState.Step.RESTORE)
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
