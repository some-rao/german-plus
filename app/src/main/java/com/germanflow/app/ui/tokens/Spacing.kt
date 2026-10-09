package com.germanflow.app.ui.tokens

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * DESIGN.md §4 — 8-point spatial rhythm with 4dp micro-adjustments.
 * Generous white space is an intentional design element, not leftover room.
 */
data class IOSSpacing(
    // Scale
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val gutter: Dp = 20.dp,   // screen outer margin (Apple standard)
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val xxl: Dp = 48.dp,
    val hero: Dp = 64.dp,

    // Corner radii
    val radiusXs: Dp = 8.dp,
    val radiusSm: Dp = 12.dp,
    val radiusMd: Dp = 16.dp,
    val radiusLg: Dp = 20.dp,
    val radiusXl: Dp = 24.dp,
    val radiusCard: Dp = 28.dp,  // floating glass cards (24-36px ultra-round)
    val pill: Dp = 999.dp,

    // Interaction (DESIGN.md §8 — Apple HIG)
    val minTouchTarget: Dp = 44.dp,
    val buttonHeight: Dp = 52.dp,
    val searchBarHeight: Dp = 44.dp,

    // Borders — hairlines, never 1dp solid lines (DESIGN.md §1 commandment 7)
    val hairline: Dp = 0.5.dp,
    val borderThin: Dp = 1.dp
)

val DefaultIOSSpacing = IOSSpacing()

val LocalIOSSpacing = staticCompositionLocalOf { DefaultIOSSpacing }
