package com.germanflow.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.germanflow.app.core.Analytics
import com.germanflow.app.core.Logger
import com.germanflow.app.data.auth.GoogleAuth
import com.germanflow.app.data.auth.GoogleSignInResult
import com.germanflow.app.data.settings.AppSettings
import com.germanflow.app.data.settings.ThemeMode
import com.germanflow.app.ui.components.AlertAction
import com.germanflow.app.ui.components.AlertRule
import com.germanflow.app.ui.components.IOSAlertDialog
import com.germanflow.app.ui.glass.LocalReduceDynamicBlur
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.i18n.ProvideStrings
import com.germanflow.app.ui.legal.ConsentScreen
import com.germanflow.app.ui.legal.LegalScreen
import com.germanflow.app.ui.navigation.GermanFlowApp
import com.germanflow.app.ui.onboarding.OnboardingScreen
import com.germanflow.app.ui.theme.GermanFlowTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // installSplashScreen must run before super.onCreate; its handle
        // also carries the keep-on-screen condition used for the gate.
        val splash = installSplashScreen()

        // First-run tour gate: null until the seen-flag has been read from
        // DataStore. The splash stays up while it is null, so a RETURNING
        // user never gets a frame of the tour during the disk read — the
        // collectAsState initial value inside setContent is a plain
        // AppSettings() whose onboardingSeen is always false, so that
        // placeholder must never decide the gate.
        val onboardingSeen = mutableStateOf<Boolean?>(null)
        splash.setKeepOnScreenCondition { onboardingSeen.value == null }

        // Analytics consent gate: NOT read from the collectAsState below for
        // the same reason onboardingSeen isn't — that flow starts from a
        // plain AppSettings() whose analyticsConsent is null, and null there
        // means "not asked yet". Letting the placeholder decide would flash
        // the prompt at a returning user who already answered. Both this and
        // the tour flag are written in ONE unsuspended block by the boot read
        // below, so neither can be seen half-resolved.
        val consentGate = mutableStateOf(ConsentGate.UNREAD)

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as GermanFlowApplication).container

        // One-shot notification pre-permission latch ("once per install",
        // not "once per DataStore"): kept in its OWN SharedPreferences file
        // rather than in SettingsRepository's DataStore so this wave's
        // change stays inside the files it owns — the prompt is an
        // Activity-level concern, it is not a user-facing setting (there is
        // nothing to re-toggle; Profile owns reminders from here on), and a
        // second store costs one tiny synchronous read instead of a schema
        // change in a file other workstreams may touch.
        //
        // Read SYNCHRONOUSLY, unlike the DataStore gates above: a
        // SharedPreferences read has no async "placeholder value" trap —
        // the first value IS the value, so there is nothing for the splash
        // to wait for and no gate enum to keep it from flashing.
        // Absent key = never asked. A read that cannot be trusted defaults
        // to TRUE (already asked): asking again forever is the worse
        // failure, because there is nothing to write the answer to either.
        val firstRunPrefs = getSharedPreferences(FIRST_RUN_PREFS, Context.MODE_PRIVATE)
        val notifAsked = runCatching {
            firstRunPrefs.getBoolean(KEY_NOTIF_ASKED, false)
        }.getOrDefault(true)

        setContent {
            val settings by container.settings.settings
                .collectAsState(initial = AppSettings())

            // Live auth state, for the tour's Google button (and the sync
            // page that carries it). This is the fix for the "it signed me
            // in but the button still says Continue with Google" bug: the
            // button used to be static and could not see the link land.
            // Collected HERE rather than inside OnboardingScreen because
            // the tour renders before any screen — and therefore any
            // ViewModel — exists, and threading a container into it just to
            // observe a flow would be a second reason for the screen to
            // know about DI. With no Firebase configured the flow emits
            // null and closes, so guest mode is unaffected.
            //
            // The flow itself is `remember`ed: `observeAuthState()` builds a
            // fresh cold flow per call, and collectAsState restarts
            // collection whenever its flow key changes identity — so an
            // un-remembered call would re-register the FirebaseAuth listener
            // on every recomposition for nothing.
            val authState = remember { container.auth.observeAuthState() }
            val authUser by authState.collectAsState(initial = container.auth.currentUser())

            // Analytics follows the persisted answer wherever it was given:
            // the first-run prompt below and Profile's privacy toggle write
            // the SAME DataStore key, so applying it here on every emission
            // is what makes a change take effect without a restart. Keyed on
            // the Boolean? so "not asked yet" (null) keeps it disabled. The
            // boot read further down applies the same flag once, earlier, so
            // a consenting user does not drop their first events while this
            // flow warms up.
            LaunchedEffect(settings.analyticsConsent) {
                Analytics.setEnabled(settings.analyticsConsent == true)
            }

            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.OLED -> true
            }

            GermanFlowTheme(darkTheme = darkTheme) {
                // User preference controls the glass engine's dynamic blur.
                CompositionLocalProvider(
                    LocalReduceDynamicBlur provides settings.reduceDynamicBlur
                ) {
                    // The app's chrome language lives in assets/i18n/en.json,
                    // decoded once (see ui/i18n/Strings.kt). Without this
                    // provider every screen silently falls back to the
                    // compiled-in Strings.en defaults, so the text looks
                    // correct but the JSON is never read — shipping another
                    // translation would do nothing.
                    ProvideStrings {
                        when (onboardingSeen.value) {
                            // Flag not read yet: resolve the gate exactly once.
                            // The keep-on-screen condition above holds the
                            // splash until this assignment lands, so neither
                            // tree ever composes on a guess. Consent is
                            // resolved in the SAME block — no suspension
                            // between the two writes — so the prompt gate can
                            // never be observed while still UNREAD either.
                            null -> LaunchedEffect(Unit) {
                                // Unreadable DataStore → null → treated as seen
                                // (never trap the user in a tour whose flag
                                // cannot be written either).
                                val boot = runCatching {
                                    container.settings.settings.first()
                                }.getOrNull()
                                onboardingSeen.value = boot?.onboardingSeen ?: true
                                consentGate.value = when {
                                    // Store unreadable → an answer could never
                                    // be persisted, so don't ask at all: skip
                                    // the prompt (it would return on every
                                    // launch) and leave analytics off.
                                    boot == null -> ConsentGate.DECIDED
                                    // Never asked → the one state that prompts.
                                    boot.analyticsConsent == null -> ConsentGate.NOT_ASKED
                                    else -> ConsentGate.DECIDED
                                }
                                // Apply the persisted answer now: this runs
                                // while the splash is still up, so a consenting
                                // user's very first events are not lost to the
                                // settings flow's first emission.
                                Analytics.setEnabled(boot?.analyticsConsent == true)
                            }
                            // First run — and upgrading users, who never had
                            // a tour. Skip and finish both land here.
                            false -> {
                                // Resolved once: the lookup reads a generated
                                // string resource, and recomposing the tour on
                                // every settings change would re-run it.
                                val googleAvailable = remember {
                                    GoogleAuth.isAvailable(container.appContext)
                                }
                                OnboardingScreen(
                                    googleAvailable = googleAvailable,
                                    // Only a GOOGLE-LINKED session counts.
                                    // An anonymous sign-in (backup and sync
                                    // do that silently) must not flip the
                                    // button: that learner still has no
                                    // account and should still be invited.
                                    // The flow — not a callback from the
                                    // sign-in below — is what makes a
                                    // dismissal/failure a non-event: the
                                    // state simply never changes, so the
                                    // button stays put.
                                    googleAccount = authUser
                                        ?.takeIf { it.isGoogleLinked },
                                    // Straight through the container, not a
                                    // ViewModel: the tour renders before any screen
                                    // (and therefore any screen ViewModel) exists,
                                    // and GoogleAuth.signInAndLink is the SAME path
                                    // ProfileViewModel takes — link, never replace.
                                    onSignInGoogle = {
                                        lifecycleScope.launch {
                                            val result = GoogleAuth.signInAndLink(
                                                this@MainActivity,
                                                container.auth
                                            )
                                            if (result is GoogleSignInResult.Failed) {
                                                // The tour has no error surface by
                                                // design; "Start learning" without
                                                // an account is always available.
                                                Logger.w("Main", "tour sign-in failed: ${result.error.message}")
                                            }
                                        }
                                    },
                                    onFinished = {
                                        // Dismiss first (skip must never wait on
                                        // disk), then persist the flag so the
                                        // tour can never appear twice.
                                        onboardingSeen.value = true
                                        lifecycleScope.launch {
                                            container.settings.setOnboardingSeen(true)
                                        }
                                    }
                                )
                            }
                            // Tour resolved — and consent too, since both are
                            // written in one block. Anything not explicitly
                            // waiting for an answer falls through to the app
                            // (an UNREAD gate can only be observed here if the
                            // boot read failed, and a gate that cannot be
                            // answered must never trap the user in it).
                            else -> if (consentGate.value == ConsentGate.NOT_ASKED) {
                                // First-run analytics consent — sequenced AFTER
                                // the tour, never with it: this branch is only
                                // reachable once onboardingSeen is true, so the
                                // two first-run screens cannot stack.
                                var readingPolicy by remember { mutableStateOf(false) }
                                if (readingPolicy) {
                                    // Same LegalScreen the shell pushes as
                                    // Routes.PRIVACY; swapped in locally because
                                    // there is no NavHost yet to push a route.
                                    LegalScreen(onBack = { readingPolicy = false })
                                } else {
                                    ConsentScreen(
                                        onContinue = { allowAnalytics ->
                                            // Effect first, persistence
                                            // underneath: the answer takes
                                            // hold THIS frame (nothing more is
                                            // logged) and survives restart.
                                            // The box's value at the moment
                                            // Continue was pressed is the whole
                                            // answer — checked shares, unchecked
                                            // does not.
                                            Analytics.setEnabled(allowAnalytics)
                                            lifecycleScope.launch {
                                                container.settings
                                                    .setAnalyticsConsent(allowAnalytics)
                                            }
                                            consentGate.value = ConsentGate.DECIDED
                                        },
                                        onOpenPrivacy = { readingPolicy = true }
                                    )
                                }
                            } else {
                                Box(Modifier.fillMaxSize()) {
                                    GermanFlowApp()

                                    // Notification pre-permission, sequenced
                                    // LAST and ONLY here: this branch composes
                                    // once the tour flag is true AND the consent
                                    // gate has left NOT_ASKED, so the sequence
                                    // is tour → consent → app → this compact
                                    // overlay — never a third full screen, and
                                    // never stacked on top of either first-run
                                    // prompt. `notifAsked` is the install-time
                                    // latch read in onCreate; the SDK check
                                    // keeps it off entirely below API 33, where
                                    // POST_NOTIFICATIONS does not exist and
                                    // there is nothing to ask for.
                                    if (!notifAsked && Build.VERSION.SDK_INT >= 33) {
                                        NotificationPrePermissionPrompt(
                                            onAsked = {
                                                // Latched the moment the
                                                // prompt is DECIDED on, not
                                                // when it is answered: a
                                                // process killed mid-dialog
                                                // must not come back and ask
                                                // again. "Allow", "Not now"
                                                // and a tap outside all count
                                                // as asked — so does a device
                                                // that already had the
                                                // permission granted.
                                                firstRunPrefs.edit()
                                                    .putBoolean(KEY_NOTIF_ASKED, true)
                                                    .apply()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        /**
         * FIRST-RUN-only latches that are deliberately NOT user settings —
         * there is nothing to re-toggle and nothing to export. Currently
         * just "have we ever asked about notifications". Kept out of the
         * settings DataStore so this file stays self-contained; see the
         * read in [onCreate] for why a synchronous read is safe here.
         */
        const val FIRST_RUN_PREFS = "first_run"

        /** Absent = never asked (defaults to false on read). */
        const val KEY_NOTIF_ASKED = "notification_permission_asked"
    }
}

/**
 * Where the analytics prompt stands, from the single boot read
 * ([ConsentGate.NOT_ASKED] is the only state that prompts).
 *
 * Three states because two of them are otherwise indistinguishable: an
 * enum keeps "the read has not landed yet" separate from "it landed and
 * nobody has answered", which a nullable flag cannot do — and that
 * distinction is the whole reason a returning user doesn't get the prompt
 * flashed at them for one frame.
 */
private enum class ConsentGate {
    /** Boot read has not landed — decide nothing (the splash is still up). */
    UNREAD,

    /** Landed with no answer on disk — show the first-run prompt. */
    NOT_ASKED,

    /** Landed with an answer, or an unreadable store — never prompt. */
    DECIDED
}

/**
 * Pre-permission for [android.Manifest.permission.POST_NOTIFICATIONS] — the
 * compact "would you like a daily nudge?" that comes AFTER the tour and the
 * consent prompt, never as a third full screen.
 *
 * Why the lead-in exists at all: on API 33+ the OS dialog appears the first
 * time the reminder feature is armed, and an unexplained system dialog with
 * no context is the single most commonly refused prompt there is — a refusal
 * then costs the reminder feature silently, because the OS remembers it.
 * [com.germanflow.app.ui.screens.ProfileScreen]'s reminder toggle re-asks
 * later with that context if the answer was no; this one asks exactly once
 * per install and then never mentions it again.
 *
 * Dismissible three ways — "Not now", a tap on the scrim, or simply walking
 * away from it — and NONE of them is an error state: a learner who says no
 * here is not blocked from anything, and the flag written above means this
 * install never asks over this prompt again.
 *
 * @param onAsked fired the moment the prompt is about to be shown (or the
 * moment it is found to be unnecessary), so the caller can latch the
 * once-per-install flag.
 */
@Composable
private fun NotificationPrePermissionPrompt(onAsked: () -> Unit) {
    val context = LocalContext.current
    val s = LocalStrings.current
    var visible by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or refused — Profile's reminder toggle owns whatever comes next */ }

    LaunchedEffect(Unit) {
        // Latch first: whatever the learner answers, this install has now
        // been asked — so a process killed mid-dialog cannot come back and
        // ask again. The caller's condition reads a SNAPSHOT of the flag
        // from onCreate, so this node idles (rather than unmounts) until
        // the next Activity; `visible` is what actually ends the dialog.
        // If notifications are ALREADY allowed (an upgrading user whose
        // Profile toggle asked first) the dialog would only be theatre, so
        // it is skipped entirely.
        onAsked()
        val alreadyGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!alreadyGranted) visible = true
    }

    if (visible) {
        // The app's own alert kit, over the shell — an overlay, not a route:
        // the tour → consent → app sequence gains no fourth screen, and the
        // shell underneath keeps running (and stays reachable the moment
        // the scrim is tapped).
        IOSAlertDialog(
            onDismiss = { visible = false },
            title = s.reminder.permTitle,
            message = s.reminder.permBody
        ) {
            AlertAction(
                label = s.reminder.permAllow,
                emphasised = true,
                onClick = {
                    visible = false
                    // API-gated at the call site AND here: launching a
                    // RequestPermission for a permission the platform
                    // does not declare is a crash on old devices, and two
                    // cheap checks are worth one crash.
                    if (Build.VERSION.SDK_INT >= 33) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
            AlertRule()
            AlertAction(
                label = s.reminder.permLater,
                onClick = { visible = false }
            )
        }
    }
}
