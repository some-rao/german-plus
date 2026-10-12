package com.germanflow.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.germanflow.app.data.content.models.LangText
import com.germanflow.app.data.content.models.runsByLanguage
import com.germanflow.app.ui.theme.IOS

/**
 * The two prose surfaces — one per language.
 *
 * ## Why two components exist
 *
 * Before these, a block's prose went into a single `Text`: one string, one
 * typeface, one colour. The schema gave a paragraph no language, so an
 * English explanation containing a German example had nowhere to put the
 * German except *inside the English paragraph* — and the renderer had no
 * way to tell. The result is what a learner reads as a defect: German and
 * English running together mid-line with nothing marking the switch.
 *
 * These two make the language visible. English is the app's chrome
 * language, so its card is the quiet one — neutral surface, body type, no
 * label: it reads as "the explanation". German is the language being
 * learned, so its card is deliberately different — indigo, one type step
 * up, heavier, and (when cards alternate) a `DEUTSCH` eyebrow — so a
 * switch of language is a switch of *surface*, never a change of colour
 * halfway down a line.
 *
 * ## The rule they enforce
 *
 * **A card holds exactly one language.** There is no API here for mixing:
 * `EnglishCard` takes English, `GermanCard` takes German, and [Prose] is
 * the only thing that decides which is which, from the `lang` tag the
 * author wrote. A paragraph that wanted to be both cannot be expressed.
 *
 * ## `elevated`
 *
 * `false` drops the outer [IOSCard] and renders the same content as a
 * styled region, for blocks that already live inside a card (NOTE draws
 * its header, body and examples into one surface by design — a card
 * nested in it would read as a card in a card). The language treatment is
 * unchanged either way, so a German block looks German whether or not it
 * is wrapped.
 */

// ── English ───────────────────────────────────────────────────────

/**
 * English teaching prose — explanation, context, the part written in the
 * learner's own language.
 *
 * @param bulletStyle renders each paragraph as a bullet rather than a
 * wrapped block, for recap-style lines that are scannable points. Only
 * English gets it: a bullet list is an English reading convention, and the
 * German card's job is to look like German content, not like a list.
 * @param headline optional headline, drawn above the prose.
 * @param elevated wraps in [IOSCard]. See the class KDoc.
 */
@Composable
fun EnglishCard(
    paragraphs: List<String>,
    modifier: Modifier = Modifier,
    headline: String = "",
    bulletStyle: Boolean = false,
    elevated: Boolean = true
) {
    if (paragraphs.isEmpty() && headline.isBlank()) return

    val colors = IOS.colors
    val spacing = IOS.spacing

    val body: @Composable () -> Unit = {
        if (headline.isNotBlank()) {
            Text(
                text = headline,
                style = IOS.typography.headline,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold
            )
            if (paragraphs.isNotEmpty()) Spacer(Modifier.height(spacing.sm))
        }

        when {
            paragraphs.isEmpty() -> Unit
            bulletStyle -> Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                paragraphs.forEach { BulletLine(it) }
            }
            else -> Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                paragraphs.forEach { para ->
                    Text(
                        // `{{de:…}}` marks are the only thing that can
                        // change colour inside this card — see LangMarks.
                        text = markedText(
                            raw = para,
                            base = IOS.typography.body,
                            baseColor = colors.textPrimary,
                            de = germanMark(colors.accentIndigo),
                            en = englishMark(colors.textPrimary)
                        ),
                        style = IOS.typography.body,
                        color = colors.textPrimary
                    )
                }
            }
        }
    }

    if (elevated) {
        IOSCard(modifier = modifier.fillMaxWidth()) { body() }
    } else {
        Column(modifier = modifier.fillMaxWidth()) { body() }
    }
}

// ── German ────────────────────────────────────────────────────────

/**
 * German content — the language being learned, on its own surface.
 *
 * Visually louder than [EnglishCard] on purpose: indigo rather than
 * neutral, one type step up, medium weight, inside a tinted well so the
 * block reads as one object. When a passage alternates languages the
 * learner sees two cards trading places rather than one paragraph changing
 * colour partway through.
 *
 * @param showLabel draws the `DEUTSCH` eyebrow. Off by default: a lone
 * German card is already unambiguous. [Prose] turns it on when cards
 * alternate and the eye needs to know which surface it is on.
 * @param headline optional headline, for a German heading.
 * @param elevated wraps in [IOSCard]. See the class KDoc.
 */
@Composable
fun GermanCard(
    paragraphs: List<String>,
    modifier: Modifier = Modifier,
    headline: String = "",
    showLabel: Boolean = false,
    elevated: Boolean = true
) {
    if (paragraphs.isEmpty() && headline.isBlank()) return

    val colors = IOS.colors
    val spacing = IOS.spacing

    val body: @Composable () -> Unit = {
        if (showLabel) {
            Text(
                text = "DEUTSCH",
                style = IOS.typography.tinyLabel,
                color = colors.accentIndigo
            )
            Spacer(Modifier.height(spacing.xxs))
        }

        if (headline.isNotBlank()) {
            Text(
                text = headline,
                style = IOS.typography.headline,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold
            )
            if (paragraphs.isNotEmpty()) Spacer(Modifier.height(spacing.sm))
        }

        // The well: tinted and rounded, so German always reads as one
        // contained object — the same containment the concept book and the
        // exam's save-concept box use for German examples.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(spacing.radiusSm))
                // fillMid, not accentIndigo.copy(alpha = …): copy() REPLACES
                // alpha, so an alpha-carrying token plus copy() silently
                // drops the transparency you asked for (Color.kt KDoc).
                .background(colors.fillMid, RoundedCornerShape(spacing.radiusSm))
                .padding(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            paragraphs.forEach { para ->
                Text(
                    // Same marks, opposite emphasis: the card is already
                    // German, so it is the {{en:…}} span that stands out —
                    // an English translation inside a German example.
                    text = markedText(
                        raw = para,
                        base = IOS.typography.title,
                        baseColor = colors.accentIndigo,
                        de = germanMark(colors.accentIndigo),
                        en = englishMark(colors.textPrimary)
                    ),
                    style = IOS.typography.title,
                    color = colors.accentIndigo,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    if (elevated) {
        IOSCard(modifier = modifier.fillMaxWidth()) { body() }
    } else {
        Column(modifier = modifier.fillMaxWidth()) { body() }
    }
}

// ── Routing ───────────────────────────────────────────────────────

/**
 * Render language-tagged paragraphs — one card per language run.
 *
 * Groups maximal same-language stretches (`[en, de, en]` → three cards)
 * and sends each to the card that owns that language. Reading order is
 * preserved — the author writes the teaching line and its German example
 * in the order they should be read, and that is the order they appear —
 * while the *surfaces* stay monolingual.
 *
 * Runs stack tightly ([IOS.spacing.sm] rather than the section's `md`) so
 * a multi-run explanation reads as one unit instead of several unrelated
 * cards.
 *
 * @param headline drawn once, on the first run, so a tagged block with a
 * heading does not repeat it on every card.
 * @param bulletStyle passed to [EnglishCard]; see there.
 * @param elevated passed through — use `false` inside an existing card.
 */
@Composable
fun Prose(
    paragraphs: List<LangText>,
    modifier: Modifier = Modifier,
    headline: String = "",
    bulletStyle: Boolean = false,
    elevated: Boolean = true
) {
    val runs = paragraphs.runsByLanguage()
    if (runs.isEmpty() && headline.isBlank()) return

    val spacing = IOS.spacing
    var isFirstRun = true

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        runs.forEach { run ->
            val lead = if (isFirstRun) headline else ""
            isFirstRun = false
            val texts = run.map { it.text }
            if (run.first().isGerman) {
                GermanCard(
                    paragraphs = texts,
                    headline = lead,
                    // Alternating surfaces need naming; a single German
                    // block does not, and a label there would be noise.
                    showLabel = runs.size > 1,
                    elevated = elevated
                )
            } else {
                EnglishCard(
                    paragraphs = texts,
                    headline = lead,
                    bulletStyle = bulletStyle,
                    elevated = elevated
                )
            }
        }
        if (isFirstRun && headline.isNotBlank()) {
            // Tagged list was empty but the block still had a heading.
            EnglishCard(paragraphs = emptyList(), headline = headline, elevated = elevated)
        }
    }
}

/** A single bullet line — same visual as the note card's body list. */
@Composable
private fun BulletLine(text: String) {
    val spacing = IOS.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "•",
            style = IOS.typography.body,
            color = IOS.colors.accentBlue,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = markedText(
                raw = text,
                base = IOS.typography.body,
                baseColor = IOS.colors.textPrimary,
                de = germanMark(IOS.colors.accentIndigo),
                en = englishMark(IOS.colors.textPrimary)
            ),
            style = IOS.typography.body,
            color = IOS.colors.textPrimary
        )
    }
}
