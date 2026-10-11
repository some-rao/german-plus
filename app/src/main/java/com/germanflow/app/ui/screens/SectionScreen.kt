package com.germanflow.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.germanflow.app.data.content.models.ExerciseBlock
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS

/**
 * The section runner — one pushed full-screen flow per section.
 *
 * Schema v2: the section is an ordered list of typed blocks and the array
 * order *is* the walk order, so this screen holds no opinion about what a
 * lesson contains. [BlockContent] turns each block into UI; blocks the
 * build does not recognise are skipped rather than crashing the lesson.
 *
 * WHY strings: chrome (buttons, loading/error and done-state copy) comes
 * from [LocalStrings] so English stays the app language; the section title
 * and every block are JSON learning content and stay as authored.
 */
@Composable
fun SectionScreen(
    chapterId: String,
    sectionId: String,
    onBack: () -> Unit,
    onFinished: () -> Unit
) {
    val container = LocalAppContainer.current
    val vm = rememberVM { SectionViewModel(container, chapterId, sectionId) }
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
            SectionUi.Loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(text = s.section.loading, style = IOS.typography.subheadline, color = colors.textSecondary)
            }

            is SectionUi.Error -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.gutter),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = s.section.loadError,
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

            is SectionUi.Loaded -> LoadedRunner(
                ui = ui,
                vm = vm,
                onBack = onBack,
                onFinished = onFinished
            )
        }
    }
}

@Composable
private fun LoadedRunner(
    ui: SectionUi.Loaded,
    vm: SectionViewModel,
    onBack: () -> Unit,
    onFinished: () -> Unit
) {
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing
    val section = ui.section
    val block = section.blocks.getOrNull(vm.stepIndex)
    val exercises = remember(section.blocks) { section.blocks.filterIsInstance<ExerciseBlock>() }
    val exerciseIndex = block?.let { b -> exercises.indexOfFirst { it.id == b.id } } ?: -1
    val state = block?.let { vm.blockState(it.id) } ?: BlockState()
    // Every exercise family requires a committed attempt before Continue
    // unlocks. MCQ used to be the only gated variant, so fill-blank, match
    // and reorder could be walked straight past and silently scored 0.
    val needsAttempt = block is ExerciseBlock && !state.revealed

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopBar(
            // Section titles are JSON learning content — never rewritten.
            title = section.title,
            onBack = onBack,
            trailing = {
                Text(
                    text = s.common.approxMin.format(ui.estimatedMin),
                    style = IOS.typography.footnote,
                    color = colors.textTertiary
                )
            }
        )
        SegmentedProgress(current = vm.stepIndex, total = vm.totalSteps)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            Spacer(Modifier.height(spacing.xs))
            if (block != null) {
                BlockContent(
                    block = block,
                    state = state,
                    onSet = { vm.setAnswer(block.id, it) },
                    onCommit = { vm.answer(block.id, it) },
                    vocab = ui.vocab,
                    exerciseNumber = exerciseIndex + 1,
                    exerciseTotal = exercises.size
                )
            } else {
                DoneContent(
                    practicePercent = vm.practicePercent(),
                    wasDone = ui.wasDone,
                    wordCount = ui.vocab?.words?.count { card -> section.id in card.sectionIds } ?: 0
                )
            }
            Spacer(Modifier.height(spacing.lg))
        }

        // Bottom controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.gutter, vertical = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (vm.stepIndex > 0) {
                IOSButton(
                    text = s.common.back,
                    onClick = vm::goBack,
                    variant = IOSButtonVariant.GHOST
                )
            }
            IOSButton(
                text = when {
                    vm.atDone -> s.common.finish
                    needsAttempt -> s.common.answer
                    else -> s.common.continueLabel
                },
                enabled = !needsAttempt,
                onClick = {
                    if (vm.atDone) vm.finish(onFinished) else vm.goNext()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DoneContent(practicePercent: Int, wasDone: Boolean, wordCount: Int) {
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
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
        Text(
            text = if (wasDone) s.section.lessonRevisited else s.section.lessonComplete,
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = if (wasDone) s.section.practiceAvailable else s.section.progressSaved,
            style = IOS.typography.subheadline,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
        )
        if (wordCount > 0) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = s.section.practiceSummary.format(practicePercent, wordCount),
                style = IOS.typography.footnote,
                color = colors.textTertiary
            )
        }
    }
}
