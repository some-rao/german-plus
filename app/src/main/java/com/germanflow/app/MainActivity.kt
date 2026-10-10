package com.germanflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.germanflow.app.data.settings.AppSettings
import com.germanflow.app.data.settings.ThemeMode
import com.germanflow.app.ui.glass.LocalReduceDynamicBlur
import com.germanflow.app.ui.i18n.ProvideStrings
import com.germanflow.app.ui.navigation.GermanFlowApp
import com.germanflow.app.ui.theme.GermanFlowTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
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
                        GermanFlowApp()
                    }
                }
            }
        }
    }
}
