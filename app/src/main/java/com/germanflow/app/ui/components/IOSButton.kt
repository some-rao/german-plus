package com.germanflow.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.germanflow.app.ui.theme.IOS

enum class IOSButtonVariant { PRIMARY, SECONDARY, GHOST, PILL, DESTRUCTIVE }

/**
 * DESIGN.md §5.1 — the canonical action button.
 *
 * 52dp body (56dp pill variant), 0.96 press compression on a bouncy spring,
 * opacity attenuation while pressed, haptic tick on release.
 * No ripples, no drop shadows — pure tint + motion.
 */
@Composable
fun IOSButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: IOSButtonVariant = IOSButtonVariant.PRIMARY,
    enabled: Boolean = true,
    tint: Color? = null,
    height: Dp = IOS.spacing.buttonHeight,
    leadingIcon: @Composable (RowScope.() -> Unit)? = null
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val accent = tint ?: colors.accentBlue

    val (background: Color, content: Color) = when (variant) {
        IOSButtonVariant.PRIMARY, IOSButtonVariant.PILL -> accent to colors.onAccent
        IOSButtonVariant.SECONDARY -> accent.copy(alpha = 0.12f) to accent
        IOSButtonVariant.GHOST -> Color.Transparent to accent
        IOSButtonVariant.DESTRUCTIVE -> colors.accentDestructive to colors.onAccent
    }

    val shape = if (variant == IOSButtonVariant.PILL) {
        RoundedCornerShape(spacing.pill)
    } else {
        RoundedCornerShape(spacing.radiusMd)
    }

    val interactionSource = remember { MutableInteractionSource() }
    val tick = rememberTick()
    val pressed by interactionSource.collectIsPressedAsState()
    val effectiveAlpha = when {
        !enabled -> 0.40f
        pressed -> 0.85f
        else -> 1.0f
    }

    Row(
        modifier = modifier
            .height(height)
            .alpha(effectiveAlpha)
            .clip(shape)
            .background(background, shape)
            .then(
                if (variant == IOSButtonVariant.GHOST) {
                    Modifier.border(spacing.hairline, colors.hairline, shape)
                } else {
                    Modifier
                }
            )
            .iosPressScale(interactionSource, scaleDown = 0.96f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = { tick(); onClick() }
            )
            .padding(horizontal = spacing.lg),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(spacing.xs))
        }
        Text(
            text = text,
            style = IOS.typography.title,
            color = content,
            textAlign = TextAlign.Center
        )
    }
}
