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
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.germanflow.app.core.Logger
import com.germanflow.app.data.auth.GoogleAuth
import com.germanflow.app.data.auth.GoogleSignInResult
import com.germanflow.app.data.settings.AppSettings
import com.germanflow.app.data.settings.ThemeMode
import com.germanflow.app.ui.glass.LocalReduceDynamicBlur
import com.germanflow.app.ui.i18n.ProvideStrings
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

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as GermanFlowApplication).container
        setContent {
            val settings by container.settings.settings
                .collectAsState(initial = AppSettings())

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
                            // tree ever composes on a guess.
                            null -> LaunchedEffect(Unit) {
                                onboardingSeen.value = runCatching {
                                    container.settings.settings.first()
                                    // Unreadable DataStore → treat as seen:
                                    // never trap the user in a tour whose
                                    // flag cannot be written either.
                                }.getOrNull()?.onboardingSeen ?: true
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
                            else -> GermanFlowApp()
                        }
                    }
                }
            }
        }
    }
}
