package com.germanflow.app.data.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.FirebaseGate
import com.germanflow.app.core.Logger
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Outcome of talking to Google.
 *
 * NOT [AppResult]: the user backing out of the account chooser is neither a
 * success nor a failure worth a red sentence — it is a normal "no, thanks"
 * that the UI must swallow silently. [AppError] is a closed hierarchy owned
 * by the core module, so a distinct outcome type is the only way to keep
 * cancellation separate from a real error.
 */
sealed interface GoogleSignInResult {
    /** An id token was minted (and, via [GoogleAuth.signInAndLink], linked). */
    data class Success(val idToken: String) : GoogleSignInResult

    /** The account chooser was dismissed. Not an error — show nothing. */
    data object Cancelled : GoogleSignInResult

    /** Something the user should know about: no configuration, no network. */
    data class Failed(val error: AppError) : GoogleSignInResult
}

/**
 * Google sign-in via Credential Manager — used ONLY to mint the id token
 * that [AuthRepository.upgradeToGoogle] links onto the anonymous session.
 *
 * Deliberately not the deprecated `GoogleSignIn` client API: Credential
 * Manager is the supported surface, it handles passkeys and the system
 * account sheet, and it does not need a per-app Google Sign-In client id
 * beyond the web client Firebase already gives us.
 *
 * Every entry point degrades: with no Firebase project configured (no
 * google-services.json) this reports "unavailable" and the UI hides the
 * button, so guest mode — the actual product — never depends on Google.
 */
object GoogleAuth {

    private const val TAG = "GoogleAuth"

    /** Name the google-services plugin GENERATES; see [webClientId]. */
    private const val WEB_CLIENT_ID_NAME = "default_web_client_id"

    /**
     * How long to wait before the single credential retry.
     *
     * Short on purpose: long enough for the provider call that just missed
     * to have settled, short enough that the learner does not experience
     * the retry as a hang. See [requestGoogleIdToken].
     */
    private const val CREDENTIAL_RETRY_DELAY_MS = 750L

    /**
     * Whether sign-in can work on THIS build at all.
     *
     * The web client id comes from `google-services.json`, which is
     * per-developer and gitignored, so the resource may simply not exist in
     * a given checkout. A button that cannot work is worse than no button,
     * so callers hide the whole affordance when this is false.
     */
    fun isAvailable(context: Context): Boolean = runCatching {
        FirebaseGate.isConfigured && webClientId(context) != null
    }.getOrDefault(false)

    /**
     * The OAuth web client id Firebase expects as `serverClientId`.
     *
     * Read by NAME at runtime rather than referenced as
     * `R.string.default_web_client_id`: that constant only exists when the
     * google-services plugin ran, so a compile-time reference would break
     * the build for every checkout without a google-services.json. A name
     * lookup returns 0 instead, and 0 becomes "not configured".
     */
    private fun webClientId(context: Context): String? {
        val app = context.applicationContext
        val resId = app.resources
            .getIdentifier(WEB_CLIENT_ID_NAME, "string", app.packageName)
        if (resId == 0) return null
        return runCatching { app.getString(resId) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    /**
     * Ask Google for an id token.
     *
     * [context] should be an Activity so the credential UI opens inside this
     * task; `filterByAuthorizedAccounts(false)` + `autoSelectEnabled(false)`
     * force the full account chooser, because silently reusing a previously
     * authorized account would sign the user into a DIFFERENT Google account
     * than the one they think they picked — and the link below is permanent.
     */
    suspend fun requestGoogleIdToken(context: Context): GoogleSignInResult {
        if (!FirebaseGate.isConfigured) {
            return GoogleSignInResult.Failed(AppError.Unavailable("Google sign-in needs Firebase"))
        }
        val clientId = webClientId(context) ?: return GoogleSignInResult.Failed(
            AppError.Unavailable("Google sign-in not configured (no $WEB_CLIENT_ID_NAME)")
        )

        return try {
            val option = GetGoogleIdOption.Builder()
                .setServerClientId(clientId)
                .setFilterByAuthorizedAccounts(false)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()

            // ONE retry, and only for the "nothing offered" case.
            //
            // Play Services intermittently answers TYPE_NO_CREDENTIAL even
            // with four Google accounts on the device and a healthy network
            // — observed twice on a physical device ~10 minutes apart, with
            // successful calls in between. It is a transient miss on the
            // provider side and nothing in this process can prevent it, so
            // the cheapest correct response is to ask once more rather than
            // surface "Couldn't sign in" for a tap that was valid.
            //
            // Cancellation is rethrown rather than retried: it is the
            // learner closing the sheet, and asking again would open a
            // second sheet they did not ask for. Anything else is a real
            // configuration problem that a second attempt cannot fix.
            val credential = try {
                CredentialManager.create(context).getCredential(context, request).credential
            } catch (e: GetCredentialCancellationException) {
                throw e
            } catch (e: GetCredentialException) {
                Logger.w(TAG, "no credential on first try (${e.message}) — retrying once")
                delay(CREDENTIAL_RETRY_DELAY_MS)
                CredentialManager.create(context).getCredential(context, request).credential
            }

            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                if (token.isBlank()) {
                    GoogleSignInResult.Failed(AppError.Unknown("Google returned an empty id token"))
                } else {
                    GoogleSignInResult.Success(token)
                }
            } else {
                GoogleSignInResult.Failed(AppError.Unknown("Unexpected credential type: ${credential.type}"))
            }
        } catch (e: CancellationException) {
            // Coroutine cancellation is the caller going away, not a Google
            // outcome — rethrow so structured concurrency still works.
            throw e
        } catch (e: GetCredentialCancellationException) {
            Logger.i(TAG, "account chooser dismissed")
            GoogleSignInResult.Cancelled
        } catch (e: GetCredentialException) {
            Logger.w(TAG, "sign-in failed: ${e.message}")
            GoogleSignInResult.Failed(AppError.Unavailable("Google sign-in failed: ${e.message}", e))
        } catch (e: Exception) {
            Logger.w(TAG, "sign-in failed: ${e.message}")
            GoogleSignInResult.Failed(AppError.Unknown("Google sign-in failed: ${e.message}", e))
        }
    }

    /**
     * Mint a token and LINK it onto the current session — the whole
     * sign-in path in one call.
     *
     * Linking (never replacing) is the point: local progress is keyed to
     * the anonymous uid, so a sign-in that swapped identities would orphan
     * everything the user had already done. A tour-screen caller has no
     * ViewModel yet, so the orchestration lives here and both call sites
     * (tour and Profile) take the exact same route.
     */
    suspend fun signInAndLink(context: Context, auth: AuthRepository): GoogleSignInResult {
        val token = when (val r = requestGoogleIdToken(context)) {
            is GoogleSignInResult.Success -> r.idToken
            is GoogleSignInResult.Cancelled -> return GoogleSignInResult.Cancelled
            is GoogleSignInResult.Failed -> return r
        }
        return when (val linked = auth.upgradeToGoogle(token)) {
            is AppResult.Success -> GoogleSignInResult.Success(token)
            is AppResult.Failure -> GoogleSignInResult.Failed(linked.error)
        }
    }
}
