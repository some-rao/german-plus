package com.germanflow.app.ui.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.germanflow.app.ui.glass.backdrop.Backdrop
import com.germanflow.app.ui.glass.backdrop.backdrops.LayerBackdrop
import com.germanflow.app.ui.glass.backdrop.drawBackdrop
import com.germanflow.app.ui.glass.backdrop.effects.blur
import com.germanflow.app.ui.glass.backdrop.effects.colorControls
import com.germanflow.app.ui.glass.backdrop.effects.lens
import com.germanflow.app.ui.glass.backdrop.highlight.Highlight
import com.germanflow.app.ui.glass.backdrop.highlight.HighlightElement
import com.germanflow.app.ui.glass.backdrop.internal.ShapeProvider
import com.germanflow.app.ui.glass.backdrop.shadow.Shadow
import com.germanflow.app.ui.theme.IOS

/**
 * Liquid glass glue over the backdrop engine (ui/glass/backdrop).
 *
 * The engine itself is Kyant0/backdrop (Apache-2.0, vendored with
 * attribution in that package). This file is GermanFlow's integration
 * layer: composition locals, the API-31 gate, and the [liquidGlass]
 * modifier used by the floating shell chrome.
 */

/** Whether liquid glass chrome is enabled (P4: a real user setting). */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { true }

/** "Reduce dynamic blur" accessibility switch (P4: a real user setting). */
val LocalReduceDynamicBlur = staticCompositionLocalOf { false }

/** The app UI that glass surfaces sample from (recorded at the root). */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> {
    error("LocalAppBackdrop not provided — wrap the app in a layerBackdrop root")
}

/**
 * A **background-only** backdrop: the shell atmosphere and page background,
 * recorded *without any card or chrome content in it* (GermanFlowApp records
 * it from a sibling Box that contains nothing but the atmosphere).
 *
 * Why a second layer exists next to [LocalAppBackdrop]: a card lives *inside*
 * the [LocalAppBackdrop] layer, so sampling that layer from the card makes the
 * layer draw itself — libhwui's `prepareTreeImpl` recursed until the
 * RenderThread died (the SIGSEGV that used to kill the app seconds after
 * every launch, see GermanFlowApp). Sampling a layer that cannot contain the
 * card is structurally recursion-free, which is what makes card blur safe.
 *
 * Nullable on purpose — "no safe sample source here" must degrade to the
 * translucency-only card surface, never to `error()` (previews, tests,
 * non-glass shells).
 */
val LocalBackgroundBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Set by the tab bar surface so the travelling selection pill can
 * refract the bar's own glass rather than the raw page behind it.
 */
internal val LocalGlassExport = compositionLocalOf<LayerBackdrop?> { null }

/** Backdrop blur needs RenderEffect on RenderNode — Android 12 (API 31). */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

/** Apple-matched defaults, fixed rather than user-tunable. */
private const val VIBRANCY = 1f
private const val BLUR_RADIUS_DP = 8f
private const val LENS_HEIGHT = 0.5f
private const val LENS_AMOUNT = 0.5f
private const val LENS_MAX_DP = 48f
private const val SURFACE_OPACITY = 0.4f

/** Low-res recording fraction: the blur hides the upscale, 9x fewer pixels. */
private const val GLASS_RESOLUTION_SCALE = 0.33f

internal val GLASS_EDGE_WIDTH = 0.5.dp

/** True glass tint: slightly-off surface color, tinted toward the theme. */
private val LightGlassTint = Color(0xFFFAFAFA)
// Charcoal, not near-black: on the pure-black canvas #121212 had nothing to
// separate from, so the floating capsule dissolved into the page.
private val DarkGlassTint = Color(0xFF1C1F28)

/**
 * Canvas the glass reads against — the **in-app** theme, never the system
 * one (DESIGN.md §2.3): a forced-dark app under a light system must still
 * get dark glass, otherwise the bar renders light over a dark page.
 */
@Composable
private fun isLightCanvas(): Boolean = !IOS.colors.isDark

/**
 * Hairline sealing every glass edge. `White@0.10` is invisible over the
 * pearl canvas, so light glass gets a dark ink line instead — it is the
 * only thing defining a white bar on a white page. Dark keeps the white
 * rim, now slightly stronger to hold the darker tint.
 */
@Composable
internal fun glassEdgeColor(): Color =
    if (isLightCanvas()) Color.Black.copy(alpha = 0.08f)
    else Color.White.copy(alpha = 0.12f)

/**
 * Icon/label color on glass: pure black/white off the canvas luminance —
 * the only tint that holds against arbitrary content behind the glass.
 */
@Composable
fun glassContentColor(): Color = if (isLightCanvas()) Color.Black else Color.White

/** Selected-pill scrim color: the INVERSE of [glassContentColor]. */
@Composable
fun glassIndicatorColor(): Color = if (isLightCanvas()) Color.White else Color.Black

/**
 * Visual-match glass for surfaces over a stable background: same tint,
 * highlight and hairline as [liquidGlass], but no backdrop capture —
 * cheap enough for nested controls.
 */
@Composable
fun Modifier.lightweightGlass(
    shape: CornerBasedShape,
    fallbackColor: Color,
): Modifier {
    val useGlass = LocalLiquidGlassEnabled.current && isGlassSupported() &&
        !LocalReduceDynamicBlur.current
    val glassTint = if (isLightCanvas()) LightGlassTint else DarkGlassTint
    val shapeProvider = ShapeProvider { shape }

    return clip(shape)
        .background(
            color = if (useGlass) glassTint.copy(alpha = SURFACE_OPACITY) else fallbackColor,
            shape = shape,
        )
        .then(
            if (useGlass) {
                HighlightElement(
                    shapeProvider = shapeProvider,
                    highlight = { Highlight.Default },
                )
            } else {
                Modifier
            }
        )
        .border(GLASS_EDGE_WIDTH, glassEdgeColor(), shape)
}

/**
 * Renders this surface as liquid glass sampling [LocalAppBackdrop]:
 * vibrancy boost, blur, lens refraction (API 33+), then a theme-adaptive
 * tint and the signature rim highlight + shadow.
 *
 * @param surfaceAlpha how opaque the tint lands. The default keeps nested
 * controls airy; large chrome (the floating bar) passes more so blurred
 * page content stops bleeding through the surface.
 *
 * Returns the receiver unchanged below API 31 or under reduce-dynamic-blur
 * (where the caller should have provided a solid fallback).
 */
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    surfaceAlpha: Float = SURFACE_OPACITY,
): Modifier {
    if (!isGlassSupported()) return this
    if (LocalReduceDynamicBlur.current) {
        return background(
            if (isLightCanvas()) LightGlassTint else DarkGlassTint,
            shape
        ).border(GLASS_EDGE_WIDTH, glassEdgeColor(), shape)
    }
    val backdrop = LocalAppBackdrop.current
    val exportedBackdrop = LocalGlassExport.current
    val density = LocalDensity.current
    val blurPx = with(density) { BLUR_RADIUS_DP.dp.toPx() } * GLASS_RESOLUTION_SCALE
    val lensHeightPx =
        with(density) { (LENS_HEIGHT * LENS_MAX_DP).dp.toPx() } * GLASS_RESOLUTION_SCALE
    val lensAmountPx =
        with(density) { (LENS_AMOUNT * LENS_MAX_DP).dp.toPx() } * GLASS_RESOLUTION_SCALE
    val surfaceTint = if (isLightCanvas()) LightGlassTint else DarkGlassTint

    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = 1f + 0.5f * VIBRANCY)
            blur(blurPx)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                lens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = true,
                    chromaticAberration = true,
                )
            }
        },
        highlight = { Highlight.Default },
        shadow = { Shadow.Default },
        onDrawSurface = {
            drawRect(color = surfaceTint.copy(alpha = surfaceAlpha), size = size)
        },
        exportedBackdrop = exportedBackdrop,
        backdropScale = GLASS_RESOLUTION_SCALE,
    )
}
