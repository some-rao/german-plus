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
import kotlinx.coroutines.CancellationException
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

    /** Cloud document → Auth user → local sign-out running. Not cancellable. */
    data object Working : DeleteState

    /** The account is gone; the UI resets to the signed-out guest state. */
    data object Success : DeleteState

    /**
     * Firebase wants a fresh credential before it will delete the user.
     * The account and its cloud backup are INTACT — this state exists so the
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

        /**
         * The session is not Google-linked, so [AccountDeletion] refused
         * before deleting anything. A backstop for a stale screen, not an
         * error the user caused: the delete affordance is hidden from
         * guests, so reaching this means the page was composed before a
         * sign-out (or the Google link vanished underneath it).
         */
        NOT_LINKED,

        /** Anything else. */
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

/**
 * "Delete my backup" status — the same typed-state discipline as
 * [ExportState], and deliberately its own type again: this action has a
 * "the cloud copy is gone" beat ([Done]) that nothing else produces, and
 * its failure must never be free text either, because the screen renders
 * it as one sentence chosen from the state.
 */
sealed interface DeleteBackupState {
    /** Nothing in flight; the footer promises what a new backup will do. */
    data object Idle : DeleteBackupState

    /** The Firestore document is being removed. Auth and local rows stay. */
    data object Working : DeleteBackupState

    /** The document is gone. Auto-clears like the export status line. */
    data object Done : DeleteBackupState

    /** Could not remove it (offline, Firebase absent, refused). */
    data object Failed : DeleteBackupState
}

/**
 * The AUTOMATIC restore offer: a Google link landed, a backup already
 * exists for that uid, and now the learner has to be — or must NOT be —
 * asked about it.
 *
 * A separate type from [BackupState] on purpose: [BackupState] drives the
 * status line of controls the learner pressed ("Back up now", "Restore
 * from cloud"), while this one appears UNPROMPTED, carries its own
 * "keep what's on this device" escape hatch, and must be able to show
 * "Restoring… / Backup restored" on a screen (My Account) that has no
 * backup status line at all. Reusing [BackupState] would drag the manual
 * restore's dialog open behind it and leave this surface without a voice.
 *
 * No phase carries a sentence. [Phase.FAILED] carries nothing at all: the
 * screen owns the words, exactly as everywhere else in this file.
 */
data class RestoreOffer(
    val snapshot: ProgressSnapshot,
    val phase: Phase = Phase.ASK
) {
    enum class Phase {
        /** A backup exists and this device has work in it: the user chooses. */
        ASK,

        /** The chosen (or automatic) restore is running. Not cancellable. */
        WORKING,

        /** Restored — a beat of confirmation, then the dialog closes itself. */
        DONE,

        /** Refused locally; the snapshot is kept so "Try again" can work. */
        FAILED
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

    /** See [DeleteBackupState]. */
    var deleteBackupState by mutableStateOf<DeleteBackupState>(DeleteBackupState.Idle)
        private set

    /**
     * See [RestoreOffer] — non-null only while an automatic restore is
     * being offered or carried out, so exactly one screen can render it
     * (whichever one the check ran on) and it never lingers across a
     * sign-out.
     */
    var restoreOffer by mutableStateOf<RestoreOffer?>(null)
        private set

    /**
     * Deletion is one ordered operation (cloud document → Auth user →
     * local sign-out — NO local wipe, see [AccountDeletion]) that must
     * exist exactly once, so it lives behind its own object rather than in
     * this ViewModel; only the UI outcome belongs here.
     */
    private val accountDeletion = AccountDeletion(c.auth)

    /**
     * Memo: which uid this ViewModel has already run the restore check
     * for. Auth state re-emits on token refreshes, and a check that
     * concluded "nothing to offer" must not turn into a Firestore read on
     * every emission for the rest of the session.
     */
    private var restoreCheckedUid: String = ""

    /** See [restoreCheckedUid]; also serialises the two trigger points. */
    private var restoreCheckBusy: Boolean = false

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

    /**
     * Set ONLY by [signInWithGoogle].
     *
     * Needed because sign-in failures share [backupState] with cloud
     * backup and restore failures — all three write `Failed`. Without this
     * flag the screen could only test `backupState is Failed`, and a
     * learner who signed out after a failed *restore* would be told their
     * sign-in had failed, which never happened. One extra bit buys the
     * screen a sentence that is always about what the learner just did.
     */
    var signInError by mutableStateOf(false)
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
            var firstEmission = true
            c.auth.observeAuthState().collect {
                authUser = it
                // One restore check per uid, and only on the FIRST emission
                // if it is already Google-linked — the "opening the app
                // signed in" case. The "link just landed" case is triggered
                // by [signInWithGoogle] instead, on the screen where the
                // learner actually did it: a tab's ViewModel following the
                // link across screens would raise a dialog behind whatever
                // is on top and then swallow it when the tab is left.
                if (firstEmission) {
                    firstEmission = false
                    if (it?.isGoogleLinked == true) maybeOfferRestore()
                }
            }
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
        signInError = false
        withAuth({ backupState = BackupState.Failed(it); signInError = true; googleSignInBusy = false }) {
            try {
                when (val result = GoogleAuth.signInAndLink(context, c.auth)) {
                    GoogleSignInResult.Cancelled ->
                        Logger.i(TAG, "Google sign-in dismissed")
                    is GoogleSignInResult.Success -> {
                        signInError = false
                        Analytics.log(Analytics.SIGN_IN, "method" to "google")
                        // The link just landed on THIS uid: if a backup
                        // already exists for it, this is the moment a
                        // restore is worth offering (see maybeOfferRestore).
                        maybeOfferRestore()
                    }
                    is GoogleSignInResult.Failed -> {
                        Logger.w(TAG, "Google link failed: ${result.error.message}")
                        backupState = BackupState.Failed(result.error.message)
                        signInError = true
                    }
                }
            } finally {
                googleSignInBusy = false
            }
        }
    }

    /**
     * Cloud backup only — never deletes local progress.
     *
     * A pending restore offer dies with the session that raised it: it
     * was addressed to an account that is no longer signed in, and showing
     * it to whoever signs in next would be both confusing and wrong. The
     * uid it was offered for is ALREADY recorded in settings (that is the
     * whole point of the once-per-uid latch), so walking away by signing
     * out counts as "not answered" and the prompt will not come back.
     */
    fun signOut() {
        restoreOffer = null
        c.auth.signOut()
        authUser = null
    }

    // ── Account deletion ─────────────────────────────────────────

    /**
     * Run the one-shot deletion (cloud document → Firebase Auth user →
     * local sign-out) and translate the typed result into [DeleteState].
     *
     * NO LOCAL WIPE, deliberately: [AccountDeletion] leaves every local row
     * alone, so a deleted account leaves the learner a guest on this device
     * with their progress still here. Account deletion is not data erasure.
     *
     * Google-linked sessions only — [AccountDeletion.delete] refuses
     * anything else with [AccountDeletionResult.NotGoogleLinked] rather
     * than falling back to "wipe this device", which is what the old flow
     * did to guests.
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
                    restoreOffer = null
                    lastBackupAt = null
                    launchSetting { c.settings.setLastBackupAt(0L) }
                    Logger.i(TAG, "account deleted")
                    DeleteState.Success
                }
                is AccountDeletionResult.NotGoogleLinked ->
                    DeleteState.Failed(DeleteState.Reason.NOT_LINKED)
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
        signInError = false
    }

    // ── Delete my backup (the cloud copy, not the account) ───────

    /**
     * Remove the Firestore backup document and NOTHING ELSE (see
     * [com.germanflow.app.data.cloud.ProgressSyncRepository.deleteBackup]): the Auth user, the Google
     * link and every local row stay exactly as they are. "Delete my data
     * from the cloud" and "delete my account" are different intentions,
     * and a learner who only meant the first must not lose the second to
     * get it.
     *
     * Google-linked sessions only. A guest has no backup and no uid to
     * key one to, so the control is hidden from them and this guard is
     * the backstop for a stale screen — refusing (as a typed [Failed])
     * rather than pretending to succeed.
     *
     * The local "last backup" timestamp is deliberately NOT reset. It is
     * [AutoBackup]'s due-clock: zeroing it would make the next app start
     * re-upload at once, silently reversing the deletion the learner just
     * confirmed — the exact "the button did nothing" impression the row's
     * footer exists to prevent. The footer instead tells the truth of this
     * build ("a new backup is made the next time you finish a lesson"),
     * which is the `runAfterSection` trigger, and the timestamp on
     * Profile remains a true statement about the last upload until then.
     */
    fun deleteBackup() {
        if (deleteBackupState is DeleteBackupState.Working) return
        if (authUser?.isGoogleLinked != true) {
            Logger.w(TAG, "deleteBackup refused: no Google-linked session")
            deleteBackupState = DeleteBackupState.Failed
            return
        }
        deleteBackupState = DeleteBackupState.Working
        viewModelScope.launch {
            deleteBackupState = when (c.cloudSync.deleteBackup()) {
                is AppResult.Success -> {
                    Logger.i(TAG, "cloud backup deleted")
                    DeleteBackupState.Done
                }
                is AppResult.Failure -> DeleteBackupState.Failed
            }
        }
    }

    /**
     * Clear the auto-dismissing status beat. Refused mid-run: the screen
     * shows "Deleting..." because the deletion is still happening, and
     * clearing that would claim a settled state the run has not reached.
     */
    fun clearDeleteBackupResult() {
        if (deleteBackupState is DeleteBackupState.Done ||
            deleteBackupState is DeleteBackupState.Failed
        ) {
            deleteBackupState = DeleteBackupState.Idle
        }
    }

    // ── Automatic restore offer ──────────────────────────────────

    /**
     * A Google link has landed (or was already there): check whether a
     * backup exists for this uid, and if so decide between the two honest
     * outcomes.
     *
     * THE DECISION TREE, in full:
     *
     *  • Not Google-linked, signed out, no uid, no Firebase, no network →
     *    TOTAL NO-OP. Nothing is downloaded, nothing is written to
     *    settings, nothing is thrown. Guest mode with no network must not
     *    be able to feel this code.
     *  • This uid already asked about ([AppSettings.restoreOfferedUid])
     *    or already checked in this ViewModel → no-op. Asked at most ONCE
     *    per uid, forever, so the learner is never nagged on every open.
     *  • Download fails → no-op, and the uid is NOT latched: a phone that
     *    happens to be offline at launch gets its offer next time.
     *  • [com.germanflow.app.data.cloud.ProgressSyncRepository.download]
     *    says `Success(null)` (never backed up) → no-op, NOT latched, for
     *    the same reason: a backup
     *    that shows up later from another device must still be offerable.
     *  • Backup exists AND local progress is EMPTY → RESTORE AUTOMATICALLY.
     *    There is nothing on this device to lose, so asking would be
     *    theatre; the dialog that follows only reports "Restoring… →
     *    Backup restored", it does not ask anything.
     *  • Backup exists AND local progress is NON-EMPTY → ASK, with a real
     *    choice: restoring replaces work the learner did here on purpose.
     *
     * In both the automatic and the asked cases the uid is latched the
     * moment we ACT on the backup — before the dialog is even shown — so a
     * learner who answers "keep what's on this device", or who simply
     * signs out instead of choosing, is never asked again for that uid.
     * Re-asking someone who already walked away is the failure mode this
     * latch exists to prevent; the manual "Restore from cloud" row on
     * Profile remains available whenever they change their mind.
     */
    private fun maybeOfferRestore() {
        if (restoreCheckBusy) return
        if (restoreOffer != null) return
        // Read the session from auth itself, not from [authUser]: the link
        // has usually just landed and the state flow may not have caught up.
        val user = runCatching { c.auth.currentUser() }.getOrNull() ?: return
        if (!user.isGoogleLinked || user.uid.isBlank()) return
        val uid = user.uid
        if (restoreCheckedUid == uid) return
        restoreCheckedUid = uid
        restoreCheckBusy = true
        viewModelScope.launch {
            try {
                if (c.settings.settings.first().restoreOfferedUid == uid) return@launch
                when (val r = c.cloudSync.download()) {
                    is AppResult.Failure -> Unit
                    is AppResult.Success -> {
                        val snapshot = r.data ?: return@launch
                        if (localProgressIsEmpty()) {
                            markRestoreOffered(uid)
                            restoreOffer = RestoreOffer(snapshot, RestoreOffer.Phase.WORKING)
                            runRestoreOffer(snapshot)
                        } else {
                            markRestoreOffered(uid)
                            restoreOffer = RestoreOffer(snapshot)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Exception) {
                // The offer is an enhancement layered on top of the study
                // loop: any surprise here is logged and swallowed, never
                // surfaced and never fatal.
                Logger.w(TAG, "restore offer check failed", t)
            } finally {
                restoreCheckBusy = false
            }
        }
    }

    /** The dialog's "Restore" (and "Try again") action. */
    fun confirmRestoreOffer() {
        val offer = restoreOffer ?: return
        if (offer.phase == RestoreOffer.Phase.WORKING || offer.phase == RestoreOffer.Phase.DONE) return
        restoreOffer = offer.copy(phase = RestoreOffer.Phase.WORKING)
        viewModelScope.launch { runRestoreOffer(offer.snapshot) }
    }

    /**
     * The dialog's "Keep what's on this device" action, and the path a
     * sign-out takes. The uid was latched when the offer was made, so
     * neither route can resurrect the prompt.
     */
    fun dismissRestoreOffer() {
        restoreOffer = null
    }

    /** Replace local state with the offered snapshot; typed outcome only. */
    private suspend fun runRestoreOffer(snapshot: ProgressSnapshot) {
        restoreOffer = restoreOffer?.copy(
            phase = when (c.cloudSync.restore(snapshot)) {
                is AppResult.Success -> {
                    Logger.i(TAG, "restore offer applied")
                    RestoreOffer.Phase.DONE
                }
                is AppResult.Failure -> RestoreOffer.Phase.FAILED
            }
        )
    }

    /**
     * Is there anything on this device a restore would DESTROY?
     *
     * Deliberately narrow: a completed section, a saved concept, an exam
     * attempt — the three things a learner does on purpose. Rows seeded by
     * merely opening a chapter are not work, so a device with nothing done
     * on it still counts as empty and the backup is applied without being
     * asked about (nothing to lose).
     *
     * A failure to read defaults to NON-empty: assuming there is work to
     * protect can only cost the learner one dialog, while the opposite
     * assumption can silently delete what they did.
     */
    private suspend fun localProgressIsEmpty(): Boolean = try {
        val chapters = c.progress.observeChapters().first()
        val anySectionDone = chapters.any { ch ->
            c.progress.observeSections(ch.chapterId).first().any { it.status == "DONE" }
        }
        !anySectionDone &&
            c.progress.observeConcepts().first().isEmpty() &&
            c.progress.observeAllExamAttempts().first().isEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Exception) {
        Logger.w(TAG, "local emptiness check failed — assuming progress exists", t)
        false
    }

    /**
     * Settle the once-per-uid latch. Written before the prompt appears, so
     * every exit from the offer — restore, keep-local, sign-out, process
     * death — counts as "already asked". A settings write that fails is
     * logged and ignored: the worst case is being asked again later, which
     * is strictly better than never being offered the backup at all.
     */
    private suspend fun markRestoreOffered(uid: String) {
        runCatching { c.settings.setRestoreOfferedUid(uid) }
            .onFailure { Logger.w(TAG, "restore latch write failed", it) }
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
