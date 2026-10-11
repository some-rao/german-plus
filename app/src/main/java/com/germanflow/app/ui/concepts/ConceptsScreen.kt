package com.germanflow.app.ui.concepts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.germanflow.app.data.db.SavedConceptEntity
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSSearchBar
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.components.rememberTick
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.screens.DetailTopBar
import com.germanflow.app.ui.theme.IOS
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/**
 * Saved Concepts — a pushed detail route ([com.germanflow.app.ui.navigation.Routes.CONCEPTS],
 * so the tab bar hides and the shell's [DetailTopBar]-style back affordance
 * returns to the entry point).
 *
 * WHY its own screen: Profile used to render the book as an inline
 * expand/collapse list, which forced every rule to be truncated to fit a
 * row. This screen's single reason to exist is that the rule renders in
 * FULL — no `maxLines`, no ellipsis anywhere in [ConceptCard].
 *
 * Insets: the shell's NavHost already applies (and consumes for
 * descendants) `WindowInsets.safeDrawing` — see [com.germanflow.app.ui.navigation.GermanFlowApp]
 * — so re-applying it here would be dead code; the bottom padding on the
 * list is content clearance for the snackbar capsule, not an inset.
 *
 * Snackbar: the app has no app-wide SnackbarHost to reuse (checked), so
 * the undo offer is a local bottom capsule inside this screen's own Box —
 * an overlay sibling, so it never intercepts list clicks when absent.
 */
@Composable
fun ConceptsScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = rememberVM { ConceptsViewModel(container) }
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing
    val state by vm.state.collectAsState()
    val pending = state.pendingDelete

    // Undo is time-boxed: once the learner has seen the snackbar long
    // enough to react, the delete commits (the pending entity is
    // forgotten). Re-keyed per concept so a second delete restarts the
    // window, and cancelled instantly when Undo empties the slot.
    LaunchedEffect(pending?.conceptKey) {
        if (pending == null) return@LaunchedEffect
        delay(UNDO_WINDOW_MILLIS)
        vm.commitPendingDelete()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            DetailTopBar(title = s.concepts.title, onBack = onBack)

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = spacing.xs, bottom = spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                item(key = "search") {
                    IOSSearchBar(
                        query = state.query,
                        onQueryChange = vm::setQuery,
                        placeholder = s.concepts.searchPlaceholder
                    )
                }

                when {
                    // Nothing saved at all — teach the feature. Distinct
                    // from "search matched nothing": an empty book has no
                    // query to blame.
                    state.totalCount == 0 -> item(key = "empty") {
                        EmptyBookState()
                    }

                    state.groups.isEmpty() -> item(key = "noResults") {
                        Text(
                            text = s.concepts.noResults,
                            style = IOS.typography.footnote,
                            color = colors.textTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = spacing.lg, bottom = spacing.xl),
                            textAlign = TextAlign.Center
                        )
                    }

                    else -> state.groups.forEach { group ->
                        item(key = "header:${group.chapterId}") {
                            ChapterConceptHeader(
                                title = group.chapterTitle,
                                count = group.concepts.size
                            )
                        }
                        items(
                            items = group.concepts,
                            key = { it.conceptKey }   // "$chapterId:$questionId" — unique per book
                        ) { concept ->
                            Box(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                                ConceptCard(
                                    concept = concept,
                                    onDelete = { vm.delete(concept) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Undo snackbar ──
        AnimatedVisibility(
            visible = pending != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = spacing.lg)
        ) {
            UndoSnackbar(onUndo = vm::undo)
        }
    }
}

/**
 * One chapter group heading — roadmap-ordered title plus its saved count.
 * Always expanded, unlike the Vocab bank's disclosure headers: the whole
 * point of this screen is unobstructed reading, so nothing hides cards.
 */
@Composable
private fun ChapterConceptHeader(title: String, count: Int) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter, vertical = spacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            style = IOS.typography.tinyLabel,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = s.concepts.count.format(count),
            style = IOS.typography.caption,
            color = colors.textTertiary
        )
    }
}

/**
 * A saved concept, rendered in full.
 *
 * No truncation anywhere — title, rule and example all take the width
 * they need and wrap. The rule gets `body` weight (Profile squeezed it
 * into a `footnote` row) and the German/English example pair keeps the
 * indigo-on-fillMid treatment the vocab and review cards already use, so
 * the same content reads the same everywhere.
 */
@Composable
private fun ConceptCard(concept: SavedConceptEntity, onDelete: () -> Unit) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
    val tick = rememberTick()
    // Formatted here, not in the ViewModel: date rendering is a UI
    // concern (locale-dependent) and was never content.
    val savedOn = remember(concept.savedAt) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(concept.savedAt))
    }

    IOSCard(contentPadding = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = concept.title,
                style = IOS.typography.subheadline,
                color = colors.accentIndigo,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .padding(top = spacing.xs)
            )
            // Full 44dp target for finger AND TalkBack — the icon is the
            // affordance, the label is the string table's.
            Box(
                modifier = Modifier
                    .size(spacing.minTouchTarget)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { tick(); onDelete() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = s.concepts.a11yDelete,
                    tint = colors.accentDestructive,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Text(
            text = concept.rule,
            style = IOS.typography.body,
            color = colors.textSecondary
        )

        if (concept.exampleGerman.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.xs)
                    .clip(RoundedCornerShape(spacing.radiusSm))
                    // fillMid, not fillTertiary.copy(alpha = …): copy()
                    // REPLACES alpha (see the Color tokens' KDoc).
                    .background(colors.fillMid, RoundedCornerShape(spacing.radiusSm))
                    .padding(spacing.sm)
            ) {
                Text(
                    text = concept.exampleGerman,
                    style = IOS.typography.body,
                    color = colors.accentIndigo,
                    fontWeight = FontWeight.Medium
                )
                if (concept.exampleEnglish.isNotBlank()) {
                    Text(
                        text = concept.exampleEnglish,
                        style = IOS.typography.footnote,
                        color = colors.textSecondary
                    )
                }
            }
        }

        Text(
            text = s.concepts.savedAt.format(savedOn),
            style = IOS.typography.caption,
            color = colors.textTertiary,
            modifier = Modifier.padding(top = spacing.xs)
        )
    }
}

/** True empty state — the book has no concepts at all. */
@Composable
private fun EmptyBookState() {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter, vertical = spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        Text(
            text = s.concepts.empty,
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Text(
            text = s.concepts.emptyHint,
            style = IOS.typography.footnote,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Bottom capsule: "Concept deleted · Undo". Glass-language rather than a
 * Material Snackbar dropped on top of the pearl atmosphere — card glass
 * surface, hairline edge, pill shape, blue text action.
 */
@Composable
private fun UndoSnackbar(onUndo: () -> Unit) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
    val tick = rememberTick()
    val shape = RoundedCornerShape(spacing.pill)

    Row(
        modifier = Modifier
            .padding(horizontal = spacing.gutter)
            .clip(shape)
            .background(colors.cardElevated, shape)
            .border(spacing.hairline, colors.hairline, shape)
            .padding(start = spacing.md, end = spacing.xs, top = spacing.xs, bottom = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Text(
            text = s.concepts.deleted,
            style = IOS.typography.subheadline,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = s.concepts.undo,
            style = IOS.typography.subheadline,
            color = colors.accentBlue,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { tick(); onUndo() }
                .padding(horizontal = spacing.sm, vertical = spacing.xs)
        )
    }
}

/**
 * How long the Undo offer stays on screen — Material's `Short` snackbar
 * duration, long enough to notice and react, short enough that the
 * deletion feels decided.
 */
private const val UNDO_WINDOW_MILLIS = 4_000L
