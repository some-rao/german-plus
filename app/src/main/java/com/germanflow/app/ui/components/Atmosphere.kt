package com.germanflow.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import com.germanflow.app.ui.theme.IOS

/**
 * The app's full-screen atmospheric canvas.
 *
 * Replaces the old flat `colors.canvas` fill: glass over a flat white/black
 * page has nothing to distort, so the liquid-glass chrome read as plain
 * paint. This paints a pearl-white (light) / obsidian-navy (dark) gradient
 * with soft blue + lavender ambient glows and a diagonal depth layer —
 * light, colour and shape for the tab bar to refract and the floating cards
 * to sit above.
 *
 * Applied at the shell (fills the system-bar inset strips the NavHost's
 * safeDrawing padding leaves bare) AND by each screen root — the shell
 * layer sits *outside* the recorded backdrop, so only the screens' copy is
 * sampled by glass.
 *
 * One `drawBehind` pass: no composition, no extra layers, redrawn only on
 * theme change.
 */
@Composable
fun Modifier.pearlAtmosphere(): Modifier {
    val colors = IOS.colors
    val dark = colors.isDark
    val blue = colors.accentBlue
    val indigo = colors.accentIndigo

    // Gradient endpoints and glow strength per theme.
    val baseTop: Color
    val baseBottom: Color
    val glowA: Color      // top-right, blue
    val glowB: Color      // bottom-left, lavender/indigo
    val bloom: Color      // top-centre airy bloom (light only)
    if (dark) {
        baseTop = Color(0xFF0C0F1A)      // deep navy
        baseBottom = Color(0xFF05060B)   // obsidian
        glowA = blue.copy(alpha = 0.26f)
        glowB = indigo.copy(alpha = 0.24f)
        bloom = Color.Transparent
    } else {
        baseTop = Color(0xFFFDFDFF)      // pearl white
        baseBottom = Color(0xFFF1F3FC)   // faint blue-lavender settle
        glowA = blue.copy(alpha = 0.14f)
        glowB = indigo.copy(alpha = 0.13f)
        bloom = Color.White.copy(alpha = 0.65f)
    }

    fun fade(c: Color) = c.copy(alpha = 0f)

    return drawBehind {
        val w = size.width
        val h = size.height

        // 1. base pearl/obsidian gradient.
        drawRect(Brush.verticalGradient(listOf(baseTop, baseBottom)))

        // 2. diagonal depth layer — keeps the base from reading as one wash.
        drawRect(
            Brush.linearGradient(
                listOf(baseTop.copy(alpha = 0.45f), fade(baseBottom)),
                start = Offset.Zero,
                end = Offset(w, h)
            )
        )

        // 3. soft top-centre bloom (light) — airy pearlescence.
        if (!dark) {
            drawCircle(
                Brush.radialGradient(
                    listOf(bloom, fade(bloom)),
                    center = Offset(w * 0.5f, -h * 0.05f),
                    radius = w * 0.7f
                )
            )
        }

        // 4. blue ambient glow, top-right corner.
        drawCircle(
            Brush.radialGradient(
                listOf(glowA, fade(glowA)),
                center = Offset(w * 0.92f, h * 0.06f),
                radius = maxOf(w, h) * 0.75f
            )
        )

        // 5. lavender/indigo glow, bottom-left corner.
        drawCircle(
            Brush.radialGradient(
                listOf(glowB, fade(glowB)),
                center = Offset(w * 0.06f, h * 0.94f),
                radius = maxOf(w, h) * 0.7f
            )
        )
    }
}
