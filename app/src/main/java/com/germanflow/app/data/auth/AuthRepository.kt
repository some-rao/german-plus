package com.germanflow.app.data.auth

import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.FirebaseGate
import com.germanflow.app.core.Logger
import com.germanflow.app.core.await
import com.germanflow.app.data.cloud.AccountDeletionResult
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

/** Platform-independent user view — UI never touches Firebase types. */
data class AuthUser(
    val uid: String,
    val isAnonymous: Boolean,
    val providers: List<String> = emptyList(),
    val email: String? = null,
    val displayName: String? = null,
    /**
     * The Google account's profile photo, as a URL string.
     *
     * Nullable and OPTIONAL everywhere it is read: an anonymous session has
     * none, a linked account may have one that fails to download, and the
     * whole app must keep working with no network and no Firebase config.
     * The UI degrades to the person glyph rather than rendering a hole, so
     * nothing here may ever be assumed non-null by callers.
     */
    val photoUrl: String? = null
) {
    /**
     * True once Google has been LINKED onto this session.
     *
     * The distinction matters more than it looks: an anonymous session that
     * is signed in but not Google-linked still has a device-local uid, so a
     * backup written under it can never be restored on another phone. The
     * UI must be able to tell "signed in" from "syncs across devices".
     */
    val isGoogleLinked: Boolean
        get() = providers.contains(GoogleAuthProvider.PROVIDER_ID)
}

/**
 * Anonymous-first auth with optional upgrade to Google.
 *
 * Every call degrades to AppResult — before the Firebase project is
 * configured (no google-services.json) FirebaseAuth throws
 * IllegalStateException, which surfaces as AppError.Unavailable and the
 * app keeps working fully offline (guest mode is the default product).
 */
class AuthRepository {

    private fun auth() = Firebase.auth   // throws if Firebase not initialized

    private inline fun <T> guard(what: String, block: () -> T): AppResult<T> =
        FirebaseGate.guard(what, block)

    fun currentUser(): AuthUser? = runCatching { auth().currentUser }.getOrNull()?.toAuthUser()

    fun isSignedIn(): Boolean = currentUser() != null

    /** Emits on every sign-in/out; completes never (auth state lives as long as the app). */
    fun observeAuthState(): Flow<AuthUser?> = callbackFlow {
        val auth = runCatching { auth() }.getOrElse {
            trySend(null); close(); return@callbackFlow
        }
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.toAuthUser())
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /** First-launch sign-in. Idempotent: already signed-in users keep their uid. */
    suspend fun signInAnonymously(): AppResult<AuthUser> = withContext(Dispatchers.IO) {
        guard("signInAnonymously") {
            if (auth().currentUser != null) return@guard auth().currentUser!!.toAuthUser()
            auth().signInAnonymously().await().user!!.toAuthUser()
        }
    }

    /**
     * Upgrade the anonymous session to Google — link, never replace, so
     * local progress tied to the anonymous uid survives. The UI layer
     * obtains the idToken (Credential Manager / Google Sign-In).
     *
     * LINK, THEN FALL BACK TO SIGN IN.
     *
     * Linking is the default because it is the only outcome that keeps the
     * current uid. But Firebase permits ONE user per Google identity per
     * project, and the very common case breaks that assumption: the learner
     * links Google, then uninstalls or changes phone. The reinstall mints a
     * brand new anonymous uid, while the Google identity stays claimed by
     * the account from the previous install. Linking can never succeed
     * against it — [FirebaseAuthUserCollisionException], not a transient
     * error — so treating that as "Couldn't sign in" makes the app
     * permanently unsigninable on the device.
     *
     * Signing IN is the right outcome here, not a consolation prize: the
     * account being refused is the one holding the learner's cloud backup,
     * and it is the Google account they just picked. Nothing is lost by
     * changing uid, because local progress is keyed to the device, not to
     * the session (see [com.germanflow.app.data.progress.ProgressRepository]).
     * The caller ([GoogleAuth.signInAndLink]) still reports Success, so the
     * normal restore offer runs against the account that actually has
     * something to restore.
     */
    suspend fun upgradeToGoogle(idToken: String): AppResult<AuthUser> = withContext(Dispatchers.IO) {
        guard("upgradeToGoogle") {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val user = auth().currentUser
                ?: error("Not signed in — call signInAnonymously first")
            try {
                user.linkWithCredential(credential).await().user!!.toAuthUser()
            } catch (e: FirebaseAuthUserCollisionException) {
                Logger.i(
                    TAG,
                    "identity already owned by another user — signing in instead of linking"
                )
                auth().signInWithCredential(credential).await().user!!.toAuthUser()
            }
        }
    }

    /** Cloud backup only — never deletes local progress. */
    fun signOut() {
        guard("signOut") { auth().signOut() }
    }

    /**
     * Delete the Firebase Auth user — step 2 of account deletion
     * ([com.germanflow.app.data.cloud.AccountDeletion] owns the full
     * sequence: cloud document → this → local Room wipe).
     *
     * THE TRAP this method exists to survive: [FirebaseUser.delete] refuses
     * when the session credential is stale. A phone that has been signed in
     * for days without a fresh sign-in gets
     * [FirebaseAuthRecentLoginRequiredException] (`ERROR_REQUIRES_RECENT_LOGIN`),
     * which is invisible in development — every fresh test session succeeds
     * — and then breaks exactly the user Google's policy is aimed at. It is
     * therefore surfaced as [AccountDeletionResult.RequiresRecentLogin], a
     * state of its own, so the screen can explain it and retry through a
     * real re-authentication instead of showing a dead end. Flattening it
     * into `AppError.Unknown` (which `FirebaseGate.guard` would do) is the
     * failure mode this signature is shaped against.
     *
     * No raw Firebase message ever reaches the UI: the caller only ever
     * sees the sealed type above.
     *
     * "Success" means *no Firebase Auth user remains under this session*.
     * On a build with no google-services.json there is nothing to delete,
     * so the same end state is reported as a success rather than a crash.
     *
     * Local Room is deliberately NOT wiped here. Clearing the device was
     * never what "delete my account" meant, and it destroyed progress the
     * learner had not asked to lose — the account is gone, the progress on
     * the phone is not. Guests are refused upstream in AccountDeletion, so
     * this path only ever runs for a Google-linked session.
     */
    suspend fun deleteAccount(): AccountDeletionResult = withContext(Dispatchers.IO) {
        val user = runCatching { auth().currentUser }.getOrElse {
            // Not configured / not initialized: there is no auth user to
            // delete, which is the state we were asked to reach anyway.
            Logger.i(TAG, "deleteAccount: no Firebase user (${it.message})")
            null
        } ?: return@withContext AccountDeletionResult.Success

        try {
            user.delete().await()
            Logger.i(TAG, "auth user deleted")
            AccountDeletionResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isRecentLoginRequired(e)) {
                Logger.w(TAG, "deleteAccount: stale credential, re-auth required")
                AccountDeletionResult.RequiresRecentLogin
            } else {
                Logger.w(TAG, "deleteAccount failed", e)
                AccountDeletionResult.Failed(authError("deleteAccount", e))
            }
        }
    }

    /**
     * Prove a FRESH sign-in for the current session without changing who
     * the user is.
     *
     * This is Firebase's own documented fix for the exception
     * [deleteAccount] reports as [AccountDeletionResult.RequiresRecentLogin]:
     * `reauthenticate()` exists precisely to reset "when did this user last
     * sign in" while keeping the uid — and therefore everything keyed to it
     * — untouched. A sign-out/sign-in round trip would do the same reset but
     * swap identities, orphaning local progress, so it is never the path.
     *
     * Only valid for a provider already LINKED to this user (the Google
     * account chooser supplies that credential). An anonymous session has
     * nothing to reauthenticate with; callers link instead via
     * [GoogleAuth.signInAndLink], which is the only fresh proof available
     * to it.
     */
    suspend fun reauthenticate(idToken: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        guard("reauthenticate") {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val user = auth().currentUser ?: error("Not signed in — call signInAnonymously first")
            user.reauthenticate(credential).await()
            Unit
        }
    }

    /**
     * Whether [t] is Firebase's "sign in again first" refusal.
     *
     * Both the exception type AND the code string are matched, on purpose:
     * the Android SDK throws [FirebaseAuthRecentLoginRequiredException] and
     * reports `ERROR_REQUIRES_RECENT_LOGIN`, while most guides (and the
     * usual shorthand) quote `ERROR_RECENT_LOGIN_REQUIRED`, which does not
     * exist anywhere in the Android artifacts. Checking one literal and
     * getting it wrong would silently turn a retryable state into "delete
     * failed" on every old session — precisely the bug that is invisible
     * until it ships.
     */
    private fun isRecentLoginRequired(t: Throwable): Boolean =
        t is FirebaseAuthRecentLoginRequiredException ||
            (t as? FirebaseAuthException)?.errorCode.let {
                it == ERROR_REQUIRES_RECENT_LOGIN || it == ERROR_RECENT_LOGIN_REQUIRED
            }

    /**
     * Same mapping as [FirebaseGate], but run AFTER [isRecentLoginRequired]
     * — `guard()` would fold the recent-login case into `AppError.Unknown`
     * and the typed branch would become unreachable.
     *
     * [FirebaseNetworkException] is matched explicitly because offline is
     * the normal state of a phone: it is NOT an `IOException`, so the
     * generic gate never recognised it, and the UI must be able to say
     * "you're offline, nothing was deleted" rather than "unknown error".
     */
    private fun authError(what: String, e: Exception): AppError = when {
        e is IllegalStateException || e is ClassNotFoundException ->
            AppError.Unavailable("$what: Firebase not configured", e)
        e is FirebaseNetworkException || e is IOException ->
            AppError.Network("$what failed: ${e.message}", e)
        // The code is the useful part of an auth failure; the message is
        // often a sentence addressed to a developer, never to a learner.
        e is FirebaseAuthException ->
            AppError.Unknown("$what failed: ${e.errorCode}", e)
        else ->
            AppError.Unknown("$what failed: ${e.message}", e)
    }

    /**
     * Map the Firebase user to the platform-neutral shape the UI consumes.
     *
     * WHY THIS IS NOT A STRAIGHT FIELD COPY — [FirebaseUser.getDisplayName]
     * and [FirebaseUser.getPhotoUrl] are abstract, and the concrete
     * implementation reports the PRIMARY provider entry. For a session that
     * started anonymous and then took a Google credential, that primary
     * entry is the `firebase` pseudo-provider, which carries an email and
     * nothing else. The Google profile — name and photo — is sitting in
     * [FirebaseUser.getProviderData] under `google.com` and is never
     * reached by the top-level getters.
     *
     * Observed consequence, on a device, after a successful sign-in: the
     * My Account row rendered the correct email (proving [AuthUser.isGoogleLinked]
     * was true) while the Profile header rendered the guest label and the
     * person glyph, because [AuthUser.displayName] and [AuthUser.photoUrl]
     * came through null. Both getters are therefore tried top-level first,
     * then against the Google entry — correct whichever way Firebase
     * orders [FirebaseUser.getProviderData], and the Google entry is the
     * one we mean anyway: the UI only personalises when Google is linked.
     */
    private fun com.google.firebase.auth.FirebaseUser.toAuthUser(): AuthUser {
        val google = providerData
            .firstOrNull { it.providerId == GoogleAuthProvider.PROVIDER_ID }

        return AuthUser(
            uid = uid,
            isAnonymous = isAnonymous,
            providers = (listOf(providerId) + providerData.map { it.providerId }).distinct(),
            // Only present once Google is linked — the account picker is the
            // first place the user's email exists at all in guest mode.
            email = email ?: google?.email,
            displayName = displayName?.takeIf { it.isNotBlank() }
                ?: google?.displayName?.takeIf { it.isNotBlank() },
            // The one piece of the Google profile the UI shows without asking,
            // so AuthUser never carries a platform type (same rule as every
            // other field here), and null for anonymous sessions — which is
            // exactly what makes the avatar degrade to a glyph.
            photoUrl = photoUrl?.toString()?.takeIf { it.isNotBlank() }
                ?: google?.photoUrl?.toString()?.takeIf { it.isNotBlank() }
        )
    }

    private companion object {
        const val TAG = "Auth"

        /** What the Android SDK actually reports (see isRecentLoginRequired). */
        const val ERROR_REQUIRES_RECENT_LOGIN = "ERROR_REQUIRES_RECENT_LOGIN"

        /** What every guide quotes — never present on Android, matched anyway. */
        const val ERROR_RECENT_LOGIN_REQUIRED = "ERROR_RECENT_LOGIN_REQUIRED"
    }
}
