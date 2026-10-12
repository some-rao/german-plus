package com.germanflow.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Inline language marks: `{{de:…}}` and `{{en:…}}`.
 *
 * ## Why marks exist instead of detection
 *
 * The alternative to a mark is a language *detector* — a heuristic that
 * guesses whether a run of characters is German, so it can style it. That
 * guess is wrong at exactly the interesting edges: `Herr Hansen`, `der
 * Name`, a quoted term, a name that happens to be German. It also answers
 * the wrong question. The author already knows which fragment is German;
 * asking a heuristic to re-derive it throws away a fact we had.
 *
 * So the author states it. The tag **is** the fact. This file does no
 * guessing at all — it only reads what was written, which is also all a
 * validator can honestly check: that the marks are balanced, known and
 * non-empty.
 *
 * ## Two mechanisms, deliberately separate
 *
 * - a paragraph's `lang` decides which **card** it renders in
 *   ([EnglishCard] / [GermanCard]) — the surface, the thing you read as
 *   "the English part";
 * - a `{{de:…}}` span decides how a **fragment** inside that card looks —
 *   a quoted term, an example, a gloss.
 *
 * They answer different questions and neither needs the other. A whole
 * German sentence does not belong in an English paragraph even marked, so
 * it gets its own `lang: de` entry; a quoted word does not deserve its own
 * card, so it stays where the author put it and is drawn in German
 * styling. See `tools/content/GUIDE.md` §2.
 */

/** One stretch of paragraph text, with the mark that produced it (if any). */
data class MarkedRun(
    val text: String,
    /** `"de"`, `"en"`, or `null` for ordinary unmarked text. */
    val mark: String?
)

/**
 * Split a paragraph on `{{mark:…}}`.
 *
 * Regex is kept character-identical to `TAG_RE` in
 * `tools/content/build.py`, so the app and the validator agree on what a
 * mark is. Anything this does not match — an unterminated `{{`, an unknown
 * mark with a different shape — passes through as ordinary text: content
 * is never swallowed because of a typo.
 */
fun splitMarks(raw: String): List<MarkedRun> {
    val mark = Regex("""\{\{\s*([a-z]+)\s*:\s*(.*?)\s*\}\}""", RegexOption.DOT_MATCHES_ALL)
    if (!raw.contains("{{")) return listOf(MarkedRun(raw, null))

    val out = ArrayList<MarkedRun>(4)
    var cursor = 0
    for (m in mark.findAll(raw)) {
        if (m.range.first > cursor) {
            out += MarkedRun(raw.substring(cursor, m.range.first), null)
        }
        out += MarkedRun(m.groupValues[2], m.groupValues[1])
        cursor = m.range.last + 1
    }
    if (cursor < raw.length) out += MarkedRun(raw.substring(cursor), null)
    if (out.isEmpty()) out += MarkedRun(raw, null)
    return out
}

/**
 * Render a paragraph, drawing each mark in its own [SpanStyle].
 *
 * @param base applied to unmarked text and carried under every mark.
 * @param baseColor the card's body colour.
 * @param de the German styling — indigo and one step heavier, so a quoted
 * German fragment reads as a quote rather than as the colour changing for
 * no reason mid-sentence.
 * @param en the English styling inside a German card: back to the plain
 * body colour, so a translation embedded in a German example does not
 * disappear into the indigo.
 */
fun markedText(
    raw: String,
    base: TextStyle,
    baseColor: Color,
    de: SpanStyle,
    en: SpanStyle
): AnnotatedString = buildAnnotatedString {
    splitMarks(raw).forEach { run ->
        when (run.mark) {
            "de" -> withStyle(de) { append(run.text) }
            "en" -> withStyle(en) { append(run.text) }
            else -> append(run.text)
        }
    }
    if (length == 0) append(raw)
}

// ── The two span treatments ───────────────────────────────────────

/** Inside an English card: indigo, a touch heavier, no size change. */
internal fun germanMark(color: Color) = SpanStyle(
    color = color,
    fontWeight = FontWeight.Medium
)

/** Inside a German card: the English card's plain body treatment. */
internal fun englishMark(color: Color) = SpanStyle(
    color = color,
    fontWeight = FontWeight.Normal
)
