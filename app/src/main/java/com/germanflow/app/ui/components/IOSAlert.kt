package com.germanflow.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.germanflow.app.ui.theme.IOS

/**
 * iOS system-alert kit (UIAlertController geometry): a 270dp card with
 * 14dp corners over a 28% scrim, stacked full-width actions separated by
 * hairlines. Every BitChord dialog family is built on exactly these
 * primitives — one kit, consistent alerts everywhere.
 */
object IOSAlertKit {
    val Width = 270.dp
    val Corner = 14.dp
    val ActionHeight = 44.dp
    val ScrimColor = Color.Black.copy(alpha = 0.28f)
}

/** 0.5dp hairline between alert rows (1dp reads too heavy at this scale). */
@Composable
fun AlertRule(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(IOS.colors.hairline)
    )
}

/**
 * A stacked alert action: full-width, 44dp, press-wash on touch.
 * `emphasised` = bold primary; `destructive` = red text (still on the
 * same plate — iOS never fills a destructive button in an alert).
 */
@Composable
fun AlertAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasised: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true
) {
    val colors = IOS.colors
    val tick = rememberTick()

    var pressed by remember { mutableStateOf(false) }
    val washAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.08f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "alertActionWash"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(IOSAlertKit.ActionHeight)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(0.dp))
            .background(
                if (destructive) colors.accentDestructive.copy(alpha = washAlpha)
                else colors.accentBlue.copy(alpha = washAlpha)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = {
                    tick()
                    pressed = true
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = IOS.typography.body.copy(
                fontWeight = if (emphasised) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = when {
                !enabled -> colors.textSecondary
                destructive -> colors.accentDestructive
                emphasised -> colors.accentBlue
                else -> colors.textPrimary
            },
            textAlign = TextAlign.Center
        )
    }
}

/**
 * The alert host: scrim + entering card (scale 1.1 → 1.0 like iOS
 * zooms alerts out of the tap point). Scrim tap dismisses; taps on the
 * card are swallowed so content never closes the alert accidentally.
 */
@Composable
fun IOSAlertDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    message: String? = null,
    actions: @Composable () -> Unit = {}
) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    val scale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "alertEnter"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(IOSAlertKit.ScrimColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = IOSAlertKit.Width)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(IOSAlertKit.Corner))
                .background(
                    if (colors.isDark) Color(0xFF2C2C2E).copy(alpha = 0.97f)
                    else Color.White.copy(alpha = 0.97f),
                    RoundedCornerShape(IOSAlertKit.Corner)
                )
                // Swallow taps — only the scrim dismisses.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = spacing.md,
                    vertical = spacing.md
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.xxs)
            ) {
                if (title != null) {
                    Text(
                        text = title,
                        style = IOS.typography.headline,
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center
                    )
                }
                if (message != null) {
                    Text(
                        text = message,
                        style = IOS.typography.subheadline,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
            AlertRule()
            actions()
        }
    }
}
