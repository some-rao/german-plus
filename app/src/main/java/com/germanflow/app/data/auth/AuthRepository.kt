package com.germanflow.app.data.auth

import com.germanflow.app.core.AppResult
import com.germanflow.app.core.FirebaseGate
import com.germanflow.app.core.await
import com.google.firebase.Firebase
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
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
    val displayName: String? = null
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
     */
    suspend fun upgradeToGoogle(idToken: String): AppResult<AuthUser> = withContext(Dispatchers.IO) {
        guard("upgradeToGoogle") {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val user = auth().currentUser
                ?: error("Not signed in — call signInAnonymously first")
            user.linkWithCredential(credential).await().user!!.toAuthUser()
        }
    }

    /** Cloud backup only — never deletes local progress. */
    fun signOut() {
        guard("signOut") { auth().signOut() }
    }

    private fun com.google.firebase.auth.FirebaseUser.toAuthUser() = AuthUser(
        uid = uid,
        isAnonymous = isAnonymous,
        providers = (listOf(providerId) + providerData.map { it.providerId }).distinct(),
        // Only present once Google is linked — the account picker is the
        // first place the user's email exists at all in guest mode.
        email = email,
        displayName = displayName
    )
}
