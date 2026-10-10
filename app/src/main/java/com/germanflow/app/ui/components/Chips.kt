package com.germanflow.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.germanflow.app.ui.theme.IOS

/**
 * DESIGN.md — the chip primitive.
 *
 * A tag/meta pill in the app's visual language (same recipe as `PillChip`),
 * but optionally tappable: taps get the canonical iOS press scale + haptic
 * tick. A chip without `onClick` renders as a static pill.
 *
 * Chips measure to their intrinsic width — never give them `weight()`.
 * To lay out several chips on a narrow screen use [FlowRowChipGroup],
 * which wraps instead of squeezing or clipping.
 */
@Composable
fun AppChip(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    onClick: (() -> Unit)? = null
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val color = tint ?: colors.accentBlue
    val shape = RoundedCornerShape(spacing.pill)
    val tick = rememberTick()
    val interactionSource = remember { MutableInteractionSource() }

    val surface = modifier
        .clip(shape)
        .background(color.copy(alpha = 0.12f), shape)
        .let { base ->
            if (onClick == null) base
            else base
                .iosPressScale(interactionSource, scaleDown = 0.96f)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null
                ) { tick(); onClick() }
        }
        .padding(horizontal = spacing.sm, vertical = spacing.xxs)

    Box(modifier = surface) {
        Text(
            text = text,
            style = IOS.typography.caption,
            color = color,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * A wrapping row of [AppChip]s.
 *
 * Chips previously sat in plain `Row`s, which gave each chip an equal share
 * of the width: on a narrow screen a chip collapsed to one character and the
 * trailing chips were clipped off the edge. [FlowRow] measures each chip at
 * its intrinsic width and flows the overflow onto the next line, so nothing
 * is ever squeezed or cut off.
 *
 * @param labels chip texts, in display order.
 * @param tint shared accent; every chip uses it when non-null.
 * @param onClick when non-null, chips become tappable and report their label.
 */
// FlowRow graduated to stable in foundation 1.8+; the OptIn keeps this
// file compiling if the pinned foundation resolves to an older API.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowRowChipGroup(
    labels: List<String>,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    onClick: ((String) -> Unit)? = null
) {
    val spacing = IOS.spacing

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        labels.forEach { label ->
            AppChip(
                text = label,
                tint = tint,
                onClick = onClick?.let { click -> { click(label) } }
            )
        }
    }
}
