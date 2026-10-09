package com.germanflow.app.ui.tokens

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * DESIGN.md §2 — Color tokens.
 *
 * One monolithic neutral canvas (pure white / OLED pitch black) + a single
 * semantic accent set. No tonal palettes, no Material "primary/secondary"
 * clutter — accents are chosen per meaning, not per hierarchy.
 */
data class IOSColors(
    // Canvas & surfaces
    val canvas: Color,
    val cardGrouped: Color,
    val cardElevated: Color,
    val hairline: Color,
    val fillTertiary: Color,

    // Text
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,

    // Semantic accents (single meaning per color)
    val accentPrimary: Color,      // success, streak, active roadmap
    val accentBlue: Color,         // primary actions, links, focus
    val accentIndigo: Color,       // grammar / conceptual badges
    val accentAmber: Color,        // milestones, streak warnings
    val accentDestructive: Color,  // errors, deletion

    // On-accent content color
    val onAccent: Color,

    val isDark: Boolean
)

/** Light mode — pure white canvas (DESIGN.md §2.1). */
val LightIOSColors = IOSColors(
    canvas = Color(0xFFFFFFFF),
    cardGrouped = Color(0xFFF2F2F7),
    cardElevated = Color(0xFFFFFFFF),
    hairline = Color.Black.copy(alpha = 0.06f),
    fillTertiary = Color.Black.copy(alpha = 0.05f),
    textPrimary = Color(0xFF000000),
    textSecondary = Color(0xFF3C3C43).copy(alpha = 0.60f),
    textTertiary = Color(0xFF3C3C43).copy(alpha = 0.30f),
    accentPrimary = Color(0xFF007A5A),
    accentBlue = Color(0xFF007AFF),
    accentIndigo = Color(0xFF5856D6),
    accentAmber = Color(0xFFFF9500),
    accentDestructive = Color(0xFFFF3B30),
    onAccent = Color.White,
    isDark = false
)

/** Dark mode — OLED pitch-black canvas (DESIGN.md §2.1). */
val DarkIOSColors = IOSColors(
    canvas = Color(0xFF000000),
    cardGrouped = Color(0xFF1C1C1E),
    cardElevated = Color(0xFF2C2C2E),
    hairline = Color.White.copy(alpha = 0.10f),
    fillTertiary = Color.White.copy(alpha = 0.08f),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFEBEBF5).copy(alpha = 0.60f),
    textTertiary = Color(0xFFEBEBF5).copy(alpha = 0.30f),
    accentPrimary = Color(0xFF30D158),
    accentBlue = Color(0xFF0A84FF),
    accentIndigo = Color(0xFF5E5CE6),
    accentAmber = Color(0xFFFF9F0A),
    accentDestructive = Color(0xFFFF453A),
    onAccent = Color.White,
    isDark = true
)

/** Access the active color set from any composable. */
val LocalIOSColors = staticCompositionLocalOf { LightIOSColors }
