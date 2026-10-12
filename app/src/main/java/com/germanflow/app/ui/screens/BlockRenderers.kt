package com.germanflow.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.germanflow.app.data.content.models.proseOf
import com.germanflow.app.data.progress.ExerciseAnswer
import com.germanflow.app.data.progress.ExerciseGrader
import com.germanflow.app.ui.components.EnglishCard
import com.germanflow.app.ui.components.GermanCard
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.Prose
import com.germanflow.app.ui.i18n.BlockStrings
import com.germanflow.app.ui.i18n.LocalStrings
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
        is LessonPageBlock -> LessonPageContent(block, vocab)
        is ExamplesBlock -> ExamplesContent(block, vocab)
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

/**
 * NOTE — one tinted callout card, styled by `variant`.
 *
 * Deliberately NOT a header plus loose paragraphs: usage and culture
 * notes read as "a bunch of lines of text" when they are not visually
 * contained. Everything the note owns lives inside one card — a tinted
 * header strip, the English body as short bullets, and the German
 * examples as tinted chips — so the eye sees one object, not four.
 */
@Composable
private fun NoteContent(block: NoteBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
    val style = noteStyle(block.variant, s.block)

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        // Header strip: glyph tile + label + title.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(style.tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = style.glyph, style = IOS.typography.title)
            }
            Column {
                Text(
                    text = style.label.uppercase(),
                    style = IOS.typography.tinyLabel,
                    color = style.tint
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

        // Tagged prose wins, and renders as *regions* rather than cards —
        // NOTE is already one surface (header, body and examples share it
        // by design), so elevating these would read as a card in a card.
        // The language treatment is identical either way.
        if (block.paragraphs.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            Prose(
                paragraphs = block.paragraphs,
                bulletStyle = true,
                elevated = false
            )
        }

        // English body: one bullet per line — authors write short lines,
        // the card keeps them scannable instead of a wall of prose.
        // Suppressed when the tagged prose above took over (see proseOf).
        val lines = if (block.paragraphs.isEmpty()) {
            block.bodyEnglish.split("\n").filter { it.isNotBlank() }
        } else {
            emptyList()
        }
        if (lines.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                lines.forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            style = IOS.typography.body,
                            color = style.tint,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = line,
                            style = IOS.typography.body,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // German examples: one tinted chip per line ("·"-separated segments
        // split too), so the German side reads as examples, not prose.
        val germanLines = if (block.paragraphs.isNotEmpty()) {
            emptyList()
        } else {
            block.bodyGerman
                .split("\n")
                .flatMap { it.split(" · ") }
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }
        if (germanLines.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                germanLines.forEach { line ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(spacing.radiusSm))
                            .background(style.tint.copy(alpha = 0.08f))
                            .padding(horizontal = spacing.sm, vertical = spacing.xs)
                    ) {
                        Text(
                            text = line,
                            style = IOS.typography.body,
                            color = style.tint,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

private data class NoteStyle(val glyph: String, val label: String, val tint: Color)

/**
 * Labels come from the chrome string table rather than being baked in:
 * the variant is content, but "Usage note" is UI chrome and has to follow
 * the app language, not the lesson JSON.
 */
private fun noteStyle(variant: String, strings: BlockStrings): NoteStyle = when (variant.uppercase()) {
    "USAGE" -> NoteStyle("📘", strings.noteUsage, Color(0xFF5856D6))
    "CULTURE" -> NoteStyle("🏛", strings.noteCulture, Color(0xFF007AFF))
    "MISTAKE" -> NoteStyle("⚠️", strings.noteMistake, Color(0xFFFF3B30))
    else -> NoteStyle("💡", strings.noteTip, Color(0xFFFF9500))
}

// ── LESSON_PAGE ───────────────────────────────────────────────────

/**
 * LESSON_PAGE — a reading page. Renders [LessonPageBlock.turns]
 * turn-by-turn when present (ROLEPLAY reveals them on tap), otherwise the
 * flat German/English body.
 */
@Composable
private fun LessonPageContent(block: LessonPageBlock, vocab: VocabBank? = null) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
    val style = lessonStyle(block.variant, s.block)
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
                        .background(colors.fillMid, RoundedCornerShape(IOS.spacing.radiusSm))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { shownTurns++ }
                        .padding(IOS.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = s.block.nextLine,
                        style = IOS.typography.footnote,
                        color = colors.accentBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    // The page's two languages are two surfaces, never one paragraph.
    // Tagged prose wins outright; otherwise the legacy pair is tagged on
    // the way in (see proseOf) so both routes land on the same cards.
    if (block.paragraphs.isNotEmpty() ||
        block.bodyEnglish.isNotBlank() ||
        block.bodyGerman.isNotBlank()
    ) {
        Prose(
            paragraphs = proseOf(
                paragraphs = block.paragraphs,
                english = block.bodyEnglish,
                german = block.bodyGerman
            )
        )
    }

    if (block.vocabHighlight.isNotEmpty()) {
        PairListCard(block.vocabHighlight, vocab)
    }
}

private data class LessonStyle(val glyph: String, val label: String, val tint: Color)

/** Flavour names are UI chrome (see [noteStyle]); the variant itself is content. */
private fun lessonStyle(variant: String, strings: BlockStrings): LessonStyle = when (variant.uppercase()) {
    "DIALOGUE" -> LessonStyle("💬", strings.lessonDialogue, Color(0xFF007AFF))
    "GRAMMAR" -> LessonStyle("📐", strings.lessonGrammar, Color(0xFF5856D6))
    "VOCAB" -> LessonStyle("🔤", strings.lessonVocab, Color(0xFF007A5A))
    "PRONUNCIATION" -> LessonStyle("🔊", strings.lessonPronunciation, Color(0xFFFF9500))
    "ROLEPLAY" -> LessonStyle("🎭", strings.lessonRoleplay, Color(0xFFAF52DE))
    else -> LessonStyle("📖", strings.lessonReading, Color(0xFF30B0C7))
}

// ── EXAMPLES ──────────────────────────────────────────────────────

/** EXAMPLES — a list of German/English pairs. */
@Composable
private fun ExamplesContent(block: ExamplesBlock, vocab: VocabBank? = null) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current

    if (block.title.isNotBlank()) {
        Text(
            text = block.title,
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
    } else {
        Text(
            text = if (block.variant.equals("PHRASE_LIST", true)) s.block.phrases else s.block.examples,
            style = IOS.typography.caption,
            color = colors.textTertiary
        )
    }
    PairListCard(block.items, vocab)
}

/**
 * The German/English two-column list, shared by EXAMPLES, LESSON_PAGE
 * highlights and inline VOCAB words.
 *
 * Both sides are weighted 1:1 — an unweighted side is measured at its
 * intrinsic width first, so a long English gloss ("kindergarten, nursery
 * school") used to squeeze the German column down to one character per
 * line, rendering the word vertically. When [vocab] is given, the chapter
 * card's IPA rides under the German term, so every pair can carry its
 * pronunciation.
 */
@Composable
private fun PairListCard(
    items: List<com.germanflow.app.data.content.models.VocabPair>,
    vocab: VocabBank? = null
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    if (items.isEmpty()) return

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        items.forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pair.german,
                        style = IOS.typography.body,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    pronunciationOf(pair.german, vocab)?.let { ipa ->
                        Text(
                            text = ipa,
                            style = IOS.typography.caption,
                            color = colors.textTertiary,
                            modifier = Modifier.padding(top = spacing.xxs)
                        )
                    }
                }
                Text(
                    text = pair.english,
                    style = IOS.typography.body,
                    color = colors.textSecondary,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = spacing.md)
                )
            }
        }
    }
}

/** Chapter-bank IPA for a pair's German side ("der Koffer" → /ˈkɔfɐ/). */
private fun pronunciationOf(german: String, vocab: VocabBank?): String? {
    val key = german.trim()
    if (key.isEmpty()) return null
    val card = vocab?.words?.firstOrNull { w ->
        w.word.equals(key, ignoreCase = true) ||
            listOfNotNull(w.article, w.word).joinToString(" ").equals(key, ignoreCase = true)
    }
    return card?.ipa?.takeIf { it.isNotBlank() }
}

// ── GRAMMAR ───────────────────────────────────────────────────────

/** GRAMMAR — the rule plus an optional sentence builder. */
@Composable
private fun GrammarContent(block: GrammarBlock) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current

    Text(
        text = block.ruleHeadline,
        style = IOS.typography.headline,
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold
    )
    // Teaching text, split by language. Grammar prose is where mixing was
    // worst: a rule cannot be explained without quoting the German it
    // explains, so `explanationEnglish` routinely held whole German
    // sentences with nothing marking the switch. Tagged runs alternate
    // cards; legacy lines keep one paragraph per line either way.
    Prose(
        paragraphs = proseOf(
            paragraphs = block.paragraphs,
            english = block.explanationEnglish
        )
    )
    if (block.englishBridge.isNotBlank()) {
        CalloutBox(
            text = block.englishBridge,
            background = colors.accentIndigo.copy(alpha = 0.10f),
            label = s.block.englishBridge
        )
    }

    // Paradigm table: "ich bin" | "I am" rows — conjugations, pronoun
    // charts, article tables. German left, English right.
    if (block.examples.isNotEmpty()) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            block.examples.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = row.german,
                        style = IOS.typography.body,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = row.english,
                        style = IOS.typography.body,
                        color = colors.textSecondary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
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
        // Tagged explanation splits by language as a region, not a card:
        // this sits inside the formula box, which is already a surface.
        if (block.paragraphs.isNotEmpty()) {
            Prose(
                paragraphs = block.paragraphs,
                modifier = Modifier.padding(top = spacing.xs),
                elevated = false
            )
        } else if (block.explanationEnglish.isNotBlank()) {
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
    val s = LocalStrings.current

    Text(
        text = s.block.sentenceBreakdown,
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
    val s = LocalStrings.current

    Text(
        text = block.title.ifBlank { s.block.vocabularyTitle },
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
                    // Weighted like the German side: an unweighted gloss is
                    // measured first at full intrinsic width and squeezes the
                    // German word down to vertical letters on narrow screens.
                    Text(
                        text = card.meaningsEnglish.joinToString(", "),
                        style = IOS.typography.body,
                        color = colors.textSecondary,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = spacing.md)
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
    val s = LocalStrings.current
    val selected = (state.answer as? ExerciseAnswer.Choice)?.index ?: -1
    val revealed = state.revealed
    val correct = selected == block.correctIndex

    if (total > 0) {
        Text(
            text = s.block.questionOf.format(number, total),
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
    if (revealed &&
        (block.paragraphs.isNotEmpty() || block.explanationEnglish.isNotBlank())
    ) {
        IOSCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (correct) s.block.correct else s.block.notQuite,
                style = IOS.typography.footnote,
                color = if (correct) colors.accentPrimary else colors.accentDestructive,
                fontWeight = FontWeight.SemiBold
            )
            if (block.paragraphs.isNotEmpty()) {
                // Regions, not cards: this feedback box is already a surface.
                Prose(
                    paragraphs = block.paragraphs,
                    modifier = Modifier.padding(top = spacing.xxs),
                    elevated = false
                )
            } else {
                Text(
                    text = block.explanationEnglish,
                    style = IOS.typography.body,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(top = spacing.xxs)
                )
            }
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
    val s = LocalStrings.current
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
        text = s.block.typeMissing,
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
                    .background(colors.fillMid, RoundedCornerShape(spacing.radiusSm))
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
                    // "✓ word" is a glyph plus lesson content; only the
                    // "Answer: …" caption carries chrome words.
                    text = if (isRight) {
                        "✓ ${item.answers.first()}"
                    } else {
                        s.block.answerLabel.format(item.answers.joinToString(" / "))
                    },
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
                text = s.block.check,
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MatchContent(
    block: ExerciseBlock,
    state: BlockState,
    onSet: (ExerciseAnswer) -> Unit,
    onCommit: (ExerciseAnswer) -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current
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
        text = s.block.matchHint,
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
                // Both sides are weighted so the pair always splits the row:
                // a fixed 42% column left long German compounds spilling into
                // the slot, while a fixed fraction starves them on a narrow
                // screen. Weights re-flow the split at every width.
                Text(
                    text = pair.german,
                    style = IOS.typography.body,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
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
                                else -> colors.fillSubtle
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
        // Same wrapping rule as the sentence builder's pool: a Row gave every
        // chip an equal share of one line and clipped the tail off the card,
        // hiding words the learner still had to place.
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically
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
                text = s.block.check,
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
    val s = LocalStrings.current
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
            text = s.block.noWordList,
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
            val solved = state.answer is ExerciseAnswer.Solved
            Text(
                // "✓ …" only for a real solve — a give-up shows the answer
                // plainly, without claiming the points it did not earn.
                text = if (solved) {
                    "✓ ${builder.solutionWords.joinToString(" ")}"
                } else {
                    builder.solutionWords.joinToString(" ")
                },
                style = IOS.typography.footnote,
                color = if (solved) colors.accentPrimary else colors.textSecondary
            )
        } else {
            // Give-up escape hatch: Continue stays locked until an attempt is
            // committed, so a stuck learner needs a way out that is not "keep
            // guessing forever". Gives up the points, unlocks the lesson.
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = s.block.showAnswer,
                style = IOS.typography.footnote,
                color = colors.accentBlue,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onCommit(ExerciseAnswer.Skipped) }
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
    val s = LocalStrings.current

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        Text(s.block.writing, style = IOS.typography.footnote, color = colors.textSecondary)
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
    val s = LocalStrings.current

    IOSCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = block.title.ifBlank { s.block.summaryTitle },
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

        // Tagged recap: German (or anything needing a language tag) sits
        // below the numbered English lines, on its own surface. `bullets`
        // stays the English-only numbered list — the two never overlap,
        // because a bullet is one language by construction.
        if (block.paragraphs.isNotEmpty()) {
            Prose(
                paragraphs = block.paragraphs,
                modifier = Modifier.padding(top = spacing.sm),
                elevated = false
            )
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
