package com.germanflow.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.germanflow.app.data.auth.AuthUser
import com.germanflow.app.data.progress.WeekDayEntry
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSSectionHeader
import com.germanflow.app.ui.components.IOSSpringSpec
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.components.rememberTick
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS

/**
 * P6 Home — greeting + streak chip, daily goal ring, weekly activity
 * chart, current lesson, due reviews, plus the concept-book nudge that
 * only appears once something is saved. Every value comes from
 * Room/content JSON.
 *
 * Deliberately *no* stat-tile row and *no* achievement showcase: the
 * streak already has its own header chip and the goal ring tells the
 * "time studied" story, so repeating reviews/exams numbers here only
 * duplicated Profile and overflowed the row (the "exams" label broke
 * across two lines). Achievements are Profile's section — explicit
 * user request to keep Home to four blocks.
 */
@Composable
fun HomeScreen(
    onOpenSection: (String, String) -> Unit,
    onStartReviews: () -> Unit,
    onOpenConcepts: () -> Unit
) {
    val container = LocalAppContainer.current
    val vm = rememberVM { HomeViewModel(container) }
    val state by vm.state.collectAsState()
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current

    // Greeting personalisation — the ONLY thing Home needs auth for.
    //
    // Read straight from the container rather than from [HomeViewModel],
    // which is deliberately about learning progress and knows nothing about
    // identity: LocalAppContainer is already in scope here, and asking the
    // ViewModel to grow an auth dependency would couple it to a repository
    // its state flow has no other use for. [remember] keys the flow so the
    // FirebaseAuth listener is registered ONCE per container, not on every
    // recomposition (a fresh callbackFlow each pass would attach and detach
    // a listener every frame). The flow completes immediately with null on a
    // build with no Firebase config, so guest mode is unaffected.
    val authFlow = remember(container) { container.auth.observeAuthState() }
    val authUser: AuthUser? by authFlow.collectAsState(initial = null)

    // First frame — while the roadmap seeds and progress loads, the page
    // mirrors its own layout in pulsing blocks instead of flashing empty
    // cards at "0" before the real numbers arrive.
    if (state.loading) {
        HomeSkeleton()
        return
    }

    // Their own name when there is one — a Google-linked account is the only
    // place a name exists — and the plain greeting otherwise. Falls back
    // rather than printing "Good day, null": see [HomeStrings.greetingName].
    val greetingName = authUser
        ?.takeIf { it.isGoogleLinked }
        ?.displayName
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val greeting = greetingName?.let { s.home.greetingName.format(it) } ?: s.home.greeting

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere(),
        contentPadding = PaddingValues(
            top = spacing.lg,
            bottom = TabBarInset
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        // Header — greeting + streak
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.gutter),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greeting,
                        style = IOS.typography.displayMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    // German chapter names are learning *content* and stay
                    // German; only the no-chapter-yet fallback is chrome.
                    Text(
                        text = state.chapterTitle.ifBlank { s.home.subtitleFallback },
                        style = IOS.typography.subheadline,
                        color = colors.textSecondary
                    )
                }
                StreakChip(days = state.user.currentStreak)
            }
        }

        // Daily goal card
        item {
            Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                IOSCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.lg)
                    ) {
                        GoalRing(progress = state.goalProgress) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${state.minutesToday}",
                                    style = IOS.typography.title,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = s.home.minUnit,
                                    style = IOS.typography.caption,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = s.home.goalLabel,
                                style = IOS.typography.footnote,
                                color = colors.textSecondary
                            )
                            Text(
                                text = if (state.minutesToday >= state.goalMinutes) {
                                    s.home.goalMet
                                } else {
                                    s.home.goalMinutesToGo.format(state.goalMinutes - state.minutesToday)
                                },
                                style = IOS.typography.body,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            // Streak context as a FOOTNOTE, not a third headline:
                            // how far today's run is from the personal best, or
                            // that it already is the best. longestStreak == 0
                            // means no streak history yet — render nothing.
                            val streakNote = when {
                                state.user.longestStreak == 0 -> null
                                state.user.currentStreak in 1 until state.user.longestStreak ->
                                    s.home.streakFromBest.format(
                                        state.user.longestStreak - state.user.currentStreak,
                                        state.user.longestStreak
                                    )
                                state.user.currentStreak > 0 &&
                                    state.user.currentStreak == state.user.longestStreak ->
                                    s.home.streakPersonalBest
                                else -> null
                            }
                            if (streakNote != null) {
                                Text(
                                    text = streakNote,
                                    style = IOS.typography.footnote,
                                    color = colors.textTertiary
                                )
                            }
                            // No StatTile row here on purpose: the ring already
                            // shows time-on-task and StreakChip in the header
                            // owns the streak. Reviews/exam totals live on
                            // Profile, where there is room to show them.
                        }
                    }
                }
            }
        }

        // Weekly activity chart — [buildWeekWindow] (data/progress)
        // delivers a dense 7-day window (un-studied days zero-filled), so
        // the bars sit on real calendar spacing instead of the DAO's
        // sparse DESC rows.
        item {
            Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                IOSCard {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = s.home.weeklyTitle,
                                style = IOS.typography.subheadline,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = s.home.weeklySummary.format(state.weekTotalMinutes),
                                style = IOS.typography.footnote,
                                color = colors.textTertiary
                            )
                        }
                        // A whole week of nothing is text, not an empty
                        // chart of seven invisible stubs.
                        if (state.weekEmpty) {
                            Text(
                                text = s.home.noActivity,
                                style = IOS.typography.body,
                                color = colors.textTertiary,
                                modifier = Modifier.padding(bottom = spacing.xs)
                            )
                        } else {
                            WeeklyBarChart(days = state.week, goalMinutes = state.goalMinutes)
                        }
                    }
                }
            }
        }

        // Current lesson
        if (state.activeSectionId != null) {
            item { IOSSectionHeader(text = s.home.continueHeader) }
            item {
                Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                    IOSCard(
                        interactive = true,
                        onClick = { onOpenSection(state.activeChapterId!!, state.activeSectionId!!) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.accentBlue.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = colors.accentBlue,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.sectionTitle.ifBlank { s.home.currentLesson },
                                    style = IOS.typography.body,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = state.chapterTitle,
                                    style = IOS.typography.footnote,
                                    color = colors.textSecondary
                                )
                            }
                            IOSButton(
                                text = if (state.allSectionsLocked) s.common.start else s.common.resume,
                                onClick = { onOpenSection(state.activeChapterId!!, state.activeSectionId!!) },
                                variant = IOSButtonVariant.SECONDARY,
                                height = 40.dp
                            )
                        }
                    }
                }
            }
        }

        // Due reviews
        item { IOSSectionHeader(text = s.home.reviewsDue) }
        item {
            Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                IOSCard(
                    interactive = state.dueCount > 0,
                    onClick = { if (state.dueCount > 0) onStartReviews() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    (if (state.dueCount > 0) colors.accentAmber else colors.fillTertiary)
                                        .copy(alpha = if (state.dueCount > 0) 0.16f else 1f)
                                ),
                            contentAlignment = Alignment.Center
                            ) {
                            Text(
                                text = "${state.dueCount}",
                                style = IOS.typography.title,
                                color = if (state.dueCount > 0) colors.accentAmber else colors.textTertiary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.dueCount > 0) s.home.wordsWaiting else s.home.allCaughtUp,
                                style = IOS.typography.body,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (state.dueCount > 0) s.home.reviewsKeepFresh else s.home.newCardsUnlock,
                                style = IOS.typography.footnote,
                                color = colors.textSecondary
                            )
                        }
                        if (state.dueCount > 0) {
                            IOSButton(
                                text = s.common.start,
                                onClick = onStartReviews,
                                variant = IOSButtonVariant.SECONDARY,
                                height = 40.dp
                            )
                        }
                    }
                }
            }
        }

        // Concept book nudge — rendered ONLY when something is saved: a
        // card offering a concept book that holds zero concepts is noise,
        // so at count == 0 the whole block is absent (that is also why
        // [HomeSkeleton] cannot mirror it and the one-time reflow is
        // accepted). It routes to the dedicated concept screen, where the
        // full rule text has room — Profile used to truncate it to a row.
        if (state.conceptsSaved > 0) {
            item { IOSSectionHeader(text = s.home.conceptsHeader) }
            item {
                Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                    IOSCard(interactive = true, onClick = onOpenConcepts) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.home.conceptsSaved.format(state.conceptsSaved),
                                    style = IOS.typography.body,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = s.home.conceptsHint,
                                    style = IOS.typography.footnote,
                                    color = colors.textSecondary
                                )
                            }
                            IOSButton(
                                text = s.common.view,
                                onClick = onOpenConcepts,
                                variant = IOSButtonVariant.SECONDARY,
                                height = 40.dp
                            )
                        }
                    }
                }
            }
        }

        // Achievements are Profile's section, not Home's — the page ends on
        // the concept-book nudge (or the reviews card when nothing is
        // saved). See [HomeSkeleton] for the matching first-frame layout.
    }
}

/**
 * Fixed bar area height — the entrance animation grows bars INSIDE it,
 * so the card's layout never reflows while they spring up.
 */
private val ChartBarArea = 96.dp

/**
 * 7 vertical bars, oldest first (the list is already chronological —
 * [buildWeekWindow] guarantees that, unlike the DAO's DESC rows).
 *
 * Bars scale against max(goal, week peak): against the peak alone one
 * long day would flatten the other six to slivers, against the goal
 * alone anything over the goal would clip. Colour: goal met = success
 * green, today = blue so the user can find themselves, everything else
 * a muted fill token (never `fillTertiary.copy(alpha=…)` — see the
 * warning in Color.kt).
 *
 * TalkBack cannot usefully read seven bars, so the row announces ONE
 * aggregate description via clearAndSetSemantics — which also swallows
 * the weekday initials as separate stops; the bars themselves carry no
 * semantics of their own.
 */
@Composable
private fun WeeklyBarChart(
    days: List<WeekDayEntry>,
    goalMinutes: Int,
    modifier: Modifier = Modifier
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val a11y = LocalStrings.current.home.a11yWeekly
    val scale = maxOf(goalMinutes, days.maxOf { it.minutes }, 1)
    // One-shot entrance: bars grow from nothing on first composition.
    // animateFloatAsState starts AT its target and would never play an
    // entrance, so this is an Animatable driven once from LaunchedEffect
    // on the app's canonical iOS spring.
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, IOSSpringSpec) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = a11y },
        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        days.forEach { day ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.xxs)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ChartBarArea),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    val fraction = (day.minutes.toFloat() / scale) * entrance.value
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            // 3dp stub keeps zero-minute days visible as a
                            // floor line instead of vanishing entirely.
                            .height(maxOf(3.dp, ChartBarArea * fraction))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(
                                when {
                                    day.goalMet -> colors.accentPrimary
                                    day.isToday -> colors.accentBlue
                                    else -> colors.fillMid
                                }
                            )
                    )
                }
                Text(
                    text = day.dayLabel,
                    style = IOS.typography.caption,
                    color = if (day.isToday) colors.accentBlue else colors.textTertiary,
                    fontWeight = if (day.isToday) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

/**
 * Pulsing first-frame skeleton, laid out to match the real Home page —
 * greeting + streak chip, goal card, weekly chart, continue card,
 * reviews card — so the transition into live content is a fill-in, not
 * a reflow. It must be edited in lockstep with [HomeScreen]: when a
 * real block is added or dropped there, the matching block changes here
 * too. The one deliberate exception: the concept-book card depends on
 * the saved-concept count, which the skeleton cannot know, so it is
 * omitted and the page accepts a one-time reflow at its END when the
 * count is > 0.
 */
@Composable
private fun HomeSkeleton() {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere()
            .verticalScroll(rememberScrollState())
            .padding(top = spacing.lg, bottom = TabBarInset),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        // Greeting + streak chip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.gutter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                SkeletonBlock(width = 180.dp, height = 30.dp)
                Spacer(Modifier.height(spacing.xs))
                SkeletonBlock(width = 120.dp, height = 14.dp)
            }
            SkeletonBlock(
                width = 56.dp,
                height = 30.dp,
                shape = RoundedCornerShape(spacing.pill)
            )
        }

        // Daily goal card
        Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
            IOSCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.lg)
                ) {
                    SkeletonBlock(width = 88.dp, height = 88.dp, shape = CircleShape)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        // Two lines — goal label + goal message. The real
                        // card may add a conditional streak footnote below
                        // these; it is not mirrored because it is data-driven
                        // and rare (same acceptance as the concept card).
                        SkeletonBlock(width = 110.dp, height = 16.dp)
                        SkeletonBlock(width = 170.dp, height = 26.dp)
                    }
                }
            }
        }

        // Weekly chart card — header row + 7 bars, matching the real
        // card's geometry. Bar heights are arbitrary (the skeleton cannot
        // know the data) but the block's total height mirrors the real
        // chart so nothing below it jumps.
        Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
            IOSCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SkeletonBlock(width = 100.dp, height = 18.dp)
                        SkeletonBlock(width = 96.dp, height = 14.dp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        repeat(7) {
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(spacing.xxs)
                            ) {
                                SkeletonBlock(
                                    width = 20.dp,
                                    height = ChartBarArea,
                                    shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
                                )
                                SkeletonBlock(width = 10.dp, height = 12.dp)
                            }
                        }
                    }
                }
            }
        }

        // Continue-learning card
        Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
            IOSCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    SkeletonBlock(
                        width = 48.dp,
                        height = 48.dp,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        SkeletonBlock(width = 170.dp, height = 20.dp)
                        SkeletonBlock(width = 120.dp, height = 14.dp)
                    }
                    SkeletonBlock(
                        width = 72.dp,
                        height = 40.dp,
                        shape = RoundedCornerShape(spacing.pill)
                    )
                }
            }
        }

        // Reviews card
        Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
            IOSCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    SkeletonBlock(
                        width = 48.dp,
                        height = 48.dp,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        SkeletonBlock(width = 190.dp, height = 20.dp)
                        SkeletonBlock(width = 150.dp, height = 14.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun StreakChip(days: Int) {
    val colors = IOS.colors
    val tick = rememberTick()
    val s = LocalStrings.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(IOS.spacing.pill))
            .background(colors.accentAmber.copy(alpha = if (days > 0) 0.15f else 0.08f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { tick() }
            .padding(horizontal = IOS.spacing.sm, vertical = IOS.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(IOS.spacing.xxs)
    ) {
        Icon(
            imageVector = Icons.Rounded.LocalFireDepartment,
            contentDescription = s.home.a11yStreak,
            tint = colors.accentAmber,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = "$days",
            style = IOS.typography.subheadline,
            color = colors.accentAmber,
            fontWeight = FontWeight.Bold
        )
    }
}
