package com.germanflow.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.germanflow.app.ui.theme.IOS

/**
 * DESIGN.md §5.5 — Apple Settings-style grouped list.
 *
 * Inset group (20dp gutters), rows with optional colored squircle icon,
 * label + trailing value/chevron, hairlines indented past the leading
 * icon. Nesting depth caps at 2 (cards never contain cards).
 */
@Composable
fun IOSGroupedList(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    content: @Composable () -> Unit
) {
    if (header != null) IOSSectionHeader(header, modifier)
    Column(
        modifier = modifier.padding(horizontal = IOS.spacing.gutter)
    ) {
        content()
    }
    if (footer != null) {
        Text(
            text = footer,
            style = IOS.typography.footnote,
            color = IOS.colors.textSecondary,
            modifier = Modifier.padding(
                horizontal = IOS.spacing.gutter,
                vertical = IOS.spacing.xs
            )
        )
    }
}

/**
 * The group surface itself — floating glass card (shared [floatingGlassCard]
 * surface), rows separated by inset hairlines. First/last row
 * corner-clipped automatically.
 */
@Composable
fun IOSGroupedSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(IOS.spacing.radiusCard)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .floatingGlassCard(shape)
    ) {
        content()
    }
}

/** A single preference row (DESIGN.md §5.5 anatomy). */
@Composable
fun IOSRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val tick = rememberTick()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = spacing.minTouchTarget)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { tick(); onClick() }
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = spacing.gutter),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    // Squircle softened 8dp → 12dp so its curvature reads as
                    // the same family as the 28dp cards (DESIGN.md §5.5).
                    .clip(RoundedCornerShape(spacing.radiusSm))
                    .background(
                        (iconTint ?: colors.accentBlue).copy(alpha = 0.15f),
                        RoundedCornerShape(spacing.radiusSm)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint ?: colors.accentBlue,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(spacing.sm))
        }

        Text(
            text = label,
            style = IOS.typography.body,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (value != null) {
            Text(
                text = value,
                style = IOS.typography.body,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (showChevron && onClick != null) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Hairline separator, inset past the leading icon (gutter 20 + icon 30 + gap 12). */
@Composable
fun IOSRowDivider(modifier: Modifier = Modifier, insetStart: Dp = IOS.spacing.gutter + 42.dp) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = insetStart)
            .height(0.5.dp)
            .background(IOS.colors.hairline)
    )
}
