package com.germanflow.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import com.germanflow.app.ui.theme.IOS

/**
 * DESIGN.md §5.2 — grouped card surface.
 *
 * No drop shadows: structure comes from the grouped-canvas contrast
 * (white card on grey group background in light, layered luminances in
 * dark) plus a 0.5dp hairline that catches subtle light.
 * Optional spring press for interactive cards.
 */
@Composable
fun IOSCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(IOS.spacing.radiusLg),
    interactive: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentPadding: Modifier = Modifier.padding(IOS.spacing.md),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    val interactionSource = if (interactive) {
        remember { MutableInteractionSource() }
    } else {
        null
    }
    val tick = rememberTick()

    var root = modifier
        .clip(shape)
        .background(colors.cardElevated, shape)
        .border(spacing.hairline, colors.hairline, shape)

    if (interactive && onClick != null && interactionSource != null) {
        root = root
            .iosPressScale(interactionSource, scaleDown = 0.98f)
            .clickable(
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
    Box(modifier = modifier.padding(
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
