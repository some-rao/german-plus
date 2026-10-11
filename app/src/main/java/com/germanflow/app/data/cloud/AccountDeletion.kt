package com.germanflow.app.data.cloud

import androidx.room.withTransaction
import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.FirebaseGate
import com.germanflow.app.core.Logger
import com.germanflow.app.core.await
import com.germanflow.app.data.auth.AuthRepository
import com.germanflow.app.data.db.AppDatabase
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CancellationException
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

    /** Cloud document, Firebase Auth user and every local row are gone. */
    data object Success : AccountDeletionResult

    /**
     * Firebase refused with `ERROR_REQUIRES_RECENT_LOGIN`: the session was
     * signed in too long ago for a destructive operation.
     *
     * Deliberately its own state instead of `Failed` — NOTHING was deleted
     * (the local wipe never ran, so the account is intact and retryable),
     * and the fix is a fresh Google credential, not the same tap again.
     */
    data object RequiresRecentLogin : AccountDeletionResult

    /**
     * The run stopped early and [error] says where, typed. Never render
     * [AppError.message] — it is developer text and may be a raw Firebase
     * message. If the failure came from step 3 the account is already gone
     * and only the local rows are left, so "try again" stays a valid offer.
     */
    data class Failed(val error: AppError) : AccountDeletionResult
}

/**
 * In-app account deletion — Google Play has required a working deletion
 * path *inside the app* since May 2024, and this is it.
 *
 * The order is the interesting part:
 *
 *  1. **Cloud document first, best effort.** Firestore rules authorise the
 *     delete with THIS session's uid, so it has to happen while the user
 *     still exists — after step 2 nobody can prove ownership of the
 *     document any more. It is allowed to fail: someone asking to be
 *     erased must still be able to clear this device when the network is
 *     down or Firebase is not configured, so a failed cloud delete is
 *     logged and the run CONTINUES rather than aborting. The visible
 *     consequence (a cloud failure followed by a step-2 success leaves an
 *     orphaned account) fails towards "less data exists", which is the
 *     safe direction for a deletion request.
 *
 *  2. **Firebase Auth user**, via [AuthRepository.deleteAccount] — the only
 *     step that can answer [AccountDeletionResult.RequiresRecentLogin]. On
 *     that answer we STOP: local rows are untouched, so the retry that
 *     re-authenticates has an intact account to delete instead of a
 *     half-deleted one the user cannot finish removing.
 *
 *  3. **Local Room rows in ONE transaction.** A partial wipe would leave
 *     the app in a state the user never agreed to and cannot repair from
 *     the UI, so it is all-or-nothing.
 *
 * Everything degrades through [FirebaseGate]: a build with no
 * google-services.json has no auth user and no cloud document, so deletion
 * reduces to "wipe this device" — guest mode, the actual product, still
 * works with no network and no Firebase config.
 */
class AccountDeletion(
    private val db: AppDatabase,
    private val auth: AuthRepository
) {

    private companion object {
        const val TAG = "AccountDeletion"
        const val USERS = "users"
    }

    /**
     * Run steps 1 → 3 in order. Never throws past the caller: every
     * outcome is an [AccountDeletionResult], so the ViewModel can map it
     * to a typed UI state without a crash path. Cancellation still
     * propagates — that is structured concurrency, not a failure.
     */
    suspend fun delete(): AccountDeletionResult = withContext(Dispatchers.IO) {
        // 1 — best effort, never aborts (see class KDoc).
        auth.currentUser()?.uid?.let { deleteCloudDocument(it) }

        // 2 — stop the whole run if the account itself could not go.
        when (val account = auth.deleteAccount()) {
            is AccountDeletionResult.Success -> Unit
            else -> return@withContext account
        }

        // 3 — everything local, atomically.
        when (val local = clearLocal()) {
            is AppResult.Success -> AccountDeletionResult.Success
            is AppResult.Failure -> AccountDeletionResult.Failed(local.error)
        }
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
            // Continuing is the point — a user must still be able to get
            // rid of local data when the network (or Firebase) is absent.
            is AppResult.Failure ->
                Logger.w(TAG, "cloud document NOT deleted — continuing: ${r.error.message}")
        }
    }

    /**
     * Every table, in one transaction — a half-wiped device is a state the
     * user never agreed to and has no way back from.
     *
     * [com.germanflow.app.data.db.ReviewLogDao] is the one DAO without a
     * `deleteAll()` (it only ever inserts), so `review_log` is cleared with
     * a raw statement issued on `openHelper` — the SAME connection the
     * transaction was begun on, so it commits and rolls back with the rest
     * instead of escaping the atomic block. Room's invalidation tracker
     * still sees it (the DELETE fires the table triggers), so the observing
     * Flows on the Profile screen empty out as if the DAOs had done it.
     */
    private suspend fun clearLocal(): AppResult<Unit> = try {
        db.withTransaction {
            db.chapterDao().deleteAll()
            db.sectionDao().deleteAll()
            db.srsDao().deleteAll()
            db.studyDayDao().deleteAll()
            db.conceptDao().deleteAll()
            db.examAttemptDao().deleteAll()
            db.userStateDao().deleteAll()
            db.openHelper.writableDatabase.execSQL("DELETE FROM `review_log`")
        }
        Logger.i(TAG, "local progress wiped")
        AppResult.Success(Unit)
    } catch (e: CancellationException) {
        // Not a failure — the caller went away; rethrow so structured
        // concurrency keeps working (a swallowed cancel would report a
        // half-finished deletion as an error).
        throw e
    } catch (e: Exception) {
        Logger.e(TAG, "local wipe failed", e)
        AppResult.Failure(AppError.Storage("Local wipe failed: ${e.message}", e))
    }
}
