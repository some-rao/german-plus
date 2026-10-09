package com.germanflow.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSSectionHeader
import com.germanflow.app.ui.components.rememberTick
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.theme.IOS

/**
 * Learn tab — chapter roadmap: cards with a vertical section track
 * (done / active / locked nodes). Tapping the active node opens the
 * section runner.
 */
@Composable
fun LearnScreen(onOpenSection: (chapterId: String, sectionId: String) -> Unit) {
    val container = LocalAppContainer.current
    val vm = rememberVM { LearnViewModel(container) }
    val state by vm.state.collectAsState()
    val colors = IOS.colors
    val spacing = IOS.spacing

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere(),
        contentPadding = PaddingValues(top = spacing.lg, bottom = TabBarInset),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        item {
            Text(
                text = "Learn",
                style = IOS.typography.displayLarge,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = spacing.gutter)
            )
        }

        state.chapters.forEach { chapter ->
            item(key = chapter.ref.id) {
                Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                    IOSCard {
                        // Chapter header
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        (if (chapter.status == "DONE") colors.accentPrimary else colors.accentIndigo)
                                            .copy(alpha = 0.15f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${chapter.ref.number}",
                                    style = IOS.typography.title,
                                    color = if (chapter.status == "DONE") colors.accentPrimary else colors.accentIndigo,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = chapter.ref.title,
                                    style = IOS.typography.body,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${chapter.ref.level} · ${chapter.percent}% complete",
                                    style = IOS.typography.footnote,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        Spacer(Modifier.height(spacing.md))

                        // Section track
                        chapter.sections.forEachIndexed { i, section ->
                            SectionTrackRow(
                                title = section.ref.title,
                                minutes = section.ref.estimatedMin,
                                status = section.status,
                                best = section.bestPercent,
                                isLast = i == chapter.sections.lastIndex,
                                onClick = {
                                    if (section.unlocked) {
                                        onOpenSection(chapter.ref.id, section.ref.id)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        if (state.loading) {
            item {
                Text(
                    text = "Loading curriculum…",
                    style = IOS.typography.footnote,
                    color = colors.textTertiary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.lg),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun SectionTrackRow(
    title: String,
    minutes: Int,
    status: String,
    best: Int,
    isLast: Boolean,
    onClick: () -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val tick = rememberTick()

    val nodeColor: Color = when (status) {
        "DONE" -> colors.accentPrimary
        "ACTIVE" -> colors.accentBlue
        else -> colors.fillTertiary
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(28.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            status == "LOCKED" -> colors.fillTertiary
                            else -> nodeColor.copy(alpha = 0.18f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when (status) {
                    "DONE" -> Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Done",
                        tint = colors.accentPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    "ACTIVE" -> Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Active",
                        tint = colors.accentBlue,
                        modifier = Modifier.size(15.dp)
                    )
                    else -> Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Locked",
                        tint = colors.textTertiary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(34.dp)
                        .background(colors.hairline)
                )
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(spacing.radiusSm))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = status != "LOCKED"
                ) { tick(); onClick() }
                .padding(start = spacing.sm, end = spacing.xs, top = spacing.xs, bottom = spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = IOS.typography.body,
                    color = when (status) {
                        "LOCKED" -> colors.textTertiary
                        else -> colors.textPrimary
                    },
                    fontWeight = if (status == "ACTIVE") FontWeight.SemiBold else FontWeight.Normal
                )
                Text(
                    text = buildString {
                        append("~$minutes min")
                        if (best > 0) append(" · best $best%")
                    },
                    style = IOS.typography.caption,
                    color = colors.textTertiary
                )
            }
        }
    }
}
