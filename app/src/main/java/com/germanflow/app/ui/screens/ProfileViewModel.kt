package com.germanflow.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.germanflow.app.core.Analytics
import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.core.ReminderScheduler
import com.germanflow.app.data.auth.AuthUser
import com.germanflow.app.data.auth.GoogleAuth
import com.germanflow.app.data.auth.GoogleSignInResult
import com.germanflow.app.data.cloud.AccountDeletion
import com.germanflow.app.data.cloud.AccountDeletionResult
import com.germanflow.app.data.cloud.ProgressSnapshot
import com.germanflow.app.data.db.ExamAttemptEntity
import com.germanflow.app.data.db.SavedConceptEntity
import com.germanflow.app.data.db.UserStateEntity
import com.germanflow.app.data.settings.AppSettings
import com.germanflow.app.data.settings.ThemeMode
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext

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

/**
 * Account deletion status as *data*, not as English copy — the same rule
 * [BackupState] documents, and deliberately a SEPARATE type: deletion has
 * an outcome backup can never have ([NeedsRecentLogin]), and reusing
 * [BackupState] would give that branch nowhere to live.
 *
 * No branch carries a sentence. The screen picks the string, which is what
 * lets the copy differ between "there is a cloud backup" and "there is only
 * this device" without the data layer knowing either exists.
 */
sealed interface DeleteState {
    /** Nothing in flight — the confirmation dialog has not been acted on. */
    data object Idle : DeleteState

    /** Cloud → auth → local wipe running. Not cancellable. */
    data object Working : DeleteState

    /** Everything is gone; the UI resets to the signed-out guest state. */
    data object Success : DeleteState

    /**
     * Firebase wants a fresh credential before it will delete the user.
     * The account and its local data are INTACT — this state exists so the
     * screen can offer the Google re-authentication retry instead of a
     * generic error the user can only fail at.
     */
    data object NeedsRecentLogin : DeleteState

    /** Stopped early; [reason] is enough to choose honest copy. */
    data class Failed(val reason: Reason) : DeleteState

    /** WHY it failed, never the exception text — Firebase messages stay put. */
    enum class Reason {
        /** No connection (or Firebase unreachable): nothing was deleted. */
        OFFLINE,

        /** Optional backend absent — deletion reduced to "no account here". */
        UNAVAILABLE,

        /** Anything else, including the local wipe failing after the rest went. */
        UNKNOWN
    }
}

/**
 * Data export (GDPR portability) status. Same reasoning as [DeleteState]:
 * typed outcomes so the screen owns every word shown to the user.
 *
 * Cancel is not a state: backing out of the system file picker leaves the
 * state at [Idle], which renders as the plain footer — a dismissed picker
 * is not an event worth telling anyone about.
 */
sealed interface ExportState {
    data object Idle : ExportState

    /** Snapshot built (or building) and the picked file being written. */
    data object Working : ExportState

    /** Written — auto-clears like the backup status line. */
    data object Done : ExportState

    /** Could not produce or write the file; [reason] picks the sentence. */
    data class Failed(val reason: Reason) : ExportState

    enum class Reason {
        /** Room snapshot could not be read/encoded. */
        READ,

        /** The chosen destination refused the write. */
        WRITE
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(private val c: AppContainer) : ViewModel() {

    var authUser by mutableStateOf<AuthUser?>(null)
        private set
    var backupState by mutableStateOf<BackupState>(BackupState.Idle)
        private set
    /**
     * Last SUCCESSFUL upload — seeded from settings in [init], so the
     * "Last backup" line survives a restart instead of going blank every
     * time the app is reopened. Null only when the preference has never
     * been written, i.e. this user has genuinely never backed up.
     */
    var lastBackupAt by mutableStateOf<Long?>(null)
        private set
    var restorePreview by mutableStateOf<ProgressSnapshot?>(null)
        private set

    /** See [DeleteState] — typed so the screen never renders raw error text. */
    var deletionState by mutableStateOf<DeleteState>(DeleteState.Idle)
        private set

    /** See [ExportState]. */
    var exportState by mutableStateOf<ExportState>(ExportState.Idle)
        private set

    /**
     * Deletion is one ordered operation (cloud → auth → local) that must
     * exist exactly once, so it lives behind its own object rather than in
     * this ViewModel; only the UI outcome belongs here.
     */
    private val accountDeletion = AccountDeletion(c.database, c.auth)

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
        // Re-arm the daily reminder on every app start (alarms die on reboot),
        // and seed the "Last backup" line from the persisted timestamp so it
        // is correct from the first frame rather than only after this session
        // happens to back up.
        viewModelScope.launch {
            val s = c.settings.settings.first()
            if (s.reminderEnabled) {
                ReminderScheduler.schedule(c.appContext, s.reminderHour, s.reminderMinute)
            }
            if (s.lastBackupAt > 0L) lastBackupAt = s.lastBackupAt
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

    // ── Account deletion ─────────────────────────────────────────

    /**
     * Run the one-shot deletion (cloud document → Firebase Auth user →
     * local Room wipe) and translate the typed result into [DeleteState].
     *
     * Every branch is a value: the screen decides what to say, so a raw
     * Firebase message can never reach the user. On success this also drops
     * the account-derived UI state (last-backup timestamp included — that
     * document no longer exists) so Profile reads as a fresh guest session
     * rather than as a signed-out screen still quoting a dead backup.
     */
    fun deleteAccount() {
        if (deletionState is DeleteState.Working || deletionState is DeleteState.Success) return
        deletionState = DeleteState.Working
        viewModelScope.launch {
            deletionState = when (val r = accountDeletion.delete()) {
                is AccountDeletionResult.Success -> {
                    authUser = null
                    backupState = BackupState.Idle
                    restorePreview = null
                    lastBackupAt = null
                    launchSetting { c.settings.setLastBackupAt(0L) }
                    Logger.i(TAG, "account deleted")
                    DeleteState.Success
                }
                is AccountDeletionResult.RequiresRecentLogin -> DeleteState.NeedsRecentLogin
                is AccountDeletionResult.Failed -> DeleteState.Failed(reasonFor(r.error))
            }
        }
    }

    /**
     * Close the deletion dialog and forget the attempt. Refused while
     * [DeleteState.Working]: abandoning an irreversible operation halfway
     * through would leave the UI claiming a state the run has not reached.
     */
    fun dismissDeletion() {
        if (deletionState is DeleteState.Working) return
        deletionState = DeleteState.Idle
    }

    /**
     * The retry behind [DeleteState.NeedsRecentLogin]: prove a fresh
     * sign-in, then run the deletion again.
     *
     * Two routes, because the two session shapes can prove "still me" in
     * different ways:
     *
     *  • Google-linked → [GoogleAuth.requestGoogleIdToken] +
     *    [com.germanflow.app.data.auth.AuthRepository.reauthenticate].
     *    Reauthentication is Firebase's own
     *    documented fix for `ERROR_REQUIRES_RECENT_LOGIN`: it resets the
     *    sign-in clock while keeping the uid, so nothing keyed to it is
     *    orphaned. Re-linking here would be a no-op — the provider is
     *    already linked — which is why [GoogleAuth.signInAndLink] alone
     *    cannot be the only route.
     *
     *  • Anonymous → [GoogleAuth.signInAndLink]. An anonymous session has
     *    no credential to reauthenticate with, so linking a fresh Google
     *    credential is the only fresh proof available to it (and it keeps
     *    the anonymous uid, so local progress stays attached).
     *
     * A dismissed chooser is silent: it leaves [DeleteState.NeedsRecentLogin]
     * standing, because backing out is a "not now", not a failure.
     */
    fun retryDeletion(context: Context) {
        if (googleSignInBusy || deletionState !is DeleteState.NeedsRecentLogin) return
        googleSignInBusy = true
        viewModelScope.launch {
            try {
                if (c.auth.currentUser()?.isGoogleLinked == true) {
                    when (val token = GoogleAuth.requestGoogleIdToken(context)) {
                        GoogleSignInResult.Cancelled -> return@launch
                        is GoogleSignInResult.Failed -> {
                            deletionState = DeleteState.Failed(reasonFor(token.error))
                            return@launch
                        }
                        is GoogleSignInResult.Success ->
                            when (val reauth = c.auth.reauthenticate(token.idToken)) {
                                is AppResult.Failure -> {
                                    deletionState = DeleteState.Failed(reasonFor(reauth.error))
                                    return@launch
                                }
                                is AppResult.Success -> Unit
                            }
                    }
                } else {
                    when (val linked = GoogleAuth.signInAndLink(context, c.auth)) {
                        GoogleSignInResult.Cancelled -> return@launch
                        is GoogleSignInResult.Failed -> {
                            deletionState = DeleteState.Failed(reasonFor(linked.error))
                            return@launch
                        }
                        is GoogleSignInResult.Success -> Unit
                    }
                }
                deleteAccount()
            } finally {
                googleSignInBusy = false
            }
        }
    }

    /** Typed failure → typed reason. The message never leaves this file. */
    private fun reasonFor(error: AppError): DeleteState.Reason = when (error) {
        is AppError.Network -> DeleteState.Reason.OFFLINE
        is AppError.Unavailable -> DeleteState.Reason.UNAVAILABLE
        else -> DeleteState.Reason.UNKNOWN
    }

    // ── Backup / restore ─────────────────────────────────────────

    fun backup() {
        if (backupState is BackupState.Working) return
        backupState = BackupState.Working(BackupState.Step.BACKUP)
        withAuth({ backupState = BackupState.Failed(it) }) {
            backupState = when (val r = c.cloudSync.upload()) {
                is AppResult.Success -> {
                    lastBackupAt = r.data
                    // Persist, not just set in memory: the line must survive a
                    // restart, and [AutoBackup] reads this same timestamp to
                    // decide when a daily upload is next due.
                    launchSetting { c.settings.setLastBackupAt(r.data) }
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

    // ── Data export (GDPR portability) ───────────────────────────

    /**
     * Build the snapshot and write it to [uri] — the destination the
     * system file picker handed back.
     *
     * Guest-only by design: no sign-in is consulted, because export is a
     * right over LOCAL data and a device that never had a network must be
     * able to honour it too. The picker is launched by the screen
     * (CreateDocument), which is what makes this permission-free — the
     * manifest declares no storage permission and must stay that way.
     */
    fun exportTo(uri: Uri) {
        if (exportState is ExportState.Working) return
        exportState = ExportState.Working
        viewModelScope.launch {
            exportState = when (val json = c.cloudSync.exportJson()) {
                is AppResult.Failure -> ExportState.Failed(ExportState.Reason.READ)
                is AppResult.Success -> writeExport(uri, json.data)
            }
        }
    }

    /** Write bytes on IO — the encode itself is tiny, the sink may not be. */
    private suspend fun writeExport(uri: Uri, json: String): ExportState =
        withContext(Dispatchers.IO) {
            runCatching {
                // SAFETY: CreateDocument returns a Uri the system just
                // granted us write access to for this result only — no
                // storage permission, no path handling, no scope to leak.
                val out = c.appContext.contentResolver.openOutputStream(uri)
                    ?: error("No output stream for $uri")
                out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }.fold(
                onSuccess = { ExportState.Done },
                onFailure = {
                    Logger.w(TAG, "export write failed", it)
                    ExportState.Failed(ExportState.Reason.WRITE)
                }
            )
        }

    fun clearExportResult() {
        exportState = ExportState.Idle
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
