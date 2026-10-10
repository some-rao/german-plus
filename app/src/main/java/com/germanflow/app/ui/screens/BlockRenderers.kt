package com.germanflow.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.germanflow.app.data.content.models.Block
import com.germanflow.app.data.content.models.BreakdownBlock
import com.germanflow.app.data.content.models.ExamplesBlock
import com.germanflow.app.data.content.models.ExerciseBlock
import com.germanflow.app.data.content.models.GrammarBlock
import com.germanflow.app.data.content.models.LessonPageBlock
import com.germanflow.app.data.content.models.NoteBlock
import com.germanflow.app.data.content.models.PatternBlock
import com.germanflow.app.data.content.models.SummaryBlock
import com.germanflow.app.data.content.models.UnknownBlock
import com.germanflow.app.data.content.models.VocabBank
import com.germanflow.app.data.content.models.VocabBlock
import com.germanflow.app.data.content.models.WritingBlock
import com.germanflow.app.data.progress.ExerciseAnswer
import com.germanflow.app.data.progress.ExerciseGrader
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.theme.IOS

/**
 * The block dispatch table — one renderer per schema-v2 family.
 *
 * A section (or exam) is an ordered array of blocks, and this is the
 * single place that turns a block into UI. Adding a *flavour* inside an
 * existing family is a JSON edit handled by the styling helpers below;
 * adding a new *family* means a new branch here and a schemaVersion bump.
 *
 * Unknown families arrive as [UnknownBlock] and render nothing rather
 * than taking the lesson down with them.
 */
@Composable
fun BlockContent(
    block: Block,
    state: BlockState = BlockState(),
    onSet: (ExerciseAnswer) -> Unit = {},
    onCommit: (ExerciseAnswer) -> Unit = {},
    vocab: VocabBank? = null,
    exerciseNumber: Int = 0,
    exerciseTotal: Int = 0
) {
    when (block) {
        is NoteBlock -> NoteContent(block)
        is LessonPageBlock -> LessonPageContent(block)
        is ExamplesBlock -> ExamplesContent(block)
        is GrammarBlock -> GrammarContent(block)
        is PatternBlock -> PatternContent(block)
        is BreakdownBlock -> BreakdownContent(block)
        is VocabBlock -> VocabBlockContent(block, vocab)
        is ExerciseBlock -> ExerciseContent(
            block = block,
            state = state,
            onSet = onSet,
            onCommit = onCommit,
            number = exerciseNumber,
            total = exerciseTotal
        )
        is WritingBlock -> WritingContent(block)
        is SummaryBlock -> SummaryContent(block)
        is UnknownBlock -> Unit
    }
}

// ── NOTE ──────────────────────────────────────────────────────────

/** NOTE — one callout, styled by `variant`. Adding a flavour = JSON only. */
@Composable
private fun NoteContent(block: NoteBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val style = noteStyle(block.variant)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(style.tint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = style.glyph, style = IOS.typography.title)
        }
        Column {
            Text(
                text = style.label,
                style = IOS.typography.caption,
                color = colors.textTertiary
            )
            if (block.title.isNotBlank()) {
                Text(
                    text = block.title,
                    style = IOS.typography.headline,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (block.bodyEnglish.isNotBlank()) {
        Text(text = block.bodyEnglish, style = IOS.typography.body, color = colors.textPrimary)
    }
    if (block.bodyGerman.isNotBlank()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = block.bodyGerman,
                style = IOS.typography.title,
                color = style.tint,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private data class NoteStyle(val glyph: String, val label: String, val tint: Color)

private fun noteStyle(variant: String): NoteStyle = when (variant.uppercase()) {
    "USAGE" -> NoteStyle("📘", "Usage note", Color(0xFF5856D6))
    "CULTURE" -> NoteStyle("🏛", "Culture note", Color(0xFF007AFF))
    "MISTAKE" -> NoteStyle("⚠️", "Common mistake", Color(0xFFFF3B30))
    else -> NoteStyle("💡", "Tip", Color(0xFFFF9500))
}

// ── LESSON_PAGE ───────────────────────────────────────────────────

/**
 * LESSON_PAGE — a reading page. Renders [LessonPageBlock.turns]
 * turn-by-turn when present (ROLEPLAY reveals them on tap), otherwise the
 * flat German/English body.
 */
@Composable
private fun LessonPageContent(block: LessonPageBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val style = lessonStyle(block.variant)
    val isRoleplay = block.variant.equals("ROLEPLAY", ignoreCase = true)
    var shownTurns by remember(block.id) {
        mutableIntStateOf(if (isRoleplay) 1 else block.turns.size)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(style.tint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = style.glyph, style = IOS.typography.title)
        }
        Column {
            Text(text = style.label, style = IOS.typography.caption, color = colors.textTertiary)
            if (block.headline.isNotBlank()) {
                Text(
                    text = block.headline,
                    style = IOS.typography.headline,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (block.turns.isNotEmpty()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            block.turns.take(shownTurns).forEach { turn ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xs),
                    horizontalAlignment = if (turn.speaker.isBlank()) Alignment.Start else Alignment.Start
                ) {
                    if (turn.speaker.isNotBlank()) {
                        Text(
                            text = turn.speaker,
                            style = IOS.typography.caption,
                            color = colors.textTertiary
                        )
                    }
                    if (turn.german.isNotBlank()) {
                        Text(
                            text = turn.german,
                            style = IOS.typography.body,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (turn.english.isNotBlank()) {
                        Text(
                            text = turn.english,
                            style = IOS.typography.footnote,
                            color = colors.textSecondary
                        )
                    }
                }
            }
            if (shownTurns < block.turns.size) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(IOS.spacing.radiusSm))
                        .background(colors.fillTertiary.copy(alpha = 0.6f), RoundedCornerShape(IOS.spacing.radiusSm))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { shownTurns++ }
                        .padding(IOS.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Next line ›",
                        style = IOS.typography.footnote,
                        color = colors.accentBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    if (block.bodyEnglish.isNotBlank()) {
        Text(text = block.bodyEnglish, style = IOS.typography.body, color = colors.textPrimary)
    }
    if (block.bodyGerman.isNotBlank()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = block.bodyGerman,
                style = IOS.typography.title,
                color = colors.accentIndigo,
                fontWeight = FontWeight.Medium
            )
        }
    }

    if (block.vocabHighlight.isNotEmpty()) {
        PairListCard(block.vocabHighlight)
    }
}

private data class LessonStyle(val glyph: String, val label: String, val tint: Color)

private fun lessonStyle(variant: String): LessonStyle = when (variant.uppercase()) {
    "DIALOGUE" -> LessonStyle("💬", "Dialogue", Color(0xFF007AFF))
    "GRAMMAR" -> LessonStyle("📐", "Grammar", Color(0xFF5856D6))
    "VOCAB" -> LessonStyle("🔤", "Vocabulary", Color(0xFF007A5A))
    "PRONUNCIATION" -> LessonStyle("🔊", "Pronunciation", Color(0xFFFF9500))
    "ROLEPLAY" -> LessonStyle("🎭", "Roleplay", Color(0xFFAF52DE))
    else -> LessonStyle("📖", "Reading", Color(0xFF30B0C7))
}

// ── EXAMPLES ──────────────────────────────────────────────────────

/** EXAMPLES — a list of German/English pairs. */
@Composable
private fun ExamplesContent(block: ExamplesBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    if (block.title.isNotBlank()) {
        Text(
            text = block.title,
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
    } else {
        Text(
            text = if (block.variant.equals("PHRASE_LIST", true)) "Phrases" else "Examples",
            style = IOS.typography.caption,
            color = colors.textTertiary
        )
    }
    PairListCard(block.items)
}

@Composable
private fun PairListCard(items: List<com.germanflow.app.data.content.models.VocabPair>) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    if (items.isEmpty()) return

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        items.forEach { pair ->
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

// ── GRAMMAR ───────────────────────────────────────────────────────

/** GRAMMAR — the rule plus an optional sentence builder. */
@Composable
private fun GrammarContent(block: GrammarBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Text(
        text = block.ruleHeadline,
        style = IOS.typography.headline,
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold
    )
    if (block.explanationEnglish.isNotBlank()) {
        Text(text = block.explanationEnglish, style = IOS.typography.body, color = colors.textPrimary)
    }
    if (block.englishBridge.isNotBlank()) {
        CalloutBox(
            text = block.englishBridge,
            background = colors.accentIndigo.copy(alpha = 0.10f),
            label = "English bridge"
        )
    }

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        if (block.targetSentenceGerman.isNotBlank()) {
            Text(
                text = block.targetSentenceGerman,
                style = IOS.typography.title,
                color = colors.accentPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (block.targetSentenceEnglish.isNotBlank()) {
            Text(
                text = block.targetSentenceEnglish,
                style = IOS.typography.footnote,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = spacing.xxs)
            )
        }
        block.builder?.let { builder ->
            Spacer(Modifier.height(spacing.md))
            SentenceBuilder(
                solution = builder.solutionWords,
                wordPool = builder.wordPool,
                prefix = builder.fixedPrefix
            )
        }
    }
}

// ── PATTERN ───────────────────────────────────────────────────────

/** PATTERN — formula plus substitution examples. */
@Composable
private fun PatternContent(block: PatternBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    if (block.title.isNotBlank()) {
        Text(
            text = block.title,
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
    }
    IOSCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = block.formula,
            style = IOS.typography.title,
            color = colors.accentBlue,
            fontWeight = FontWeight.SemiBold
        )
        if (block.explanationEnglish.isNotBlank()) {
            Text(
                text = block.explanationEnglish,
                style = IOS.typography.footnote,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = spacing.xs)
            )
        }
    }
    block.examples.forEach { example ->
        Column(modifier = Modifier.padding(vertical = spacing.xxs)) {
            Text(
                text = example.german,
                style = IOS.typography.body,
                color = colors.textPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(text = example.english, style = IOS.typography.footnote, color = colors.textSecondary)
        }
    }
}

// ── BREAKDOWN ─────────────────────────────────────────────────────

/** BREAKDOWN — word-by-word gloss of one sentence. */
@Composable
private fun BreakdownContent(block: BreakdownBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Text(
        text = "Sentence breakdown",
        style = IOS.typography.caption,
        color = colors.textTertiary
    )
    IOSCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = block.sentenceGerman,
            style = IOS.typography.title,
            color = colors.accentPrimary,
            fontWeight = FontWeight.SemiBold
        )
        if (block.sentenceEnglish.isNotBlank()) {
            Text(
                text = block.sentenceEnglish,
                style = IOS.typography.footnote,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = spacing.xxs)
            )
        }

        if (block.tokens.isNotEmpty()) {
            Spacer(Modifier.height(spacing.md))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                block.tokens.forEach { token ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = token.token,
                            style = IOS.typography.body,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth(0.4f)
                        )
                        Text(
                            text = token.english,
                            style = IOS.typography.body,
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

// ── VOCAB ─────────────────────────────────────────────────────────

/** VOCAB — pull chapter cards into the lesson flow by id. */
@Composable
private fun VocabBlockContent(block: VocabBlock, vocab: VocabBank?) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    Text(
        text = block.title.ifBlank { "Vocabulary" },
        style = IOS.typography.headline,
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold
    )

    val cards = block.wordIds.mapNotNull { id -> vocab?.words?.find { it.id == id } }
    if (cards.isNotEmpty()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            cards.forEach { card ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = listOfNotNull(card.article, card.word).joinToString(" "),
                            style = IOS.typography.body,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (card.ipa.isNotBlank()) {
                            Text(text = card.ipa, style = IOS.typography.caption, color = colors.textTertiary)
                        }
                    }
                    Text(
                        text = card.meaningsEnglish.joinToString(", "),
                        style = IOS.typography.body,
                        color = colors.textSecondary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(start = spacing.md)
                    )
                }
            }
        }
    }
    if (block.words.isNotEmpty()) {
        PairListCard(block.words)
    }
}

// ── EXERCISE ──────────────────────────────────────────────────────

/** EXERCISE dispatch — `variant` decides both the UI and the grading. */
@Composable
private fun ExerciseContent(
    block: ExerciseBlock,
    state: BlockState,
    onSet: (ExerciseAnswer) -> Unit,
    onCommit: (ExerciseAnswer) -> Unit,
    number: Int,
    total: Int
) {
    when (block.variant.uppercase()) {
        "FILL_BLANK" -> FillBlankContent(block, state, onSet, onCommit)
        "MATCH" -> MatchContent(block, state, onSet, onCommit)
        "REORDER" -> ReorderContent(block, state, onCommit)
        else -> MultipleChoiceContent(block, state, onCommit, number, total)
    }
}

/** MULTIPLE_CHOICE — the original practice question. */
@Composable
private fun MultipleChoiceContent(
    block: ExerciseBlock,
    state: BlockState,
    onCommit: (ExerciseAnswer) -> Unit,
    number: Int,
    total: Int
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val selected = (state.answer as? ExerciseAnswer.Choice)?.index ?: -1
    val revealed = state.revealed
    val correct = selected == block.correctIndex

    if (total > 0) {
        Text(
            text = "Question $number of $total",
            style = IOS.typography.footnote,
            color = colors.textTertiary
        )
    }
    if (block.prompt.isNotBlank()) {
        Text(
            text = block.prompt,
            style = IOS.typography.title,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
    block.options.forEachIndexed { i, option ->
        val optionState = when {
            !revealed && i == selected -> OptionState.SELECTED
            revealed && i == block.correctIndex -> OptionState.CORRECT
            revealed && i == selected -> OptionState.WRONG
            revealed -> OptionState.DIMMED
            else -> OptionState.IDLE
        }
        OptionCard(text = option, state = optionState, index = i, onClick = {
            if (!revealed) onCommit(ExerciseAnswer.Choice(i))
        })
    }
    if (revealed && block.explanationEnglish.isNotBlank()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (correct) "Correct" else "Not quite",
                style = IOS.typography.footnote,
                color = if (correct) colors.accentPrimary else colors.accentDestructive,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = block.explanationEnglish,
                style = IOS.typography.body,
                color = colors.textPrimary,
                modifier = Modifier.padding(top = spacing.xxs)
            )
        }
    }
}

/** FILL_BLANK — type the missing word into each gap. */
@Composable
private fun FillBlankContent(
    block: ExerciseBlock,
    state: BlockState,
    onSet: (ExerciseAnswer) -> Unit,
    onCommit: (ExerciseAnswer) -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val values = (state.answer as? ExerciseAnswer.Typed)?.values
        ?: List(block.items.size) { "" }
    val revealed = state.revealed

    if (block.prompt.isNotBlank()) {
        Text(
            text = block.prompt,
            style = IOS.typography.title,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
    Text(
        text = "Type the missing word.",
        style = IOS.typography.footnote,
        color = colors.textTertiary
    )

    block.items.forEachIndexed { i, item ->
        val answer = values.getOrElse(i) { "" }
        val isRight = revealed && answer.trim().equals(item.answers.firstOrNull(), true)
        Column(modifier = Modifier.padding(bottom = spacing.sm)) {
            Text(
                text = item.sentence,
                style = IOS.typography.body,
                color = colors.textPrimary
            )
            Spacer(Modifier.height(spacing.xs))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(spacing.radiusSm))
                    .background(colors.fillTertiary.copy(alpha = 0.6f), RoundedCornerShape(spacing.radiusSm))
                    .padding(spacing.sm),
                contentAlignment = Alignment.CenterStart
            ) {
                if (answer.isEmpty()) {
                    Text(
                        text = "…",
                        style = IOS.typography.body,
                        color = colors.textTertiary
                    )
                }
                BasicTextField(
                    value = answer,
                    onValueChange = { next ->
                        if (!revealed) {
                            val updated = values.toMutableList().apply {
                                while (size <= i) add("")
                                this[i] = next
                            }
                            onSet(ExerciseAnswer.Typed(updated))
                        }
                    },
                    enabled = !revealed,
                    singleLine = true,
                    textStyle = IOS.typography.body.copy(
                        color = if (revealed) {
                            if (isRight) colors.accentPrimary else colors.accentDestructive
                        } else colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (revealed) {
                Text(
                    text = if (isRight) "✓ ${item.answers.first()}" else "Answer: ${item.answers.joinToString(" / ")}",
                    style = IOS.typography.footnote,
                    color = if (isRight) colors.accentPrimary else colors.accentBlue,
                    modifier = Modifier.padding(top = spacing.xxs)
                )
            } else if (item.hint.isNotBlank()) {
                Text(
                    text = item.hint,
                    style = IOS.typography.caption,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(top = spacing.xxs)
                )
            }
        }
    }

    if (!revealed) {
        IOSCard(
            interactive = true,
            onClick = { onCommit(ExerciseAnswer.Typed(values)) }
        ) {
            Text(
                text = "Check",
                style = IOS.typography.body,
                color = colors.accentBlue,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

/** MATCH — pair each German term with its English translation. */
@Composable
private fun MatchContent(
    block: ExerciseBlock,
    state: BlockState,
    onSet: (ExerciseAnswer) -> Unit,
    onCommit: (ExerciseAnswer) -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val pairs = block.pairs
    val revealed = state.revealed
    val assigned = (state.answer as? ExerciseAnswer.Matching)?.assigned
        ?: List(pairs.size) { -1 }

    if (block.prompt.isNotBlank()) {
        Text(
            text = block.prompt,
            style = IOS.typography.title,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
    Text(
        text = "Tap an English word, then tap the German word it belongs to.",
        style = IOS.typography.footnote,
        color = colors.textTertiary
    )

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        pairs.forEachIndexed { i, pair ->
            val chosen = assigned.getOrElse(i) { -1 }
            val right = revealed && chosen == i
            val wrong = revealed && chosen != i
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = pair.german,
                    style = IOS.typography.body,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth(0.42f)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(spacing.radiusSm))
                        .background(
                            when {
                                right -> colors.accentPrimary.copy(alpha = 0.12f)
                                wrong -> colors.accentDestructive.copy(alpha = 0.10f)
                                chosen >= 0 -> colors.fillTertiary
                                else -> colors.fillTertiary.copy(alpha = 0.4f)
                            },
                            RoundedCornerShape(spacing.radiusSm)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!revealed && chosen >= 0) {
                                val cleared = assigned.toMutableList().also { it[i] = -1 }
                                onSet(ExerciseAnswer.Matching(cleared))
                            }
                        }
                        .padding(spacing.sm)
                ) {
                    Text(
                        text = pairs.getOrNull(chosen)?.english
                            ?: if (revealed) pair.english else "—",
                        style = IOS.typography.body,
                        color = when {
                            right -> colors.accentPrimary
                            wrong -> colors.accentDestructive
                            else -> colors.textSecondary
                        },
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }

    if (!revealed) {
        val pool = remember(assigned) {
            val used = assigned.filter { it >= 0 }.toSet()
            pairs.indices.filter { it !in used }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            pool.forEach { pi ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(spacing.radiusSm))
                        .background(
                            colors.cardElevated,
                            RoundedCornerShape(spacing.radiusSm)
                        )
                        .border(
                            spacing.borderThin,
                            colors.accentBlue.copy(alpha = 0.35f),
                            RoundedCornerShape(spacing.radiusSm)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            val slot = assigned.indexOfFirst { it < 0 }
                            if (slot >= 0) {
                                val next = assigned.toMutableList().also { it[slot] = pi }
                                onSet(ExerciseAnswer.Matching(next))
                            }
                        }
                        .padding(horizontal = spacing.sm, vertical = spacing.xs)
                ) {
                    Text(
                        text = pairs[pi].english,
                        style = IOS.typography.body,
                        color = colors.accentBlue,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Spacer(Modifier.height(spacing.sm))
        IOSCard(
            interactive = true,
            onClick = { onCommit(ExerciseAnswer.Matching(assigned)) }
        ) {
            Text(
                text = "Check",
                style = IOS.typography.body,
                color = colors.accentBlue,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

/** REORDER — arrange the words into a sentence (shared with GRAMMAR's builder). */
@Composable
private fun ReorderContent(
    block: ExerciseBlock,
    state: BlockState,
    onCommit: (ExerciseAnswer) -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val builder = block.builder

    if (block.prompt.isNotBlank()) {
        Text(
            text = block.prompt,
            style = IOS.typography.title,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
    if (builder == null) {
        Text(
            text = "This exercise has no word list yet.",
            style = IOS.typography.footnote,
            color = colors.textTertiary
        )
        return
    }

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        SentenceBuilder(
            solution = builder.solutionWords,
            wordPool = builder.wordPool,
            prefix = builder.fixedPrefix,
            onSolved = { onCommit(ExerciseAnswer.Solved) }
        )
        if (state.revealed) {
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "✓ ${builder.solutionWords.joinToString(" ")}",
                style = IOS.typography.footnote,
                color = colors.accentPrimary
            )
        }
    }
}

// ── WRITING ───────────────────────────────────────────────────────

/** WRITING — build the sentence from a word pool (no typing). */
@Composable
private fun WritingContent(block: WritingBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        Text("Writing", style = IOS.typography.footnote, color = colors.textSecondary)
        if (block.promptEnglish.isNotBlank()) {
            Text(
                text = block.promptEnglish,
                style = IOS.typography.body,
                color = colors.textPrimary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = spacing.xs)
            )
        }
        Spacer(Modifier.height(spacing.md))
        SentenceBuilder(solution = block.solutionWords, wordPool = block.wordPool)
    }
}

// ── SUMMARY ───────────────────────────────────────────────────────

/** SUMMARY — recap cap. */
@Composable
private fun SummaryContent(block: SummaryBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = block.title.ifBlank { "Lesson summary" },
            style = IOS.typography.footnote,
            color = colors.textSecondary
        )
        block.bullets.forEachIndexed { i, bullet ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "${i + 1}",
                    style = IOS.typography.footnote,
                    color = colors.accentPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = bullet,
                    style = IOS.typography.body,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// ── Shared ────────────────────────────────────────────────────────

@Composable
fun CalloutBox(text: String, background: Color, label: String) {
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

/** Percentage helper shared by section and exam result screens. */
fun pointsPercent(earned: Int, total: Int): Int = ExerciseGrader.percent(earned, total)
