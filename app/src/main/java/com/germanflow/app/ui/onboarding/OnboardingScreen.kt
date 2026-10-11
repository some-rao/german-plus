package com.germanflow.app.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS
import java.util.Locale

/** One tour page: large glyph + title + short body, optionally mapped to a shell tab. */
private data class TourPage(
    val glyph: ImageVector,
    val title: String,
    val body: String,
    /**
     * The glyph the glass tab bar draws for the tab this page refers to,
     * plus the tab's label from the string table. Both null on the welcome
     * page, which maps to no tab. See GlassTabBar's `Tab.icon` — those
     * vectors are reused verbatim here so the tour's icons and the bar's
     * icons are literally the same glyph.
     */
    val tabIcon: ImageVector? = null,
    val tabLabel: String? = null
)

/**
 * First-run tour — the one screen a brand-new user sees before anything else.
 *
 * A [HorizontalPager]: welcome, one page per learning tab (Learn, Vocab,
 * Exam), and — ONLY when Google sign-in is configured on this build — an
 * optional sync page. Every tab page reuses the exact glyph the tab bar
 * draws for that tab, so the copy maps onto the shell the user is about to
 * see; that mapping is the entire point of the screen. Skip stays visible
 * top-right on every page and dismisses immediately; the CTA lives on the
 * LAST page rather than adding a page that is only a button. Both exits
 * call [onFinished], and the caller (MainActivity) persists the seen-flag
 * on either path, so the tour can never appear twice.
 *
 * The sync page is genuinely optional: a tour promising cross-device sync
 * the app cannot perform is worse than one that omits it, so when
 * [googleAvailable] is false the pager falls back to exactly the original
 * four pages and [onSignInGoogle] is never reachable.
 *
 * Renders OUTSIDE the nav shell (see MainActivity), so unlike tab screens
 * it does not inherit the shell's safe-drawing padding — it applies its own.
 * The pearl atmosphere still runs edge-to-edge behind the system bars,
 * exactly like the shell does.
 *
 * @param googleAvailable whether a Google sign-in can work on this build.
 * @param onSignInGoogle links the fresh session to Google from the sync page.
 */
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    googleAvailable: Boolean = false,
    onSignInGoogle: () -> Unit = {}
) {
    val spacing = IOS.spacing
    val s = LocalStrings.current

    // Four pages, not eight: get the learner to their first real action,
    // don't catalogue every feature. The sync page joins only when the app
    // can actually deliver it.
    val pages = buildList {
        add(
            TourPage(
                glyph = Icons.Rounded.Flag,
                title = s.onboarding.welcomeTitle,
                body = s.onboarding.welcomeBody
            )
        )
        add(
            TourPage(
                glyph = Icons.AutoMirrored.Rounded.MenuBook,
                title = s.onboarding.learnTitle,
                body = s.onboarding.learnBody,
                tabIcon = Icons.AutoMirrored.Rounded.MenuBook,
                tabLabel = s.nav.learn
            )
        )
        add(
            TourPage(
                glyph = Icons.Rounded.Style,
                title = s.onboarding.vocabTitle,
                body = s.onboarding.vocabBody,
                tabIcon = Icons.Rounded.Style,
                tabLabel = s.nav.vocab
            )
        )
        add(
            TourPage(
                glyph = Icons.Rounded.Quiz,
                title = s.onboarding.examTitle,
                body = s.onboarding.examBody,
                tabIcon = Icons.Rounded.Quiz,
                tabLabel = s.nav.exam
            )
        )
        if (googleAvailable) {
            add(
                TourPage(
                    glyph = Icons.Rounded.CloudSync,
                    title = s.onboarding.syncTitle,
                    body = s.onboarding.syncBody
                )
            )
        }
    }

    val pagerState = rememberPagerState { pages.size }
    val currentPage = pagerState.currentPage
    val isLastPage = currentPage == pages.lastIndex
    // The sync page carries two stacked actions (sign in, or start learning
    // without it). The reserved height depends on the page COUNT — never on
    // which page is showing — so the dots still never jump mid-swipe.
    val ctaHeight =
        if (googleAvailable) spacing.buttonHeight * 2 + spacing.xs else spacing.buttonHeight

    Box(
        modifier = modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // Skip — one tap away from ANY page, never buried behind a swipe.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.gutter, vertical = spacing.xs),
                horizontalArrangement = Arrangement.End
            ) {
                IOSButton(
                    text = s.onboarding.skip,
                    onClick = onFinished,
                    variant = IOSButtonVariant.GHOST,
                    height = spacing.minTouchTarget
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                TourPageContent(page = pages[page])
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.gutter),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PagerDots(
                    current = currentPage,
                    count = pages.size,
                    progressLabel = String.format(
                        Locale.getDefault(),
                        s.onboarding.progress,
                        currentPage + 1,
                        pages.size
                    )
                )
                Spacer(Modifier.height(spacing.lg))
                // CTA slot is reserved on EVERY page so the dots never jump
                // when the last page arrives; only the last page fills it.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ctaHeight),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLastPage && googleAvailable) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Same copy as Profile's account row — one phrase
                            // for "Continue with Google" across the app, rather
                            // than a second string key that could drift.
                            IOSButton(
                                text = s.onboarding.continueWithGoogle,
                                onClick = onSignInGoogle,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(spacing.xs))
                            // Signing in stays OPTIONAL: "Start learning"
                            // finishes the tour with no account at all.
                            IOSButton(
                                text = s.onboarding.start,
                                onClick = onFinished,
                                variant = IOSButtonVariant.SECONDARY,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else if (isLastPage) {
                        IOSButton(
                            text = s.onboarding.start,
                            onClick = onFinished,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
            }
        }
    }
}

/** Glyph disc + optional tab chip + title + body — one centered column. */
@Composable
private fun TourPageContent(
    page: TourPage,
    modifier: Modifier = Modifier
) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Large glyph on a tinted squircle — the BadgeTile disc at tour scale.
        Box(
            modifier = Modifier
                .size(spacing.hero)
                .clip(RoundedCornerShape(spacing.radiusXl))
                .background(colors.accentBlue.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = page.glyph,
                contentDescription = null,
                tint = colors.accentBlue,
                modifier = Modifier.size(spacing.xl)
            )
        }

        val tabIcon = page.tabIcon
        val tabLabel = page.tabLabel
        if (tabIcon != null && tabLabel != null) {
            Spacer(Modifier.height(spacing.xl))
            // Chip reuses the tab bar's glyph: "this page = that tab".
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accentBlue.copy(alpha = 0.12f))
                    .padding(horizontal = spacing.sm, vertical = spacing.xxs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = tabIcon,
                    contentDescription = null,
                    tint = colors.accentBlue,
                    modifier = Modifier.size(spacing.sm)
                )
                Spacer(Modifier.width(spacing.xxs))
                Text(
                    text = tabLabel,
                    style = IOS.typography.caption,
                    color = colors.accentBlue,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.height(spacing.lg))
        Text(
            text = page.title,
            style = IOS.typography.displayMedium,
            color = colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = page.body,
            style = IOS.typography.body,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * iOS-style page control: neutral dots, the active one stretched wide.
 *
 * Written here rather than reusing [com.germanflow.app.ui.screens.SegmentedProgress]
 * because that widget lives in a file owned by another workstream (and
 * reads as steps, not pages) — and because this row also carries the
 * screen's progress semantics: it is otherwise decoration, so the
 * "2 of 4" label is announced from here.
 */
@Composable
private fun PagerDots(
    current: Int,
    count: Int,
    progressLabel: String,
    modifier: Modifier = Modifier
) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Row(
        modifier = modifier.semantics { contentDescription = progressLabel },
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { i ->
            val active = i == current
            val dotColor by animateColorAsState(
                targetValue = if (active) colors.textSecondary else colors.textTertiary,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "dotColor$i"
            )
            val dotWidth by animateDpAsState(
                targetValue = if (active) spacing.lg else spacing.xs,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "dotWidth$i"
            )
            Box(
                modifier = Modifier
                    .height(spacing.xs)
                    .width(dotWidth)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}
