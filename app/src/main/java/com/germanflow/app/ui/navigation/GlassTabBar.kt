package com.germanflow.app.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.germanflow.app.ui.components.iosPressScale
import com.germanflow.app.ui.components.rememberTick
import com.germanflow.app.ui.glass.glassContentColor
import com.germanflow.app.ui.glass.lightweightGlass
import com.germanflow.app.ui.glass.liquidGlass
import com.germanflow.app.ui.i18n.AppStrings
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS

/**
 * Floating bottom navigation — DESIGN.md §5 glass shell.
 *
 * Every item is a circular icon button floating on one liquid-glass capsule
 * detached from the screen edges. The selected item alone expands into a
 * wider capsule showing icon + label, so selection reads at a glance while
 * the inactive items stay quiet. The width morph is the interaction: the
 * old capsule fades its label and springs back to a circle while the new
 * one springs open in the same frame.
 */

/** Capsule for the bar, circle-at-rest / capsule-when-expanded for items. */
private val PillShape = RoundedCornerShape(percent = 50)

private val BarElevation: Dp = 12.dp
private val BarGutter: Dp = 16.dp
private val BarBottomInset: Dp = 8.dp
private val BarContentPadding: Dp = 6.dp

/**
 * Tint opacity of the bar's own glass. Higher than the nested-control
 * default (0.40) because the bar sits over live scrolling content: at
 * 0.40 the page's copy bled straight through the capsule in both themes.
 */
private val BarGlassAlpha: Float = 0.66f

/** Resting-item fill, as a shade of the content color. */
private fun chipAlpha(isDark: Boolean): Float = if (isDark) 0.10f else 0.07f

/** Resting icon/label opacity on the bar's surface. */
private fun restingAlpha(isDark: Boolean): Float = if (isDark) 0.72f else 0.62f

private val TabHeight: Dp = 52.dp
private val TabHorizontalPadding: Dp = 14.dp
private val TabSpacing: Dp = 4.dp
private val IconSize: Dp = 24.dp
private val LabelGap: Dp = 8.dp

/** Slightly bouncy so the morph feels alive without overshooting the text. */
private val WidthSpring = spring<IntSize>(
    dampingRatio = 0.85f,
    stiffness = Spring.StiffnessMediumLow
)

private val IconSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessMediumLow
)

private val Tab.icon: ImageVector
    get() = when (this) {
        Tab.HOME -> Icons.Rounded.Home
        Tab.LEARN -> Icons.AutoMirrored.Rounded.MenuBook
        Tab.VOCAB -> Icons.Rounded.Style
        Tab.EXAM -> Icons.Rounded.Quiz
        Tab.PROFILE -> Icons.Rounded.Person
    }

/**
 * Visible label, read from the string table so the bar's chrome language
 * is data-driven like the rest of the app (the enum is not composable, so
 * it cannot read [LocalStrings] itself — this is where Tab → s.nav.* lives).
 */
private fun Tab.label(s: AppStrings): String = when (this) {
    Tab.HOME -> s.nav.home
    Tab.LEARN -> s.nav.learn
    Tab.VOCAB -> s.nav.vocab
    Tab.EXAM -> s.nav.exam
    Tab.PROFILE -> s.nav.profile
}

/**
 * @param selectedTab the tab derived from the current route (see
 * `Routes.tabFor`) — null means "no tab route", a state that only occurs
 * when the bar itself is not composed (pushed detail routes hide it).
 * @param glass true when the liquid-glass chrome is active (API 31+, glass on,
 * reduce-blur off) — selects glass surfaces over the solid fallback palette.
 */
@Composable
fun GlassTabBar(
    selectedTab: Tab?,
    onTabSelected: (Tab) -> Unit,
    glass: Boolean,
    modifier: Modifier = Modifier
) {
    val tick = rememberTick()
    val strings = LocalStrings.current
    val contentColor = if (glass) glassContentColor() else IOS.colors.textPrimary

    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = BarGutter)
            .padding(bottom = BarBottomInset)
            // One elevation for both paths, laid down *outside* the clip so
            // the capsule casts a real drop shadow — drawBackdrop's own
            // shadow is clipped to the shape and never escapes it, so the
            // glass bar previously floated with no depth at all.
            .shadow(BarElevation, PillShape)
            .then(
                if (glass) Modifier
                else Modifier.background(IOS.colors.cardElevated, PillShape)
            )
            .clip(PillShape)
            .then(
                if (glass) Modifier.liquidGlass(PillShape, surfaceAlpha = BarGlassAlpha)
                else Modifier.border(1.dp, IOS.colors.hairline, PillShape)
            )
            .padding(BarContentPadding),
        horizontalArrangement = Arrangement.spacedBy(TabSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Tab.entries.forEach { tab ->
            GlassTabItem(
                tab = tab,
                label = tab.label(strings),
                selected = tab == selectedTab,
                contentColor = contentColor,
                onClick = {
                    if (tab != selectedTab) tick()
                    onTabSelected(tab)
                }
            )
        }
    }
}

@Composable
private fun GlassTabItem(
    tab: Tab,
    label: String,
    selected: Boolean,
    contentColor: Color,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isDark = IOS.colors.isDark
    val tint = if (selected) contentColor else contentColor.copy(alpha = restingAlpha(isDark))
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.06f else 1f,
        animationSpec = IconSpring,
        label = "glassTabIconScale"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LabelGap),
        modifier = Modifier
            .height(TabHeight)
            // Rest width (14+24+14) equals [TabHeight], so an unselected item
            // is a perfect circle; the label pushes it into a capsule.
            .clip(PillShape)
            .then(
                if (selected) {
                    Modifier.lightweightGlass(PillShape, fallbackColor = IOS.colors.fillTertiary)
                } else {
                    Modifier.background(
                        contentColor.copy(alpha = chipAlpha(isDark)),
                        PillShape
                    )
                }
            )
            .iosPressScale(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .animateContentSize(WidthSpring)
            .padding(horizontal = TabHorizontalPadding)
    ) {
        Icon(
            imageVector = tab.icon,
            // The visible label is already announced when selected.
            contentDescription = if (selected) null else label,
            tint = tint,
            modifier = Modifier
                .size(IconSize)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
        AnimatedVisibility(
            visible = selected,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(110))
        ) {
            Text(
                text = label,
                style = IOS.typography.tinyLabel,
                color = tint,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
