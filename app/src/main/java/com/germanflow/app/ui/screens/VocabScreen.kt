package com.germanflow.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.IOSSearchBar
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSSpringSpec
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.navigation.NavSignals
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.components.rememberTick
import com.germanflow.app.ui.theme.IOS
import com.germanflow.app.data.srs.Rating

/**
 * Vocab tab — daily SRS deck on top, searchable chapter word bank
 * below with Stimmung-style expandable cards.
 *
 * Chapter groups are collapsed by default: the bank is large enough that an
 * always-open list buries the deck, so the chapter titles themselves are the
 * overview and each group discloses on tap.
 */
@Composable
fun VocabScreen() {
    val container = LocalAppContainer.current
    val vm = rememberVM { VocabViewModel(container) }
    val s = LocalStrings.current
    val words by vm.words.collectAsState()
    val dueCount by vm.dueCount.collectAsState()
    val colors = IOS.colors
    val spacing = IOS.spacing

    // Home tab "Start reviews" → enter session mode on arrival.
    LaunchedEffect(Unit) {
        if (NavSignals.startReview) {
            NavSignals.startReview = false
            vm.startSession()
        }
    }

    val session = vm.session

    // The review session is local VM state rendered inside this nav route,
    // not its own destination — so the PHONE's back button would pop the whole
    // Vocab route and strand the tab bar on Home while a session runs. Hand it
    // to the session instead. Only enabled while a session exists; swallowing
    // back otherwise would break normal navigation.
    BackHandler(enabled = session != null) {
        vm.endSession()
    }

    if (session != null) {
        ReviewSessionView(vm = vm)
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    // Independent per-chapter disclosure (one open chapter does not close the
    // others), defaulting to collapsed — a Map so keying survives the exact
    // chapter-title keys the LazyColumn items use.
    val expandedChapters = remember { mutableStateMapOf<String, Boolean>() }
    // Same trim rule the ViewModel filters with, so a whitespace-only query
    // still counts as "no search" and the list stays in its normal state.
    val searching = searchQuery.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(top = spacing.lg, bottom = TabBarInset),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.gutter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = s.vocab.title,
                        style = IOS.typography.displayLarge,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    PillChip(
                        text = s.vocab.dueCount.format(dueCount),
                        tint = if (dueCount > 0) colors.accentAmber else colors.textTertiary
                    )
                }
            }

            item {
                Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                    IOSCard(
                        interactive = dueCount > 0,
                        onClick = { if (dueCount > 0) vm.startSession() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (dueCount > 0) s.vocab.deckReady else s.vocab.noReviewsDue,
                                    style = IOS.typography.body,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (dueCount > 0) s.vocab.cardsWaiting.format(dueCount)
                                    else s.vocab.comeBackTomorrow,
                                    style = IOS.typography.footnote,
                                    color = colors.textSecondary
                                )
                            }
                            if (dueCount > 0) {
                                IOSButton(
                                    text = s.vocab.review,
                                    onClick = { vm.startSession() },
                                    variant = IOSButtonVariant.SECONDARY,
                                    height = 40.dp
                                )
                            }
                        }
                    }
                }
            }

            item {
                IOSSearchBar(
                    query = searchQuery,
                    onQueryChange = {
                        searchQuery = it
                        vm.setQuery(it)
                    },
                    placeholder = s.vocab.searchPlaceholder
                )
            }

            // Chapter decks
            val grouped = words.groupBy { it.chapterTitle }
            grouped.forEach { (chapterTitle, entries) ->
                item(key = chapterTitle) {
                    // Search outranks disclosure: with a query active every hit
                    // chapter is forced open so matches can never be hidden by
                    // a stale collapsed state, while the learner's own choices
                    // in expandedChapters stay untouched for when they clear
                    // the query (and the chevron animates open as they type).
                    val expanded = searching || expandedChapters[chapterTitle] == true
                    Column {
                        ChapterHeader(
                            title = chapterTitle,
                            expanded = expanded,
                            // Pinned open while searching, so tapping would be
                            // a dead no-op — make the header inert instead.
                            interactive = !searching,
                            onToggle = {
                                expandedChapters[chapterTitle] = !expanded
                            }
                        )
                        AnimatedVisibility(visible = expanded) {
                            Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                                IOSCard(contentPadding = Modifier.padding(vertical = spacing.xs)) {
                                    entries.forEachIndexed { i, entry ->
                                        WordRow(entry = entry, isFirst = i == 0)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (words.isEmpty()) {
                item {
                    Text(
                        text = s.vocab.noMatch,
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
}

/**
 * Tappable disclosure header for one chapter group: uppercase chapter title
 * plus a chevron that rotates 90° with the shared iOS spring.
 *
 * WHY: the word bank used to render every chapter expanded at once, so
 * reaching one chapter meant scrolling past hundreds of rows. The header
 * turns the list into a table of contents — tap to expand, tap again to
 * collapse — while [ChapterHeader]'s [interactive] flag lets search results
 * stay pinned open (see VocabScreen) instead of being collapsible away.
 */
@Composable
private fun ChapterHeader(
    title: String,
    expanded: Boolean,
    interactive: Boolean,
    onToggle: () -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val tick = rememberTick()
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = IOSSpringSpec,
        label = "chapterChevron"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = interactive
            ) { tick(); onToggle() }
            .padding(horizontal = spacing.gutter, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            style = IOS.typography.tinyLabel,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.textTertiary,
            modifier = Modifier
                .size(18.dp)
                .rotate(rotation)
        )
    }
}

/** A word row that expands into a full Stimmung-style card. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun WordRow(entry: WordEntry, isFirst: Boolean) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
    var expanded by remember(entry.card.id) { mutableStateOf(false) }
    val card = entry.card

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { expanded = !expanded }
            .padding(horizontal = spacing.md, vertical = spacing.sm)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                // One Text, not a Row of two: inside a Row the word claimed
                // its full one-line width and starved the plural to ~40dp,
                // which wrapped it one syllable per line ("Tele / fon /
                // num / mer / n)"). A single annotated Text wraps at word
                // boundaries at any width.
                Text(
                    text = buildAnnotatedString {
                        card.article?.let { append("$it ") }
                        append(card.word)
                        if (card.plural != null) {
                            withStyle(
                                SpanStyle(
                                    color = colors.textTertiary,
                                    fontWeight = FontWeight.Normal
                                )
                            ) {
                                append(" " + s.vocab.plural.format(card.plural))
                            }
                        }
                    },
                    style = IOS.typography.body,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = card.meaningsEnglish.joinToString(", "),
                    style = IOS.typography.footnote,
                    color = colors.textSecondary
                )
            }
            Text(
                text = card.ipa,
                style = IOS.typography.caption,
                color = colors.textTertiary
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                // FlowRow, not Row: a card may carry several domain tags, and
                // a Row would measure each one against what is left of the
                // line, squeezing and then clipping the ones that ran past.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    PillChip(text = card.partOfSpeech.name.lowercase(), tint = colors.accentIndigo)
                    card.domainTags.forEach { tag ->
                        PillChip(text = tag, tint = colors.accentBlue)
                    }
                }
                if (card.definitionGerman.isNotBlank()) {
                    Text(
                        text = card.definitionGerman,
                        style = IOS.typography.footnote,
                        color = colors.textSecondary
                    )
                }
                if (card.exampleGerman.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(spacing.radiusSm))
                            // fillMid, not fillTertiary.copy(alpha = …): copy()
                            // REPLACES alpha, so the old 0.6f painted 60%
                            // opaque black over the example and hid it.
                            .background(colors.fillMid, RoundedCornerShape(spacing.radiusSm))
                            .padding(spacing.sm)
                    ) {
                        Text(
                            text = card.exampleGerman,
                            style = IOS.typography.body,
                            color = colors.accentIndigo,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = card.exampleEnglish,
                            style = IOS.typography.footnote,
                            color = colors.textSecondary
                        )
                    }
                }
                Text(
                    text = s.vocab.fromChapter.format(entry.chapterTitle),
                    style = IOS.typography.caption,
                    color = colors.textTertiary
                )
            }
        }
    }
}

/** Full-screen SRS review session: flip + 4 ratings with SM-2 previews. */
@Composable
private fun ReviewSessionView(vm: VocabViewModel) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
    val session = vm.session ?: return
    val word = vm.sessionWord()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        DetailTopBar(
            title = s.vocab.dailyReview,
            onBack = { vm.endSession() },
            trailing = {
                Text(
                    text = if (session.done) {
                    s.common.done
                } else {
                    // Formatted here, not in the ViewModel: string resources
                    // are a UI concern and are not reachable off the UI thread.
                    s.vocab.position.format(session.index + 1, session.queue.size)
                },
                    style = IOS.typography.footnote,
                    color = colors.textTertiary
                )
            }
        )

        if (session.done) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(spacing.gutter),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.accentPrimary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "✓", style = IOS.typography.displayMedium, color = colors.accentPrimary)
                }
                Spacer(Modifier.height(spacing.md))
                Text(
                    text = s.vocab.cardsReviewed.format(session.queue.size),
                    style = IOS.typography.headline,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = s.vocab.minutesLogged.format(
                        session.minutes,
                        session.ratings.count { it == Rating.AGAIN }
                    ),
                    style = IOS.typography.subheadline,
                    color = colors.textSecondary
                )
                Spacer(Modifier.height(spacing.lg))
                IOSButton(text = s.common.done, onClick = { vm.endSession() })
            }
            return
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            SegmentedProgress(current = session.index, total = session.queue.size)
            Spacer(Modifier.height(spacing.xs))

            // Card face
            IOSCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { vm.reveal() },
                contentPadding = Modifier.padding(vertical = spacing.xl, horizontal = spacing.md)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    val card = session.current
                    Text(
                        text = buildString {
                            word?.article?.let { append("$it ") }
                            append(word?.word ?: card.wordId)
                        },
                        style = IOS.typography.displayMedium,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    if (!session.revealed) {
                        Text(
                            text = s.vocab.tapToReveal,
                            style = IOS.typography.subheadline,
                            color = colors.textTertiary,
                            modifier = Modifier.padding(top = spacing.sm)
                        )
                    } else {
                        word?.ipa?.let {
                            Text(text = it, style = IOS.typography.subheadline, color = colors.textSecondary)
                        }
                        Text(
                            text = word?.meaningsEnglish?.joinToString(", ") ?: "",
                            style = IOS.typography.title,
                            color = colors.accentBlue,
                            fontWeight = FontWeight.Medium
                        )
                        word?.definitionGerman?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                text = it,
                                style = IOS.typography.footnote,
                                color = colors.textSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                        word?.exampleGerman?.takeIf { it.isNotBlank() }?.let { example ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(spacing.radiusSm))
                                    // fillMid, not fillTertiary.copy(alpha = …):
                                    // copy() REPLACES alpha, so the old 0.6f
                                    // painted 60% opaque black over the example
                                    // and made it nearly unreadable.
                                    .background(colors.fillMid, RoundedCornerShape(spacing.radiusSm))
                                    .padding(spacing.sm),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = example,
                                    style = IOS.typography.body,
                                    color = colors.accentIndigo,
                                    fontWeight = FontWeight.Medium
                                )
                                word.exampleEnglish.takeIf { it.isNotBlank() }?.let {
                                    Text(text = it, style = IOS.typography.caption, color = colors.textSecondary)
                                }
                            }
                        }
                    }
                }
            }

            // Rating buttons
            AnimatedVisibility(visible = session.revealed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs)
                ) {
                    RatingButton(
                        label = s.vocab.rateAgain,
                        interval = vm.intervalPreview(session.current, Rating.AGAIN),
                        tint = colors.accentDestructive,
                        onClick = { vm.rate(Rating.AGAIN) },
                        modifier = Modifier.weight(1f)
                    )
                    RatingButton(
                        label = s.vocab.rateHard,
                        interval = vm.intervalPreview(session.current, Rating.HARD),
                        tint = colors.accentAmber,
                        onClick = { vm.rate(Rating.HARD) },
                        modifier = Modifier.weight(1f)
                    )
                    RatingButton(
                        label = s.vocab.rateGood,
                        interval = vm.intervalPreview(session.current, Rating.GOOD),
                        tint = colors.accentBlue,
                        onClick = { vm.rate(Rating.GOOD) },
                        modifier = Modifier.weight(1f)
                    )
                    RatingButton(
                        label = s.vocab.rateEasy,
                        interval = vm.intervalPreview(session.current, Rating.EASY),
                        tint = colors.accentPrimary,
                        onClick = { vm.rate(Rating.EASY) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun RatingButton(
    label: String,
    interval: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val tick = rememberTick()

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(spacing.radiusMd))
            .background(tint.copy(alpha = 0.12f), RoundedCornerShape(spacing.radiusMd))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { tick(); onClick() }
            .padding(vertical = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.xxs)
    ) {
        Text(
            text = label,
            style = IOS.typography.footnote,
            color = tint,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = interval,
            style = IOS.typography.caption,
            color = colors.textTertiary
        )
    }
}
