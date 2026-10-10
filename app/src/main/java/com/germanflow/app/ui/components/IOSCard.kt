package com.germanflow.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.germanflow.app.ui.glass.LocalBackgroundBackdrop
import com.germanflow.app.ui.glass.LocalLiquidGlassEnabled
import com.germanflow.app.ui.glass.LocalReduceDynamicBlur
import com.germanflow.app.ui.glass.backdrop.drawBackdrop
import com.germanflow.app.ui.glass.backdrop.effects.blur
import com.germanflow.app.ui.glass.isGlassSupported
import com.germanflow.app.ui.theme.IOS

/** inset (dp) → stroke width (dp) → alpha scale: rim light falling inward. */
private val CardRimLayers = listOf(
    Triple(0f, 2f, 1.00f),
    Triple(1.5f, 3f, 0.55f),
    Triple(4f, 4f, 0.26f),
    Triple(7f, 5f, 0.10f)
)

/**
 * DESIGN.md §5.2 — grouped card surface: a translucent panel whose only
 * decoration is light hugging its own border.
 *
 * Earlier versions painted coloured circles *inside* every card (blue
 * top-right, indigo bottom-left, later a centred wash), so each card
 * carried its own background instead of sharing the page's. The surface
 * is now:
 *
 * Layer stack (outer → inner):
 *  1. large indigo-tinted ambient shadow — the card floats;
 *  2. tight dark contact shadow — lift, not a Material drop;
 *  3. frosted glass: a blurred snapshot of the BACKGROUND-ONLY backdrop
 *     layer ([LocalBackgroundBackdrop]), clipped to the card shape — the
 *     real ~50%-resolution backdrop blur that lets the pearl/obsidian
 *     atmosphere genuinely read through;
 *  4. translucent base at low alpha — the old fill, thinned because the
 *     blur now carries the "same material as the app" job;
 *  5. the only light source: a very soft radial rim along the inside of
 *     the border — four concentric strokes whose alpha falls off inward —
 *     brightest where light lands (top) and dissolving into the base;
 *  6. low-contrast 1dp gradient edge sealing the silhouette.
 *
 * Why the blur samples a *second* layer (crash history): earlier blur was
 * removed because a card that sampled [LocalAppBackdrop] — the layer the
 * card itself is recorded into — made the layer draw itself, and libhwui's
 * prepareTreeImpl recursed until the RenderThread died of a stack overflow
 * (the SIGSEGV that was killing the app a couple of seconds after every
 * launch; see GermanFlowApp). [LocalBackgroundBackdrop] records only the
 * shell atmosphere from a sibling Box with no card content in it, so a
 * card drawing it can never re-enter its own layer — the recursion is
 * structurally impossible, not merely unlikely.
 *
 * Everything degrades safely: below API 31, under "reduce dynamic blur",
 * with glass disabled, or when the shell has not provided the background
 * layer (previews/tests), the frosted step is skipped and the card keeps
 * the old translucency-only look at the old fill alphas.
 *
 * Optional spring press for interactive cards.
 */

/** Backdrop capture/resample fraction for the frosted step — half-res. */
private const val CARD_BACKDROP_SCALE = 0.5f

/** Frosted-glass blur radius at full resolution. */
private val CardBlurRadius = 24.dp

@Composable
fun Modifier.floatingGlassCard(shape: Shape): Modifier {
    val colors = IOS.colors

    // Frosted glass only when every gate the shell's recording also checks
    // is open, AND the background-only layer exists to sample. Anything else
    // (API < 31, reduce-blur, glass off, no layer) falls back to plain
    // translucency — never to a crash.
    val frosted = LocalLiquidGlassEnabled.current &&
        isGlassSupported() &&
        !LocalReduceDynamicBlur.current &&
        LocalBackgroundBackdrop.current != null
    val backgroundBackdrop = if (frosted) {
        LocalBackgroundBackdrop.current
    } else {
        null
    }

    val surfaceTop: Color
    val surfaceBottom: Color
    val rimTop: Color        // soft radial light, top of the border
    val rimBottom: Color     // …fading out toward the bottom
    val edgeTop: Color
    val edgeBottom: Color
    val ambientShadow: Color
    val contactShadow: Color
    if (colors.isDark) {
        // Obsidian glass — thin enough that the page reads through it.
        // With the frosted backdrop underneath the fill can drop further,
        // so more of the blurred atmosphere carries the surface.
        surfaceTop = Color(0xFF171B29).copy(alpha = if (frosted) 0.44f else 0.66f)
        surfaceBottom = Color(0xFF0A0D16).copy(alpha = if (frosted) 0.28f else 0.44f)
        rimTop = Color.White.copy(alpha = 0.26f)
        rimBottom = Color.White.copy(alpha = 0.07f)
        edgeTop = Color.White.copy(alpha = 0.18f)
        edgeBottom = colors.accentIndigo.copy(alpha = 0.20f)
        ambientShadow = colors.accentIndigo.copy(alpha = 0.45f)
        contactShadow = Color.Black.copy(alpha = 0.70f)
    } else {
        // Pearl glass — white on near-white, so translucency + the rim
        // light carry the separation instead of an opaque fill.
        surfaceTop = Color.White.copy(alpha = if (frosted) 0.42f else 0.74f)
        surfaceBottom = Color(0xFFEAF0FF).copy(alpha = if (frosted) 0.26f else 0.46f)
        rimTop = Color.White.copy(alpha = 0.90f)
        rimBottom = Color.White.copy(alpha = 0.30f)
        edgeTop = Color.White.copy(alpha = 0.88f)
        edgeBottom = colors.accentBlue.copy(alpha = 0.18f)
        ambientShadow = Color(0xFF2E4BD8).copy(alpha = 0.30f)
        contactShadow = Color(0xFF1C2650).copy(alpha = 0.32f)
    }

    // Blur is a pixel effect: pre-multiply by the record scale, same
    // convention as liquidGlass (the upscale is masked by the blur).
    val blurPx = if (frosted) {
        with(LocalDensity.current) { CardBlurRadius.toPx() } * CARD_BACKDROP_SCALE
    } else {
        0f
    }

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
        // Layer 3: frosted backdrop — blurred background-only layer clipped
        // to the card shape. The clip goes OUTSIDE drawBackdrop (same
        // convention as GlassTabBar's .clip(PillShape).liquidGlass): the
        // engine clips its *content* to the shape itself, but the recorded
        // backdrop it blits is only clipped by an outer clip — inner would
        // paint the frost as a sharp rectangle over the squircle corners.
        // No highlight/shadow of the engine's own: this card draws its own
        // rim (5) and its shadows already live outside the clip (1–2).
        .clip(shape)
        .then(
            if (backgroundBackdrop != null) {
                Modifier.drawBackdrop(
                    backdrop = backgroundBackdrop,
                    shape = { shape },
                    effects = { blur(blurPx) },
                    highlight = null,
                    shadow = null,
                    backdropScale = CARD_BACKDROP_SCALE
                )
            } else {
                Modifier
            }
        )
        .drawBehind {
            // 4. Translucent base — no colour of its own, the page shows
            //    through, so the card is the same material as the app.
            drawRect(
                Brush.verticalGradient(listOf(surfaceTop, surfaceBottom))
            )

            // 5. The card's only light: a very soft radial rim hugging the
            //    inside of the border, dissolving into the base. Four
            //    concentric strokes faked as one gradient falloff.
            val rounded = shape.createOutline(size, layoutDirection, this)
                as? Outline.Rounded
            if (rounded != null) {
                val corner = rounded.roundRect.topLeftCornerRadius
                CardRimLayers.forEach { (insetDp, strokeDp, scale) ->
                    val inset = insetDp.dp.toPx()
                    val w = size.width - inset * 2f
                    val h = size.height - inset * 2f
                    if (w <= 0f || h <= 0f) return@forEach
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(
                                rimTop.copy(alpha = rimTop.alpha * scale),
                                rimBottom.copy(alpha = rimBottom.alpha * scale)
                            )
                        ),
                        topLeft = Offset(inset, inset),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(
                            x = (corner.x - inset).coerceAtLeast(0f),
                            y = (corner.y - inset).coerceAtLeast(0f)
                        ),
                        style = Stroke(width = strokeDp.dp.toPx())
                    )
                }
            }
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
    contentPadding: Modifier = Modifier.padding(IOS.spacing.gutter),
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
 * Optional leading glyph in the same secondary tone keeps the label muted
 * while still signalling what the group contains.
 */
@Composable
fun IOSSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Row(
        modifier = modifier.padding(
            horizontal = IOS.spacing.gutter,
            vertical = IOS.spacing.xs
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(IOS.spacing.xxs)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = IOS.colors.textSecondary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = text.uppercase(),
            style = IOS.typography.tinyLabel,
            color = IOS.colors.textSecondary
        )
    }
}
