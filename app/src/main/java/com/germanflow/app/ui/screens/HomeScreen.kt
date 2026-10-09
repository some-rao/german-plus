package com.germanflow.app.ui.screens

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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.germanflow.app.data.progress.Badges
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSSectionHeader
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.components.rememberTick
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.theme.IOS

/**
 * P6 Home — streak, daily goal ring, current lesson, due reviews,
 * achievement showcase. Every value comes from Room/content JSON.
 */
@Composable
fun HomeScreen(onOpenSection: (String, String) -> Unit, onStartReviews: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = rememberVM { HomeViewModel(container) }
    val state by vm.state.collectAsState()
    val colors = IOS.colors
    val spacing = IOS.spacing

    // First frame — while the roadmap seeds and progress loads, the page
    // mirrors its own layout in pulsing blocks instead of flashing empty
    // cards at "0" before the real numbers arrive.
    if (state.loading) {
        HomeSkeleton()
        return
    }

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
                        text = "Guten Tag",
                        style = IOS.typography.displayMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.chapterTitle.ifBlank { "Deutsch jeden Tag" },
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
                                    text = "min",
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
                                text = "Tagesziel",
                                style = IOS.typography.footnote,
                                color = colors.textSecondary
                            )
                            Text(
                                text = if (state.minutesToday >= state.goalMinutes) {
                                    "Goal met — great job!"
                                } else {
                                    "${(state.goalMinutes - state.minutesToday)} min to go"
                                },
                                style = IOS.typography.body,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                                StatTile(
                                    value = "${state.user.currentStreak}",
                                    label = "day streak",
                                    tint = colors.accentAmber
                                )
                                StatTile(value = "${state.user.totalReviews}", label = "reviews")
                                StatTile(value = "${state.user.examsPassed}", label = "exams")
                            }
                        }
                    }
                }
            }
        }

        // Current lesson
        if (state.activeSectionId != null) {
            item { IOSSectionHeader(text = "Continue learning") }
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
                                    text = state.sectionTitle.ifBlank { "Current lesson" },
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
                                text = if (state.allSectionsLocked) "Start" else "Resume",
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
        item { IOSSectionHeader(text = "Reviews due") }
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
                                text = if (state.dueCount > 0) "Words waiting for review" else "All caught up",
                                style = IOS.typography.body,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (state.dueCount > 0) "Spaced repetition keeps them fresh" else "New cards unlock as you learn",
                                style = IOS.typography.footnote,
                                color = colors.textSecondary
                            )
                        }
                        if (state.dueCount > 0) {
                            IOSButton(
                                text = "Start",
                                onClick = onStartReviews,
                                variant = IOSButtonVariant.SECONDARY,
                                height = 40.dp
                            )
                        }
                    }
                }
            }
        }

        // Achievement showcase
        item { IOSSectionHeader(text = "Achievements") }
        item {
            val badges = Badges.compute(state.user, state.sectionsDone, state.user.examsPassed)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = spacing.gutter),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                badges.forEach { BadgeTile(it) }
            }
        }
    }
}

/**
 * Pulsing first-frame skeleton, laid out to match the real Home page —
 * greeting, goal ring, continue card, reviews card, badge row — so the
 * transition into live content is a fill-in, not a reflow.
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
                        SkeletonBlock(width = 110.dp, height = 16.dp)
                        SkeletonBlock(width = 170.dp, height = 26.dp)
                        SkeletonBlock(width = 140.dp, height = 14.dp)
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

        // Achievement tiles
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.gutter),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            repeat(5) {
                SkeletonBlock(width = 64.dp, height = 64.dp, shape = RoundedCornerShape(18.dp))
            }
        }
    }
}

@Composable
private fun StreakChip(days: Int) {
    val colors = IOS.colors
    val tick = rememberTick()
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
            contentDescription = "Streak",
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
