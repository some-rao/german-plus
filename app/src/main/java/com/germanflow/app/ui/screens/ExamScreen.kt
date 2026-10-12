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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.GermanCard
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSSectionHeader
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS

/**
 * Exam tab — one Goethe-style simulation per chapter.
 *
 * WHY strings: English is the app's chrome language, so every label here
 * comes from [LocalStrings]. The paper's own title and all exercises are
 * JSON learning content and are never rewritten.
 */
@Composable
fun ExamScreen(onOpenExam: (chapterId: String) -> Unit) {
    val container = LocalAppContainer.current
    val vm = rememberVM { ExamListViewModel(container) }
    val state by vm.state.collectAsState()
    val s = LocalStrings.current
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
                text = s.exam.title,
                style = IOS.typography.displayLarge,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = spacing.gutter)
            )
        }
        item {
            Text(
                text = s.exam.subtitle,
                style = IOS.typography.subheadline,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = spacing.gutter)
            )
        }

        state.papers.forEach { card ->
            item(key = card.chapterId) {
                Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                    IOSCard(
                        interactive = true,
                        onClick = { onOpenExam(card.chapterId) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.accentIndigo.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = card.level,
                                    style = IOS.typography.footnote,
                                    color = colors.accentIndigo,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    // Paper title is JSON content; only the generated fallback is chrome.
                                    text = card.paper.title.ifBlank { s.exam.chapterExam.format(card.chapterTitle) },
                                    style = IOS.typography.body,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = buildString {
                                        append(s.exam.questionCount.format(card.paper.exercises.size))
                                        append(" ")
                                        append(s.exam.timeLimit.format(card.paper.timeLimitMin))
                                        // "·" is a language-neutral separator, not chrome text.
                                        append(" · ")
                                        append(s.exam.passMark.format(card.paper.passPercent))
                                    },
                                    style = IOS.typography.footnote,
                                    color = colors.textSecondary
                                )
                                card.lastAttempt?.let { attempt ->
                                    Text(
                                        text = if (attempt.passed) {
                                            s.exam.passedScore.format(attempt.scorePercent)
                                        } else {
                                            s.exam.lastTry.format(attempt.scorePercent)
                                        },
                                        style = IOS.typography.caption,
                                        color = if (attempt.passed) colors.accentPrimary else colors.accentAmber
                                    )
                                }
                            }
                            IOSButton(
                                text = s.common.start,
                                onClick = { onOpenExam(card.chapterId) },
                                variant = IOSButtonVariant.SECONDARY,
                                height = 40.dp
                            )
                        }
                    }
                }
            }
        }

        if (!state.loading && state.papers.isEmpty()) {
            item {
                Text(
                    text = s.exam.empty,
                    style = IOS.typography.footnote,
                    color = colors.textTertiary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.lg),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Full-screen exam session: answer → reveal + save concept → result. */
@Composable
fun ExamSessionScreen(chapterId: String, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = rememberVM { ExamSessionViewModel(container, chapterId) }
    val ui = vm.uiState
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        when (ui) {
            ExamSessionUi.Loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(text = s.exam.loading, style = IOS.typography.subheadline, color = colors.textSecondary)
            }

            is ExamSessionUi.Error -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.gutter),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = s.exam.loadError,
                    style = IOS.typography.headline,
                    color = colors.textPrimary
                )
                Text(
                    text = ui.message,
                    style = IOS.typography.footnote,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = spacing.sm)
                )
                IOSButton(text = s.common.tryAgain, onClick = vm::retry)
            }

            is ExamSessionUi.Loaded -> {
                val result = vm.result
                if (result != null) {
                    ExamResultView(
                        result = result,
                        paper = ui.paper,
                        onRetake = vm::retake,
                        onDone = onBack
                    )
                } else {
                    ExamSessionContent(
                        vm = vm,
                        paper = ui.paper,
                        onBack = onBack
                    )
                }
            }
        }
    }
}

@Composable
private fun ExamSessionContent(
    vm: ExamSessionViewModel,
    paper: com.germanflow.app.data.content.models.ExamPaper,
    onBack: () -> Unit
) {
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing
    val block = vm.currentBlock ?: return
    val answered = vm.answeredCurrent()
    val state = vm.blockState(block.id)
    val exercise = block as? com.germanflow.app.data.content.models.ExerciseBlock
    val conceptKey = "${paper.chapterId}:${block.id}"
    val isSaved = conceptKey in vm.savedConcepts

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopBar(
            title = s.exam.sessionTitle,
            onBack = onBack,
            trailing = {
                Text(
                    text = s.exam.position.format(vm.index + 1, paper.blocks.size),
                    style = IOS.typography.footnote,
                    color = colors.textTertiary
                )
            }
        )
        SegmentedProgress(current = vm.index, total = paper.blocks.size)

        Column(
            modifier = Modifier
                .weight(1f)
                // Scrollable: a six-pair MATCH plus its chips and check card
                // is taller than the space above the button bar. Without a
                // scroll the tail (last chips, the check card) was clipped
                // off-screen and untappable, so the exam could not progress.
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.gutter)
                .padding(bottom = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            if (exercise?.topic?.isNotBlank() == true) {
                PillChip(text = exercise.topic, tint = colors.accentIndigo)
            }
            if (exercise?.passage?.isNotBlank() == true) {
                IOSCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = exercise.passage,
                        style = IOS.typography.body,
                        color = colors.textPrimary
                    )
                }
            }

            BlockContent(
                block = block,
                state = state,
                onSet = { vm.setAnswer(block.id, it) },
                onCommit = { vm.answer(block.id, it) }
            )

            if (answered) {
                exercise?.explanationEnglish?.takeIf { it.isNotBlank() }?.let { explanation ->
                    IOSCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = explanation,
                            style = IOS.typography.footnote,
                            color = colors.textSecondary
                        )
                    }
                }

                exercise?.concept?.let { concept ->
                    // Two surfaces, one language each: title + rule are
                    // English, the example is German. They used to share one
                    // indigo box, which put a German sentence in the middle of
                    // an English explanation with nothing marking the switch.
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.xxs)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(spacing.radiusSm))
                                .background(colors.fillTertiary, RoundedCornerShape(spacing.radiusSm))
                                .padding(spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.xxs)
                        ) {
                            Text(
                                text = concept.title,
                                style = IOS.typography.footnote,
                                color = colors.accentIndigo,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = concept.rule,
                                style = IOS.typography.footnote,
                                color = colors.textPrimary
                            )
                        }
                        if (concept.exampleGerman.isNotBlank()) {
                            GermanCard(
                                paragraphs = listOf(concept.exampleGerman),
                                elevated = false
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.xs))
                    val tick = com.germanflow.app.ui.components.rememberTick()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(spacing.radiusSm))
                            .background(
                                if (isSaved) colors.accentPrimary.copy(alpha = 0.12f)
                                else colors.fillTertiary,
                                RoundedCornerShape(spacing.radiusSm)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { tick(); vm.toggleConcept(exercise) }
                            .padding(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isSaved) s.exam.savedConcept else s.exam.saveConcept,
                            style = IOS.typography.footnote,
                            color = if (isSaved) colors.accentPrimary else colors.accentBlue,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.gutter, vertical = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            if (vm.index > 0) {
                IOSButton(
                    text = s.common.back,
                    onClick = vm::back,
                    variant = IOSButtonVariant.GHOST
                )
            }
            // Two phases, and never disabled: while the block is unrevealed
            // this commits whatever the learner has entered (an unfinished
            // match grades on what is placed; empty = 0 points, and the
            // correct answers are revealed). Once revealed it advances.
            // Previously it only called next(), which refuses to move an
            // unrevealed block — and nothing in the exam ever revealed a
            // MATCH, whose internal check card sat below the fold.
            IOSButton(
                text = if (!answered) s.common.answer else if (vm.isLast) s.common.finish else s.exam.nextQuestion,
                onClick = { if (answered) vm.next() else vm.commitCurrent() },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ExamResultView(
    result: ExamResult,
    paper: com.germanflow.app.data.content.models.ExamPaper,
    onRetake: () -> Unit,
    onDone: () -> Unit
) {
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing
    val passed = result.passed

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        GoalRing(progress = result.scorePercent / 100f, size = 132.dp, strokeWidth = 12.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${result.scorePercent}%",
                    style = IOS.typography.displayMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (passed) s.exam.passedBadge else s.exam.tryAgainBadge,
                    style = IOS.typography.tinyLabel,
                    color = if (passed) colors.accentPrimary else colors.accentAmber
                )
            }
        }
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = if (passed) s.exam.wellDone else s.exam.notThisTime,
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = s.exam.scoreLine.format(result.earned, result.total, paper.passPercent),
            style = IOS.typography.subheadline,
            color = colors.textSecondary
        )

        Spacer(Modifier.height(spacing.lg))
        IOSButton(
            text = if (passed) s.common.done else s.exam.retake,
            onClick = if (passed) onDone else onRetake,
            modifier = Modifier.fillMaxWidth()
        )
        if (passed) {
            Spacer(Modifier.height(spacing.xs))
            IOSButton(
                text = s.exam.retakeAnyway,
                onClick = onRetake,
                variant = IOSButtonVariant.GHOST,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
