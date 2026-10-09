package com.germanflow.app.ui.glass.f

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

/**
 * The chrome spring shared by the floating bars: one soft overshoot,
 * settles in ~a third of a second. Slightly under-damped on purpose —
 * this is what makes the selection pill feel like liquid rather than a
 * sliding rectangle.
 */
internal val GlassSpring = spring<Float>(
    dampingRatio = 0.72f,
    stiffness = 320f
)
