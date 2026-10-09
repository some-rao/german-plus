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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSSectionHeader
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.theme.IOS

/** Exam tab — one Goethe-style simulation per chapter. */
@Composable
fun ExamScreen(onOpenExam: (chapterId: String) -> Unit) {
    val container = LocalAppContainer.current
    val vm = rememberVM { ExamListViewModel(container) }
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
                text = "Exam",
                style = IOS.typography.displayLarge,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = spacing.gutter)
            )
        }
        item {
            Text(
                text = "Goethe-style simulations per chapter. Save any concept straight to your concept book.",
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
                                    text = card.paper.title.ifBlank { "${card.chapterTitle} exam" },
                                    style = IOS.typography.body,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = buildString {
                                        append("${card.paper.questions.size} questions")
                                        append(" · ${card.paper.timeLimitMin} min")
                                        append(" · pass ${card.paper.passPercent}%")
                                    },
                                    style = IOS.typography.footnote,
                                    color = colors.textSecondary
                                )
                                card.lastAttempt?.let { attempt ->
                                    Text(
                                        text = if (attempt.passed) {
                                            "Passed · ${attempt.scorePercent}%"
                                        } else {
                                            "Last try · ${attempt.scorePercent}%"
                                        },
                                        style = IOS.typography.caption,
                                        color = if (attempt.passed) colors.accentPrimary else colors.accentAmber
                                    )
                                }
                            }
                            IOSButton(
                                text = "Start",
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
                    text = "No exams published yet.",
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
                Text(text = "Loading exam…", style = IOS.typography.subheadline, color = colors.textSecondary)
            }

            is ExamSessionUi.Error -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.gutter),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Couldn't load the exam",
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
                IOSButton(text = "Try again", onClick = vm::retry)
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
    val colors = IOS.colors
    val spacing = IOS.spacing
    val question = paper.questions.getOrNull(vm.index) ?: return
    val answered = vm.answeredCurrent()
    val selected = vm.answers?.getOrNull(vm.index) ?: -1
    val conceptKey = "${paper.chapterId}:${question.id}"
    val isSaved = conceptKey in vm.savedConcepts

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopBar(
            title = "Goethe test",
            onBack = onBack,
            trailing = {
                Text(
                    text = "${vm.index + 1} / ${paper.questions.size}",
                    style = IOS.typography.footnote,
                    color = colors.textTertiary
                )
            }
        )
        SegmentedProgress(current = vm.index, total = paper.questions.size)

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            if (question.topic.isNotBlank()) {
                PillChip(text = question.topic, tint = colors.accentIndigo)
            }
            if (question.passage.isNotBlank()) {
                IOSCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = question.passage,
                        style = IOS.typography.body,
                        color = colors.textPrimary
                    )
                }
            }
            Text(
                text = question.prompt,
                style = IOS.typography.title,
                color = colors.textPrimary,
                fontWeight = FontWeight.SemiBold
            )
            question.options.forEachIndexed { i, option ->
                val state = when {
                    !answered && i == selected -> OptionState.SELECTED
                    answered && i == question.correctIndex -> OptionState.CORRECT
                    answered && i == selected -> OptionState.WRONG
                    answered -> OptionState.DIMMED
                    else -> OptionState.IDLE
                }
                OptionCard(
                    text = option,
                    state = state,
                    index = i,
                    onClick = { vm.selectAnswer(i) }
                )
            }

            if (answered && question.explanationEnglish.isNotBlank()) {
                IOSCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = question.explanationEnglish,
                        style = IOS.typography.footnote,
                        color = colors.textSecondary
                    )

                    question.concept?.let { concept ->
                        Spacer(Modifier.height(spacing.sm))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(spacing.radiusSm))
                                .background(colors.accentIndigo.copy(alpha = 0.08f), RoundedCornerShape(spacing.radiusSm))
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
                            if (concept.exampleGerman.isNotBlank()) {
                                Text(
                                    text = concept.exampleGerman,
                                    style = IOS.typography.caption,
                                    color = colors.textSecondary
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
                                ) { tick(); vm.toggleConcept(question) }
                                .padding(spacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isSaved) "✓ Saved to concept book" else "Save this concept",
                                style = IOS.typography.footnote,
                                color = if (isSaved) colors.accentPrimary else colors.accentBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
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
                    text = "Back",
                    onClick = vm::back,
                    variant = IOSButtonVariant.GHOST
                )
            }
            IOSButton(
                text = if (!answered) "Answer" else if (vm.isLast) "Finish" else "Next question",
                enabled = answered,
                onClick = { vm.next() },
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
                    text = if (passed) "PASSED" else "try again",
                    style = IOS.typography.tinyLabel,
                    color = if (passed) colors.accentPrimary else colors.accentAmber
                )
            }
        }
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = if (passed) "Well done!" else "Not this time",
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "${result.correct} of ${result.total} correct · pass mark ${paper.passPercent}%",
            style = IOS.typography.subheadline,
            color = colors.textSecondary
        )

        Spacer(Modifier.height(spacing.lg))
        IOSButton(
            text = if (passed) "Done" else "Retake",
            onClick = if (passed) onDone else onRetake,
            modifier = Modifier.fillMaxWidth()
        )
        if (passed) {
            Spacer(Modifier.height(spacing.xs))
            IOSButton(
                text = "Retake anyway",
                onClick = onRetake,
                variant = IOSButtonVariant.GHOST,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
