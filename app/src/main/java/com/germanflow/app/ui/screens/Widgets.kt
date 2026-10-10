package com.germanflow.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.germanflow.app.data.progress.Badge
import com.germanflow.app.data.progress.BadgeIcon
import com.germanflow.app.ui.components.iosPressScale
import com.germanflow.app.ui.components.rememberTick
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS

/** Bottom inset so tab-screen content clears the floating tab bar. */
val TabBarInset = 108.dp

/**
 * A single pulsing skeleton placeholder block — the iOS-style loading
 * shimmer, built from the design system's own fill color so it reads as
 * part of the page rather than a spinner dropped on top of it.
 *
 * `pulse` is an animation *strength*, so it is multiplied into the fill
 * token's own alpha: `Color.copy` REPLACES the alpha channel, and a bare
 * `.copy(alpha = pulse.value)` turned a 5%-black fill into a 35–85%
 * opaque slab whenever a screen loaded.
 */
@Composable
fun SkeletonBlock(
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(IOS.spacing.sm)
) {
    val pulse = rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonPulse"
    )
    val fill = IOS.colors.fillTertiary
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(shape)
            .background(fill.copy(alpha = fill.alpha * pulse.value))
    )
}

/** Top bar for pushed detail screens (section runner, exam session). */
@Composable
fun DetailTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {}
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
    val tick = rememberTick()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(spacing.minTouchTarget + spacing.xs)
            .padding(horizontal = spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(spacing.minTouchTarget)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { tick(); onBack() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = s.common.back,
                tint = colors.accentBlue,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = title,
            style = IOS.typography.headline,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = spacing.xs)
        )
        trailing()
    }
}

/** Segmented step progress — one thin bar per step, filled up to current. */
@Composable
fun SegmentedProgress(
    current: Int,
    total: Int,
    modifier: Modifier = Modifier
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.xxs)
    ) {
        repeat(total) { i ->
            val fill by animateColorAsState(
                targetValue = if (i <= current) colors.accentBlue else colors.fillTertiary,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "seg$i"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(fill)
            )
        }
    }
}

/** Circular goal ring with center content (Home daily goal). */
@Composable
fun GoalRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 92.dp,
    strokeWidth: Dp = 9.dp,
    content: @Composable () -> Unit = {}
) {
    val colors = IOS.colors
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2
            val diameter = size.toPx() - stroke
            val topLeft = Offset(inset, inset)
            drawCircle(
                color = colors.fillTertiary,
                radius = diameter / 2,
                center = Offset(size.toPx() / 2, size.toPx() / 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
            )
            if (progress > 0f) {
                drawArc(
                    color = colors.accentPrimary,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = androidx.compose.ui.geometry.Size(diameter, diameter),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

/** Small metric tile (streak, minutes, reviews…) inside a card row. */
@Composable
fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    icon: ImageVector? = null
) {
    val colors = IOS.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(IOS.spacing.xxs)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint ?: colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = value,
            style = IOS.typography.title,
            color = tint ?: colors.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = label,
            style = IOS.typography.footnote,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/** Achievement tile — colored icon disc + title, dimmed when locked. */
@Composable
fun BadgeTile(
    badge: Badge,
    modifier: Modifier = Modifier
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val tint = when (badge.icon) {
        BadgeIcon.FLAME -> colors.accentAmber
        BadgeIcon.TROPHY -> colors.accentIndigo
        BadgeIcon.BOOK -> colors.accentBlue
        else -> colors.accentPrimary
    }
    Column(
        modifier = modifier.width(68.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.xxs)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                // 18dp → 24dp: matches the softened squircle family (cards 28dp).
                .clip(RoundedCornerShape(spacing.radiusXl))
                .background(tint.copy(alpha = if (badge.unlocked) 0.16f else 0.07f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = badgeIconVector(badge.icon),
                contentDescription = null,
                tint = if (badge.unlocked) tint else colors.textTertiary,
                modifier = Modifier
                    .size(26.dp)
                    .alpha(if (badge.unlocked) 1f else 0.55f)
            )
        }
        Text(
            text = badge.title,
            style = IOS.typography.caption,
            color = if (badge.unlocked) colors.textPrimary else colors.textTertiary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/** Material vector for a badge — theme-tinted, unlike a colour emoji glyph. */
private fun badgeIconVector(icon: BadgeIcon): ImageVector = when (icon) {
    BadgeIcon.FLAME -> Icons.Rounded.LocalFireDepartment
    BadgeIcon.BOOK -> Icons.AutoMirrored.Rounded.MenuBook
    BadgeIcon.TROPHY -> Icons.Rounded.EmojiEvents
    BadgeIcon.STAR -> Icons.Rounded.Star
    BadgeIcon.CHECK -> Icons.Rounded.CheckCircle
}

enum class OptionState { IDLE, SELECTED, CORRECT, WRONG, DIMMED }

/** Answer option row for practice + exam questions. */
@Composable
fun OptionCard(
    text: String,
    state: OptionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val tick = rememberTick()

    val (border: Color, background: Color, content: Color) = when (state) {
        OptionState.IDLE -> Triple(colors.hairline, colors.cardElevated, colors.textPrimary)
        OptionState.SELECTED -> Triple(colors.accentBlue, colors.accentBlue.copy(alpha = 0.10f), colors.accentBlue)
        OptionState.CORRECT -> Triple(colors.accentPrimary, colors.accentPrimary.copy(alpha = 0.12f), colors.accentPrimary)
        OptionState.WRONG -> Triple(colors.accentDestructive, colors.accentDestructive.copy(alpha = 0.12f), colors.accentDestructive)
        OptionState.DIMMED -> Triple(colors.hairline, colors.cardElevated, colors.textTertiary)
    }

    val shape = RoundedCornerShape(spacing.radiusMd)
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background, shape)
            .border(spacing.hairline, border, shape)
            .iosPressScale(interactionSource, scaleDown = 0.98f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = state == OptionState.IDLE || state == OptionState.SELECTED
            ) { tick(); onClick() }
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (index != null) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(colors.fillTertiary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ('A' + index).toString(),
                    style = IOS.typography.footnote,
                    color = colors.textSecondary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.width(spacing.sm))
        }
        Text(
            text = text,
            style = IOS.typography.body,
            color = content,
            modifier = Modifier.weight(1f)
        )
        when (state) {
            OptionState.CORRECT -> Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = colors.accentPrimary,
                modifier = Modifier.size(18.dp)
            )
            OptionState.WRONG -> Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = colors.accentDestructive,
                modifier = Modifier.size(18.dp)
            )
            else -> Unit
        }
    }
}

/**
 * Sentence builder: a fixed prefix + answer row + tappable word pool.
 * Used by the Grammar module and the Writing module (word-pool chips,
 * no typing — P3 schema).
 *
 * Both chip rows are [FlowRow]s rather than [Row]s: a Row stretches every
 * chip toward an equal share of one line, so on a narrow phone "lernen"
 * collapsed to "ler / nen" and the trailing chips were clipped off the
 * right edge — words the learner had already tapped became invisible and
 * untappable. [FlowRow] measures each chip at its intrinsic width and
 * flows the overflow onto extra lines instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SentenceBuilder(
    solution: List<String>,
    wordPool: List<String>,
    modifier: Modifier = Modifier,
    prefix: String = "",
    onSolved: () -> Unit = {}
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
    var built by remember { mutableStateOf(listOf<Int>()) }
    val solved = built.indices.map { wordPool[built[it]] } == solution
    val tick = rememberTick()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        // Answer row
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(spacing.radiusSm))
                .background(colors.fillMid, RoundedCornerShape(spacing.radiusSm))
                .padding(spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (prefix.isNotBlank()) {
                Text(
                    text = prefix,
                    style = IOS.typography.body,
                    color = colors.textSecondary
                )
            }
            if (built.isEmpty() && prefix.isBlank()) {
                Text(
                    text = s.block.tapWords,
                    style = IOS.typography.body,
                    color = colors.textTertiary
                )
            }
            built.forEach { poolIndex ->
                val word = wordPool[poolIndex]
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(spacing.radiusXs))
                        .background(colors.cardElevated, RoundedCornerShape(spacing.radiusXs))
                        .border(spacing.hairline, colors.hairline, RoundedCornerShape(spacing.radiusXs))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { built = built - poolIndex }
                        .padding(horizontal = spacing.xs, vertical = spacing.xxs)
                ) {
                    Text(text = word, style = IOS.typography.body, color = colors.textPrimary)
                }
            }
            if (solved) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = s.block.solved,
                    tint = colors.accentPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Word pool
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            wordPool.forEachIndexed { i, word ->
                if (i in built) return@forEachIndexed
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(spacing.radiusSm))
                        .background(colors.cardElevated, RoundedCornerShape(spacing.radiusSm))
                        .border(spacing.borderThin, colors.accentBlue.copy(alpha = 0.35f), RoundedCornerShape(spacing.radiusSm))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            tick()
                            built = built + i
                            if (built.indices.map { wordPool[built[it]] } == solution) onSolved()
                        }
                        .padding(horizontal = spacing.sm, vertical = spacing.xs)
                ) {
                    Text(
                        text = word,
                        style = IOS.typography.body,
                        color = colors.accentBlue,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

/** Small pill chip (tags, meta, counters). */
@Composable
fun PillChip(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color? = null
) {
    val colors = IOS.colors
    val color = tint ?: colors.accentBlue
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(IOS.spacing.pill))
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(IOS.spacing.pill))
            .padding(horizontal = IOS.spacing.sm, vertical = IOS.spacing.xxs)
    ) {
        Text(
            text = text,
            style = IOS.typography.caption,
            color = color,
            fontWeight = FontWeight.Medium
        )
    }
}

/** Gray grouped-canvas background for full screens. */
@Composable
fun ScreenBackground(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .pearlAtmosphere()
    )
}
