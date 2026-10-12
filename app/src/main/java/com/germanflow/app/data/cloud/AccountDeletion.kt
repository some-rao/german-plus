package com.germanflow.app.data.cloud

import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.FirebaseGate
import com.germanflow.app.core.Logger
import com.germanflow.app.core.await
import com.germanflow.app.data.auth.AuthRepository
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Outcome of [AccountDeletion.delete] — a value, never an exception.
 *
 * NOT [AppResult]: "your credential is stale, sign in again and retry" is
 * neither a success nor a plain failure the user can fix by repeating the
 * same tap, and it must not be flattened into a red sentence. [AppError] is
 * a closed hierarchy owned by the core module, so the recent-login branch
 * gets its own type here — the same reasoning that produced
 * [com.germanflow.app.data.auth.GoogleSignInResult].
 *
 * None of these carry user-facing copy: the screen picks the string from
 * the state, which is what keeps "works offline" and "works translated"
 * true at the same time.
 */
sealed interface AccountDeletionResult {

    /**
     * The cloud document and the Firebase Auth user are gone and the
     * session is signed out locally.
     *
     * Local progress is deliberately NOT part of this: it survives, and
     * the learner simply becomes a guest again on this device (see the
     * class KDoc for why the wipe was removed).
     */
    data object Success : AccountDeletionResult

    /**
     * The current session is not Google-linked — anonymous, signed out, or
     * a link that was removed. NOTHING was deleted and nothing will be.
     *
     * A refusal, not a failure: there is no account here to delete, and
     * the old behaviour this replaced ("no account? then wipe this
     * device") destroyed a guest's local progress under a control that
     * promised to delete an ACCOUNT. The UI hides the whole affordance
     * from guests, so reaching this state means a stale screen — see
     * [AccountDeletion.delete]'s guard note.
     */
    data object NotGoogleLinked : AccountDeletionResult

    /**
     * Firebase refused with `ERROR_REQUIRES_RECENT_LOGIN`: the session was
     * signed in too long ago for a destructive operation.
     *
     * Deliberately its own state instead of `Failed` — NOTHING was deleted
     * (the account is intact and retryable), and the fix is a fresh Google
     * credential, not the same tap again.
     */
    data object RequiresRecentLogin : AccountDeletionResult

    /**
     * The Auth step stopped early and [error] says where, typed. Never
     * render [AppError.message] — it is developer text and may be a raw
     * Firebase message. The cloud document is best-effort and may already
     * be gone at this point (it runs first), which is the safe direction:
     * a request to be erased that leaves LESS data behind cannot betray
     * the intent.
     */
    data class Failed(val error: AppError) : AccountDeletionResult
}

/**
 * In-app account deletion — Google Play has required a working deletion
 * path *inside the app* since May 2024, and this is it. Play's policy asks
 * for the path for users who HAVE an account, which is exactly the set of
 * users this screen now serves: a Google-linked learner can delete their
 * account from inside the app, and a guest — who has no account to delete
 * — is not even offered the control, because offering it would be a lie
 * the old code used to tell (it "deleted" by wiping the device).
 *
 * The order is the interesting part:
 *
 *  1. **Cloud document first, best effort.** Firestore rules authorise the
 *     delete with THIS session's uid, so it has to happen while the user
 *     still exists — after step 2 nobody can prove ownership of the
 *     document any more. It is allowed to fail: someone asking to be
 *     erased must not be blocked from it by a flaky connection, so a
 *     failed cloud delete is logged and the run CONTINUES rather than
 *     aborting. Only `users/{uid}` for the CURRENT uid is ever touched —
 *     never iterated, never another document: this is that user's request
 *     and nobody else's.
 *
 *  2. **Firebase Auth user**, via [AuthRepository.deleteAccount] — the only
 *     step that can answer [AccountDeletionResult.RequiresRecentLogin]. On
 *     that answer we STOP: the account is untouched, so the retry that
 *     re-authenticates has an intact account to delete instead of a
 *     half-deleted one the user cannot finish removing.
 *
 *  3. **Sign out locally** so every screen returns to the guest state
 *     instead of holding a session that no longer exists.
 *
 * THE LOCAL ROOM WIPE THAT USED TO BE STEP 4 IS GONE, DELIBERATELY. It
 * used to clear chapters, sections, SRS cards, study days, concepts, exam
 * attempts and user state in one transaction. Product decision: deleting
 * an ACCOUNT is not the same intention as erasing what you learned, and
 * destroying a streak the learner built on this device as a side effect of
 * removing a cloud identity was the destructive surprise of the old flow.
 * Local progress now survives; the learner becomes a guest again and can
 * sign back in with the same Google account whenever they like.
 *
 * Analytics is likewise NOT touched — no [com.germanflow.app.core.Analytics]
 * call, no consent change, nothing disabled. Account deletion is an account
 * operation; folding a privacy-settings change into it would take away a
 * choice the user never made here.
 *
 * Everything degrades through [FirebaseGate]: a build with no
 * google-services.json has no Google-linked session, so the guard below
 * refuses before anything can throw — guest mode, the actual product, still
 * works with no network and no Firebase config.
 */
class AccountDeletion(private val auth: AuthRepository) {

    private companion object {
        const val TAG = "AccountDeletion"
        const val USERS = "users"
    }

    /**
     * Run steps 1 → 3 in order. Never throws past the caller: every
     * outcome is an [AccountDeletionResult], so the ViewModel can map it
     * to a typed UI state without a crash path. Cancellation still
     * propagates — that is structured concurrency, not a failure.
     *
     * GOOGLE-ONLY GUARD, FIRST AND ABSOLUTE. The screen hides the delete
     * affordance from anyone without a Google link, so this is a BACKSTOP
     * for a stale UI (a screen composed before a sign-out, a state racing
     * the auth listener) rather than the primary defence — but a backstop
     * that returns [AccountDeletionResult.NotGoogleLinked] is still worth
     * more than the silent success it replaces. Two old behaviours died
     * here: a guest used to "delete their account" by having this class
     * wipe every local row, and an anonymous session used to get the same
     * treatment under a button that promised to remove a cloud account it
     * never had. Refusing instead means the only thing this method will
     * ever delete is the CURRENT Google-linked user's account and backup.
     */
    suspend fun delete(): AccountDeletionResult = withContext(Dispatchers.IO) {
        val user = auth.currentUser()
        if (user == null || !user.isGoogleLinked) {
            Logger.w(TAG, "delete refused: current session is not Google-linked")
            return@withContext AccountDeletionResult.NotGoogleLinked
        }

        // 1 — best effort, never aborts (see class KDoc). Current uid only.
        deleteCloudDocument(user.uid)

        // 2 — stop the whole run if the account itself could not go.
        when (val account = auth.deleteAccount()) {
            is AccountDeletionResult.Success -> Unit
            else -> return@withContext account
        }

        // 3 — the session dies with the account; make every screen say so
        // immediately rather than waiting for the auth listener round-trip.
        auth.signOut()
        Logger.i(TAG, "account deleted — local progress left untouched")
        AccountDeletionResult.Success
    }

    /**
     * Drop users/{uid} — the whole document, so the progress blob, the
     * savedAt stamp and the version marker go together.
     *
     * Best effort by design (see the class KDoc): FirebaseGate turns "no
     * Firebase configured" into an Unavailable value instead of a throw,
     * and whatever it returns we log and move on to the auth user.
     */
    private suspend fun deleteCloudDocument(uid: String) {
        when (val r = FirebaseGate.guard("deleteCloudDocument") {
            Firebase.firestore.collection(USERS).document(uid).delete().await()
        }) {
            is AppResult.Success -> Logger.i(TAG, "cloud document deleted for $uid")
            // Continuing is the point — the account must still be deletable
            // when the network (or Firebase) is absent.
            is AppResult.Failure ->
                Logger.w(TAG, "cloud document NOT deleted — continuing: ${r.error.message}")
        }
    }
}
