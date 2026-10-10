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

    // Container fills at explicit strengths. NEVER derive these with
    // `fillTertiary.copy(alpha = …)`: Color.copy REPLACES the alpha channel
    // instead of multiplying it, so `fillTertiary.copy(alpha = 0.6f)` on a
    // 5%-black fill rendered as 60% OPAQUE black — an unreadable dark slab
    // on the light theme. Pick the token whose literal alpha is already
    // correct in both themes and use it directly.
    val fillSubtle: Color,   // faint wells: empty match slots, quiet containers
    val fillMid: Color,      // exercise answer boxes, example boxes, word pools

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

/**
 * Light mode — pearl atmosphere + frosted glass cards (DESIGN.md §2.1).
 *
 * Text tokens are **opaque, not alpha-blended**. The alpha grays were tuned
 * for the old flat `#FFFFFF` canvas; every screen now sits on the tinted
 * pearl gradient (`pearlAtmosphere`) behind translucent glass cards, so a
 * 30% black composited over blue-lavender glass landed near **1.9:1** and
 * secondary/tertiary copy effectively disappeared. These are solid values
 * measured against the *lightest* surface each can rest on (card glass
 * ≈ #EEF1FA, canvas ≈ #FDFDFF):
 *
 *   primary   ≈ 19:1 (AAA)  · secondary ≈ 5.6:1 (AA body) · tertiary ≈ 3.4:1
 */
val LightIOSColors = IOSColors(
    canvas = Color(0xFFFFFFFF),
    cardGrouped = Color(0xFFF2F2F7),
    cardElevated = Color(0xFFFFFFFF),
    hairline = Color.Black.copy(alpha = 0.06f),
    fillTertiary = Color.Black.copy(alpha = 0.05f),
    fillSubtle = Color.Black.copy(alpha = 0.04f),
    fillMid = Color.Black.copy(alpha = 0.07f),
    textPrimary = Color(0xFF000000),
    textSecondary = Color(0xFF5B6070),
    textTertiary = Color(0xFF7C8195),
    accentPrimary = Color(0xFF007A5A),
    accentBlue = Color(0xFF007AFF),
    accentIndigo = Color(0xFF5856D6),
    // Burnt amber: #FF9500 is 2.1:1 on a white card — the streak number and
    // "reviews due" count were unreadable. Same hue family, AA on glass.
    accentAmber = Color(0xFFB25207),
    accentDestructive = Color(0xFFFF3B30),
    onAccent = Color.White,
    isDark = false
)

/**
 * Dark mode — obsidian atmosphere + charcoal glass cards (DESIGN.md §2.1).
 *
 * Same rule as light: opaque, surface-measured text. The 30% `#EBEBF5`
 * blend composited to ≈ 2.3:1 over the lit top edge of a glass card, so
 * captions, footers and locked-badge labels sank into the surface.
 *
 *   primary   18:1 (AAA) · secondary ≈ 6.0:1 (AA body) · tertiary ≈ 4.0:1
 */
val DarkIOSColors = IOSColors(
    canvas = Color(0xFF000000),
    cardGrouped = Color(0xFF1C1C1E),
    cardElevated = Color(0xFF2C2C2E),
    hairline = Color.White.copy(alpha = 0.10f),
    fillTertiary = Color.White.copy(alpha = 0.08f),
    fillSubtle = Color.White.copy(alpha = 0.06f),
    fillMid = Color.White.copy(alpha = 0.10f),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA7ACC2),
    textTertiary = Color(0xFF858B9E),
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
