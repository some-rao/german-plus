package com.germanflow.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.germanflow.app.ui.tokens.DarkIOSColors
import com.germanflow.app.ui.tokens.IOSColors
import com.germanflow.app.ui.tokens.IOSSpacing
import com.germanflow.app.ui.tokens.IOSTypography
import com.germanflow.app.ui.tokens.LightIOSColors
import com.germanflow.app.ui.tokens.LocalIOSColors
import com.germanflow.app.ui.tokens.LocalIOSSpacing
import com.germanflow.app.ui.tokens.LocalIOSTypography

/**
 * The GermanFlow theme: DESIGN.md tokens exposed via CompositionLocals,
 * with a minimal Material3 scheme underneath for framework components.
 *
 * Read tokens via [IOS] helpers (or the Locals directly) — never via
 * MaterialTheme.colorScheme for brand styling.
 */
object IOS {
    val colors: IOSColors
        @Composable get() = LocalIOSColors.current
    val spacing: IOSSpacing
        @Composable get() = LocalIOSSpacing.current
    val typography: IOSTypography
        @Composable get() = LocalIOSTypography.current
}

@Composable
fun GermanFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkIOSColors else LightIOSColors

    // Minimal Material3 bridge — only for framework widgets that read
    // MaterialTheme directly (tooltips, etc.). Brand UI uses IOS tokens.
    val materialScheme = if (darkTheme) {
        darkColorScheme(
            background = colors.canvas,
            onBackground = colors.textPrimary,
            surface = colors.cardGrouped,
            onSurface = colors.textPrimary,
            primary = colors.accentBlue,
            onPrimary = colors.onAccent,
            error = colors.accentDestructive
        )
    } else {
        lightColorScheme(
            background = colors.canvas,
            onBackground = colors.textPrimary,
            surface = colors.cardGrouped,
            onSurface = colors.textPrimary,
            primary = colors.accentBlue,
            onPrimary = colors.onAccent,
            error = colors.accentDestructive
        )
    }

    CompositionLocalProvider(
        LocalIOSColors provides colors,
        LocalIOSTypography provides IOSTypography(),
        LocalIOSSpacing provides IOSSpacing()
    ) {
        SystemBarIcons(dark = darkTheme)
        MaterialTheme(colorScheme = materialScheme, content = content)
    }
}

/**
 * DESIGN.md §2.3 — status/nav bar icon contrast follows the IN-APP theme,
 * not the system setting (an OLED-black app on a light system theme must
 * still show white bar icons).
 */
@Composable
private fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !dark
        }
    }
}
