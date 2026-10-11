package com.germanflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.germanflow.app.core.Analytics
import com.germanflow.app.core.Logger
import com.germanflow.app.data.auth.GoogleAuth
import com.germanflow.app.data.auth.GoogleSignInResult
import com.germanflow.app.data.settings.AppSettings
import com.germanflow.app.data.settings.ThemeMode
import com.germanflow.app.ui.glass.LocalReduceDynamicBlur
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
        setContent {
            val settings by container.settings.settings
                .collectAsState(initial = AppSettings())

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
                                        onAccept = {
                                            // Effect first, persistence
                                            // underneath: the answer takes
                                            // hold THIS frame (nothing more is
                                            // logged) and survives restart.
                                            Analytics.setEnabled(true)
                                            lifecycleScope.launch {
                                                container.settings.setAnalyticsConsent(true)
                                            }
                                            consentGate.value = ConsentGate.DECIDED
                                        },
                                        onDecline = {
                                            Analytics.setEnabled(false)
                                            lifecycleScope.launch {
                                                container.settings.setAnalyticsConsent(false)
                                            }
                                            consentGate.value = ConsentGate.DECIDED
                                        },
                                        onOpenPrivacy = { readingPolicy = true }
                                    )
                                }
                            } else {
                                GermanFlowApp()
                            }
                        }
                    }
                }
            }
        }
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
