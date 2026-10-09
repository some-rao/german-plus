package com.germanflow.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.germanflow.app.data.content.models.CorePage
import com.germanflow.app.data.content.models.PageKind
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.theme.IOS

/**
 * The section runner — one pushed full-screen flow per section:
 * core pages → grammar → patterns → writing → practice → done.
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
                Text(text = "Loading lesson…", style = IOS.typography.subheadline, color = colors.textSecondary)
            }

            is SectionUi.Error -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.gutter),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Couldn't load this lesson",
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
    val colors = IOS.colors
    val spacing = IOS.spacing
    val steps = ui.steps
    val step = steps.getOrNull(vm.stepIndex) ?: Step.Done
    var corePage by rememberSaveable(ui.section.id, steps.size) { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopBar(
            title = ui.section.title,
            onBack = onBack,
            trailing = {
                Text(
                    text = "~${ui.estimatedMin} min",
                    style = IOS.typography.footnote,
                    color = colors.textTertiary
                )
            }
        )
        SegmentedProgress(current = vm.stepIndex, total = steps.size)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            Spacer(Modifier.height(spacing.xs))
            when (step) {
                Step.Core -> {
                    val pages = ui.section.corePages
                    val page = pages.getOrNull(corePage) ?: return@Column
                    CorePageContent(page)
                }

                Step.Grammar -> ui.section.grammar?.let { GrammarContent(it) }

                is Step.Pattern -> ui.section.patterns.getOrNull(step.index)?.let { PatternContent(it) }

                Step.Writing -> ui.section.writing?.let { w ->
                    IOSCard {
                        Text("Writing", style = IOS.typography.footnote, color = colors.textSecondary)
                        Text(
                            text = w.promptEnglish,
                            style = IOS.typography.body,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = spacing.xs)
                        )
                        Spacer(Modifier.height(spacing.md))
                        SentenceBuilder(solution = w.solutionWords, wordPool = w.wordPool)
                    }
                }

                is Step.Practice -> {
                    val question = ui.section.practice.getOrNull(step.index) ?: return@Column
                    PracticeContent(
                        question = question,
                        number = step.index + 1,
                        total = ui.section.practice.size,
                        selected = vm.practiceAnswers?.getOrNull(step.index) ?: -1,
                        revealed = vm.practiceRevealed,
                        onSelect = { vm.selectPracticeAnswer(step.index, it) }
                    )
                }

                Step.Done -> DoneContent(
                    practicePercent = vm.practicePercent(),
                    wasDone = ui.wasDone,
                    wordCount = ui.vocab?.words?.count { card -> ui.section.id in card.sectionIds } ?: 0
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
            val atStart = vm.stepIndex == 0 && corePage == 0
            if (!atStart) {
                IOSButton(
                    text = "Back",
                    onClick = {
                        if (step == Step.Core && corePage > 0) corePage-- else vm.goBack()
                    },
                    variant = IOSButtonVariant.GHOST
                )
            }
            IOSButton(
                text = when {
                    step == Step.Done -> "Finish"
                    step == Step.Core && corePage < ui.section.corePages.lastIndex -> "Continue"
                    step is Step.Practice && !vm.practiceRevealed -> "Answer"
                    else -> "Continue"
                },
                enabled = step !is Step.Practice || vm.practiceRevealed,
                onClick = {
                    when {
                        step == Step.Core && corePage < ui.section.corePages.lastIndex -> corePage++
                        step == Step.Done -> vm.finish(onFinished)
                        else -> vm.goNext()
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CorePageContent(page: CorePage) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(pageKindTint(page.kind).copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = pageKindGlyph(page.kind), style = IOS.typography.title)
        }
        Column {
            Text(
                text = page.kind.name.lowercase().replaceFirstChar { it.uppercase() },
                style = IOS.typography.caption,
                color = colors.textTertiary
            )
            Text(
                text = page.headline,
                style = IOS.typography.headline,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (page.bodyEnglish.isNotBlank()) {
        Text(text = page.bodyEnglish, style = IOS.typography.body, color = colors.textPrimary)
    }

    if (page.bodyGerman.isNotBlank()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = page.bodyGerman,
                style = IOS.typography.title,
                color = colors.accentIndigo,
                fontWeight = FontWeight.Medium
            )
        }
    }

    if (page.vocabHighlight.isNotEmpty()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            page.vocabHighlight.forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = pair.german,
                        style = IOS.typography.body,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = pair.english,
                        style = IOS.typography.body,
                        color = colors.textSecondary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(start = spacing.md)
                    )
                }
            }
        }
    }

    page.culturalTip?.let { tip ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(spacing.radiusMd))
                .background(colors.accentAmber.copy(alpha = 0.10f), RoundedCornerShape(spacing.radiusMd))
                .padding(spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Text(text = "💡", style = IOS.typography.body)
            Text(
                text = tip,
                style = IOS.typography.footnote,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun GrammarContent(grammar: com.germanflow.app.data.content.models.GrammarModule) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Text(
        text = grammar.ruleHeadline,
        style = IOS.typography.headline,
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold
    )
    Text(text = grammar.explanationEnglish, style = IOS.typography.body, color = colors.textPrimary)

    if (grammar.englishBridge.isNotBlank()) {
        CalloutBox(
            text = grammar.englishBridge,
            background = colors.accentIndigo.copy(alpha = 0.10f),
            label = "English bridge"
        )
    }
    if (grammar.commonMistake.isNotBlank()) {
        CalloutBox(
            text = grammar.commonMistake,
            background = colors.accentDestructive.copy(alpha = 0.10f),
            label = "Common mistake"
        )
    }

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = grammar.targetSentenceGerman,
            style = IOS.typography.title,
            color = colors.accentPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = grammar.targetSentenceEnglish,
            style = IOS.typography.footnote,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = spacing.xxs)
        )
        grammar.builder?.let { builder ->
            Spacer(Modifier.height(spacing.md))
            SentenceBuilder(
                solution = builder.solutionWords,
                wordPool = builder.wordPool,
                prefix = builder.fixedPrefix
            )
        }
    }
}

@Composable
private fun PatternContent(pattern: com.germanflow.app.data.content.models.PatternModule) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Text(
        text = pattern.title,
        style = IOS.typography.headline,
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold
    )
    IOSCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = pattern.formula,
            style = IOS.typography.title,
            color = colors.accentBlue,
            fontWeight = FontWeight.SemiBold
        )
        if (pattern.explanationEnglish.isNotBlank()) {
            Text(
                text = pattern.explanationEnglish,
                style = IOS.typography.footnote,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = spacing.xs)
            )
        }
    }
    pattern.examples.forEach { example ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = spacing.xxs),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = example.german, style = IOS.typography.body, color = colors.textPrimary, fontWeight = FontWeight.Medium)
                Text(text = example.english, style = IOS.typography.footnote, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun PracticeContent(
    question: com.germanflow.app.data.content.models.PracticeQuestion,
    number: Int,
    total: Int,
    selected: Int,
    revealed: Boolean,
    onSelect: (Int) -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Text(
        text = "Question $number of $total",
        style = IOS.typography.footnote,
        color = colors.textTertiary
    )
    Text(
        text = question.prompt,
        style = IOS.typography.title,
        color = colors.textPrimary,
        fontWeight = FontWeight.SemiBold
    )
    question.options.forEachIndexed { i, option ->
        val state = when {
            !revealed && i == selected -> OptionState.SELECTED
            revealed && i == question.correctIndex -> OptionState.CORRECT
            revealed && i == selected -> OptionState.WRONG
            revealed -> OptionState.DIMMED
            else -> OptionState.IDLE
        }
        OptionCard(text = option, state = state, index = i, onClick = { onSelect(i) })
    }
    if (revealed && question.explanationEnglish.isNotBlank()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (selected == question.correctIndex) "Correct" else "Not quite",
                style = IOS.typography.footnote,
                color = if (selected == question.correctIndex) colors.accentPrimary else colors.accentDestructive,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = question.explanationEnglish,
                style = IOS.typography.body,
                color = colors.textPrimary,
                modifier = Modifier.padding(top = spacing.xxs)
            )
        }
    }
}

@Composable
private fun DoneContent(practicePercent: Int, wasDone: Boolean, wordCount: Int) {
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
            text = if (wasDone) "Lesson revisited" else "Lesson complete!",
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = if (wasDone) "Practice stays available any time." else "Progress saved — the next section is unlocked.",
            style = IOS.typography.subheadline,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
        )
        if (wordCount > 0) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "$practicePercent% practice · $wordCount words",
                style = IOS.typography.footnote,
                color = colors.textTertiary
            )
        }
    }
}

@Composable
private fun CalloutBox(text: String, background: androidx.compose.ui.graphics.Color, label: String) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(spacing.radiusMd))
            .background(background, RoundedCornerShape(spacing.radiusMd))
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs)
    ) {
        Text(text = label.uppercase(), style = IOS.typography.tinyLabel, color = colors.textSecondary)
        Text(text = text, style = IOS.typography.footnote, color = colors.textPrimary)
    }
}

private fun pageKindGlyph(kind: PageKind): String = when (kind) {
    PageKind.DIALOGUE -> "💬"
    PageKind.GRAMMAR -> "📐"
    PageKind.VOCAB -> "🔤"
    PageKind.PRONUNCIATION -> "🔊"
    PageKind.PATTERN -> "🧩"
    PageKind.CULTURE -> "🏛"
}

private fun pageKindTint(kind: PageKind): androidx.compose.ui.graphics.Color =
    when (kind) {
        PageKind.GRAMMAR, PageKind.PATTERN -> androidx.compose.ui.graphics.Color(0xFF5856D6)
        PageKind.PRONUNCIATION -> androidx.compose.ui.graphics.Color(0xFFFF9500)
        PageKind.CULTURE, PageKind.DIALOGUE -> androidx.compose.ui.graphics.Color(0xFF007AFF)
        PageKind.VOCAB -> androidx.compose.ui.graphics.Color(0xFF007A5A)
    }
