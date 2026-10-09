package com.germanflow.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.germanflow.app.ui.theme.IOS

/**
 * DESIGN.md §5.2 — grouped card surface, reworked as a floating illuminated
 * glass object.
 *
 * Layer stack (outer → inner):
 *  1. large blue/indigo-tinted ambient shadow — the card floats;
 *  2. tight dark contact shadow — lift, not a Material drop;
 *  3. clip to the ultra-rounded [IOSSpacing.radiusCard] squircle;
 *  4. semi-transparent cinematic gradient so the pearl atmosphere glows
 *     through the surface (depth via translucency, no thick borders);
 *  5. corner blooms — blue top-right, indigo bottom-left — plus an internal
 *     top-edge highlight: atmospheric light, never neon;
 *  6. low-contrast 1dp gradient edge: bright at the top where light hits,
 *     cooling to a faint accent at the bottom.
 *
 * No real backdrop blur here on purpose: cards live *inside* the recorded
 * backdrop layer, and sampling that layer from within it is exactly the
 * self-draw recursion that SIGSEGV'd the app (see GermanFlowApp). The
 * atmosphere behind the cards is soft glows, so translucency alone reads
 * as frosted — blur would be visually identical at zero cost.
 *
 * Optional spring press for interactive cards.
 */
@Composable
fun Modifier.floatingGlassCard(shape: Shape): Modifier {
    val colors = IOS.colors

    val surfaceTop: Color
    val surfaceBottom: Color
    val bloomBlue: Color
    val bloomIndigo: Color
    val topHighlight: Color
    val edgeTop: Color
    val edgeBottom: Color
    val ambientShadow: Color
    val contactShadow: Color
    if (colors.isDark) {
        // Charcoal/obsidian glass, blue-indigo bloom.
        surfaceTop = Color(0xFF171B29).copy(alpha = 0.86f)
        surfaceBottom = Color(0xFF0A0D16).copy(alpha = 0.66f)
        bloomBlue = colors.accentBlue.copy(alpha = 0.22f)
        bloomIndigo = colors.accentIndigo.copy(alpha = 0.20f)
        topHighlight = Color.White.copy(alpha = 0.10f)
        edgeTop = Color.White.copy(alpha = 0.20f)
        edgeBottom = colors.accentIndigo.copy(alpha = 0.26f)
        ambientShadow = colors.accentIndigo.copy(alpha = 0.50f)
        contactShadow = Color.Black.copy(alpha = 0.70f)
    } else {
        // Frosted white glass, pearlescent highlights, blue-tinted shadow.
        surfaceTop = Color.White.copy(alpha = 0.80f)
        surfaceBottom = Color(0xFFEAF0FF).copy(alpha = 0.55f)
        bloomBlue = colors.accentBlue.copy(alpha = 0.10f)
        bloomIndigo = colors.accentIndigo.copy(alpha = 0.09f)
        topHighlight = Color.White.copy(alpha = 0.55f)
        edgeTop = Color.White.copy(alpha = 0.90f)
        edgeBottom = colors.accentBlue.copy(alpha = 0.22f)
        ambientShadow = Color(0xFF2E4BD8).copy(alpha = 0.30f)
        contactShadow = Color(0xFF1C2650).copy(alpha = 0.32f)
    }

    fun fade(c: Color) = c.copy(alpha = 0f)

    return this
        // Layer 1: large diffuse ambient — the float.
        .shadow(
            elevation = 22.dp,
            shape = shape,
            clip = false,
            ambientColor = ambientShadow,
            spotColor = ambientShadow
        )
        // Layer 2: tight contact — the lift.
        .shadow(
            elevation = 4.dp,
            shape = shape,
            clip = false,
            ambientColor = contactShadow,
            spotColor = contactShadow
        )
        .clip(shape)
        .drawBehind {
            // Cinematic base gradient.
            drawRect(
                Brush.verticalGradient(listOf(surfaceTop, surfaceBottom))
            )
            // Blue bloom, top-right corner.
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(bloomBlue, fade(bloomBlue)),
                    center = Offset(size.width * 0.95f, -size.height * 0.10f),
                    radius = size.width * 0.80f
                )
            )
            // Indigo bloom, bottom-left corner.
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(bloomIndigo, fade(bloomIndigo)),
                    center = Offset(size.width * 0.05f, size.height * 1.10f),
                    radius = size.width * 0.75f
                )
            )
            // Internal light diffusion down from the top edge.
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(topHighlight, fade(topHighlight))
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, size.height * 0.42f)
            )
        }
        // Low-contrast edge light.
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(listOf(edgeTop, edgeBottom)),
            shape = shape
        )
}

/**
 * Grouped card: floating glass surface + optional spring press.
 * API unchanged — screens compose content only.
 */
@Composable
fun IOSCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(IOS.spacing.radiusCard),
    interactive: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentPadding: Modifier = Modifier.padding(IOS.spacing.md),
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = if (interactive) {
        remember { MutableInteractionSource() }
    } else {
        null
    }
    val tick = rememberTick()

    var root: Modifier = modifier
    if (interactive && onClick != null && interactionSource != null) {
        // Scale outermost so the shadows squash with the card.
        root = root.iosPressScale(interactionSource, scaleDown = 0.98f)
    }
    root = root.floatingGlassCard(shape)
    if (interactive && onClick != null && interactionSource != null) {
        root = root.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = { tick(); onClick() }
        )
    }

    Column(modifier = root.then(contentPadding), content = content)
}

/**
 * Section heading above a grouped card — 12sp uppercase-ish editorial
 * label in secondary text, generous gap below (DESIGN.md §5.5 grouping).
 */
@Composable
fun IOSSectionHeader(
    text: String,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.layout.Box(modifier = modifier.padding(
        horizontal = IOS.spacing.gutter,
        vertical = IOS.spacing.xs
    )) {
        androidx.compose.material3.Text(
            text = text.uppercase(),
            style = IOS.typography.tinyLabel,
            color = IOS.colors.textSecondary
        )
    }
}
