package com.germanflow.app.data.content.models

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The split curriculum schema (v2) — see curriculum-data repo README.
 *
 * manifest.json            → chapters[] (index files + versions)
 * chapter_NN/index.json    → sections[] + vocab/exam file refs
 * chapter_NN/sN_*.json     → blocks[]   (an ordered list of typed content blocks)
 * chapter_NN/vocab.json    → full Stimmung-style word cards
 * chapter_NN/exam.json     → blocks[]   (Goethe simulation + saveable concepts)
 *
 * ## Blocks (v2)
 *
 * A section is no longer a fixed set of named slots — it is **one ordered
 * array** whose order *is* the screen order. Each element declares a family
 * in `type` and a flavour in `variant`:
 *
 * ```json
 * { "type": "NOTE", "variant": "CULTURE", "id": "b2", "title": "…", "bodyEnglish": "…" }
 * ```
 *
 * - Array order drives UI order (author reorders blocks = lesson reorders).
 * - A family may repeat any number of times (two NOTEs = two pages).
 * - `variant` is a plain string, so adding a *flavour* is a JSON edit only;
 *   adding a *family* needs a renderer, hence a schemaVersion bump.
 *
 * Forward compatibility: an unrecognised `type` decodes to [UnknownBlock]
 * and the renderer skips it instead of crashing. This is the same
 * degrade-gracefully rule that [SUPPORTED_SCHEMA_VERSION] applies to files.
 *
 * v1 → v2: the five fixed slots (`corePages`/`grammar`/`patterns`/
 * `writing`/`practice`) were replaced by `blocks`. A v1 file therefore
 * parses to an empty block array, so content and app must ship together.
 */

/** Highest schema version this build understands. */
const val SUPPORTED_SCHEMA_VERSION = 2

@Serializable
data class Manifest(
    val schemaVersion: Int = SUPPORTED_SCHEMA_VERSION,
    val contentVersion: Int,
    val lastUpdated: String = "",
    val remoteBaseUrl: String = "",
    val chapters: List<ChapterRef> = emptyList()
)

@Serializable
data class ChapterRef(
    val id: String,
    val number: Int,
    val title: String = "",
    val level: String = "A1",
    val indexFile: String,
    val version: Int = 1
)

@Serializable
data class ChapterIndex(
    val schemaVersion: Int = SUPPORTED_SCHEMA_VERSION,
    val chapterId: String,
    val number: Int,
    val level: String = "A1",
    val titleGerman: String,
    val titleEnglish: String,
    val descriptionEnglish: String = "",
    val sections: List<SectionRef> = emptyList(),
    val vocabFile: String = "vocab.json",
    val examFile: String = "exam.json"
)

@Serializable
data class SectionRef(
    val id: String,
    val title: String,
    val file: String,
    val version: Int = 1,
    val estimatedMin: Int = 8
)

/** One section = one ordered list of content blocks. */
@Serializable
data class Section(
    val schemaVersion: Int = SUPPORTED_SCHEMA_VERSION,
    val id: String,
    val title: String,
    val blocks: List<Block> = emptyList()
)

// ── Block system ──────────────────────────────────────────────────

/**
 * A single content block. Sealed, so the renderer's `when` is
 * compiler-checked; [type]/[variant] mirror what is in the JSON.
 *
 * Deserialization goes through [BlockSerializer], not the generated
 * sealed serializer, so an unknown family degrades to [UnknownBlock].
 */
@Serializable(with = BlockSerializer::class)
sealed interface Block {
    /** Unique within its file — also keys per-block answer state. */
    val id: String
    /** Family discriminator as written in JSON, e.g. `"NOTE"`. */
    val type: String
    /** Flavour within the family, e.g. `"CULTURE"`. Free-form by design. */
    val variant: String
}

/** Families. Adding one is a schema change (needs a renderer); adding a variant is not. */
object BlockType {
    const val NOTE = "NOTE"
    const val LESSON_PAGE = "LESSON_PAGE"
    const val EXAMPLES = "EXAMPLES"
    const val GRAMMAR = "GRAMMAR"
    const val PATTERN = "PATTERN"
    const val BREAKDOWN = "BREAKDOWN"
    const val VOCAB = "VOCAB"
    const val EXERCISE = "EXERCISE"
    const val WRITING = "WRITING"
    const val SUMMARY = "SUMMARY"
}

/**
 * A block whose `type` this build does not know. Never rendered — it only
 * exists so one forward-looking author field cannot blank a whole lesson.
 */
@Serializable
data class UnknownBlock(
    override val id: String = "",
    override val type: String = "?",
    override val variant: String = "",
    val reason: String = ""
) : Block

/** NOTE — one callout. `variant` picks the styling: TIP | USAGE | CULTURE | MISTAKE. */
@Serializable
data class NoteBlock(
    override val id: String = "",
    override val variant: String = "TIP",
    val title: String = "",
    val bodyEnglish: String = "",
    val bodyGerman: String = "",
    /**
     * Language-tagged body. Preferred over [bodyEnglish]/[bodyGerman] when
     * present; see [proseOf]. Empty on all pre-tag content.
     */
    val paragraphs: List<LangText> = emptyList()
) : Block {
    override val type: String = BlockType.NOTE
}

/**
 * LESSON_PAGE — a reading page. `variant`:
 * DIALOGUE | GRAMMAR | VOCAB | PRONUNCIATION | READING | ROLEPLAY.
 *
 * Content lives in [bodyGerman]/[bodyEnglish]. When [turns] is non-empty the
 * page renders turn-by-turn instead; ROLEPLAY reveals them on tap.
 */
@Serializable
data class LessonPageBlock(
    override val id: String = "",
    override val variant: String = "READING",
    val headline: String = "",
    val bodyGerman: String = "",
    val bodyEnglish: String = "",
    val vocabHighlight: List<VocabPair> = emptyList(),
    val turns: List<Turn> = emptyList(),
    /** Language-tagged body; preferred over [bodyGerman]/[bodyEnglish]. */
    val paragraphs: List<LangText> = emptyList()
) : Block {
    override val type: String = BlockType.LESSON_PAGE
}

@Serializable
data class Turn(
    val speaker: String = "",
    val german: String,
    val english: String = ""
)

/** EXAMPLES — a list of German/English pairs. `variant`: PHRASE_LIST | EXAMPLE_BOX. */
@Serializable
data class ExamplesBlock(
    override val id: String = "",
    override val variant: String = "EXAMPLE_BOX",
    val title: String = "",
    val items: List<VocabPair> = emptyList()
) : Block {
    override val type: String = BlockType.EXAMPLES
}

/** GRAMMAR — the rule plus an optional sentence builder. `variant`: RULE. */
@Serializable
data class GrammarBlock(
    override val id: String = "",
    override val variant: String = "RULE",
    val ruleHeadline: String = "",
    val explanationEnglish: String = "",
    val englishBridge: String = "",
    val targetSentenceGerman: String = "",
    val targetSentenceEnglish: String = "",
    /**
     * Language-tagged teaching text, preferred over [explanationEnglish].
     * This is the field whose legacy form mixed languages most: a grammar
     * explanation cannot be written without quoting the German it explains,
     * so `explanationEnglish` routinely held whole German sentences.
     */
    val paragraphs: List<LangText> = emptyList(),
    /**
     * Paradigm rows rendered as a two-column table (German | English):
     * conjugation charts ("ich bin" | "I am"), pronoun tables, article
     * grids. The teaching payload for a grammar page lives here — one
     * rule sentence cannot carry a conjugation.
     */
    val examples: List<VocabPair> = emptyList(),
    val builder: SentenceBuilder? = null
) : Block {
    override val type: String = BlockType.GRAMMAR
}

/** PATTERN — formula + substitution examples. `variant`: FORMULA. */
@Serializable
data class PatternBlock(
    override val id: String = "",
    override val variant: String = "FORMULA",
    val title: String = "",
    val formula: String = "",
    val explanationEnglish: String = "",
    val examples: List<VocabPair> = emptyList(),
    /** Language-tagged explanation; preferred over [explanationEnglish]. */
    val paragraphs: List<LangText> = emptyList()
) : Block {
    override val type: String = BlockType.PATTERN
}

/** BREAKDOWN — word-by-word gloss of one sentence. `variant`: WORD_BY_WORD. */
@Serializable
data class BreakdownBlock(
    override val id: String = "",
    override val variant: String = "WORD_BY_WORD",
    val sentenceGerman: String = "",
    val sentenceEnglish: String = "",
    val tokens: List<GlossToken> = emptyList()
) : Block {
    override val type: String = BlockType.BREAKDOWN
}

@Serializable
data class GlossToken(
    val token: String,
    val english: String
)

/**
 * VOCAB — pull cards from the chapter `vocab.json` into the lesson.
 * `variant`: CARD_SET. [wordIds] resolve against the bank; [words] is an
 * inline fallback for pairs that are not full cards.
 */
@Serializable
data class VocabBlock(
    override val id: String = "",
    override val variant: String = "CARD_SET",
    val title: String = "",
    val wordIds: List<String> = emptyList(),
    val words: List<VocabPair> = emptyList()
) : Block {
    override val type: String = BlockType.VOCAB
}

/**
 * EXERCISE — a graded task worth [points]. `variant` decides which payload
 * fields are meaningful (the validator enforces them):
 *
 * | variant           | reads                          |
 * |-------------------|--------------------------------|
 * | MULTIPLE_CHOICE   | [options], [correctIndex]      |
 * | FILL_BLANK        | [items]                        |
 * | MATCH             | [pairs]                        |
 * | REORDER           | [builder]                      |
 *
 * [concept] can ride on any variant, so "save concept" is type-agnostic.
 */
@Serializable
data class ExerciseBlock(
    override val id: String = "",
    override val variant: String = "MULTIPLE_CHOICE",
    val points: Int = 1,
    val prompt: String = "",
    val topic: String = "",
    val passage: String = "",
    val explanationEnglish: String = "",
    /**
     * Language-tagged question prose, preferred over [explanationEnglish].
     * [passage] and [prompt] stay as they are — a stimulus and a question
     * are single objects, not flowing prose, and each already has one
     * obvious language that the renderer picks a card for.
     */
    val paragraphs: List<LangText> = emptyList(),
    val options: List<String> = emptyList(),
    val correctIndex: Int = -1,
    val items: List<FillItem> = emptyList(),
    val pairs: List<VocabPair> = emptyList(),
    val builder: SentenceBuilder? = null,
    val concept: SavedConcept? = null
) : Block {
    override val type: String = BlockType.EXERCISE
}

@Serializable
data class FillItem(
    /** Contains `___` where the gap goes. */
    val sentence: String = "",
    /** Accepted answers; compared case-insensitively. */
    val answers: List<String> = emptyList(),
    val hint: String = ""
)

/** WRITING — build the sentence from a word pool (no typing). `variant`: WORD_POOL. */
@Serializable
data class WritingBlock(
    override val id: String = "",
    override val variant: String = "WORD_POOL",
    val promptEnglish: String = "",
    val solutionWords: List<String> = emptyList(),
    val wordPool: List<String> = emptyList()
) : Block {
    override val type: String = BlockType.WRITING
}

/** SUMMARY — recap cap. `variant`: RECAP. */
@Serializable
data class SummaryBlock(
    override val id: String = "",
    override val variant: String = "RECAP",
    val title: String = "Lesson summary",
    val bullets: List<String> = emptyList(),
    /**
     * Language-tagged recap, preferred over [bullets] when present.
     *
     * A recap that quotes German phrases ("Ask: Wie geht's? — Answer:
     * Danke, sehr gut") is the same mixing problem as everywhere else, so
     * tagged content renders through `Prose` instead. [bullets] remains for
     * pre-tag content and for a purely English recap, which needs no split.
     */
    val paragraphs: List<LangText> = emptyList()
) : Block {
    override val type: String = BlockType.SUMMARY
}

@Suppress("UNCHECKED_CAST")
private val BLOCK_SERIALIZERS: Map<String, KSerializer<Block>> = mapOf(
    BlockType.NOTE to (NoteBlock.serializer() as KSerializer<Block>),
    BlockType.LESSON_PAGE to (LessonPageBlock.serializer() as KSerializer<Block>),
    BlockType.EXAMPLES to (ExamplesBlock.serializer() as KSerializer<Block>),
    BlockType.GRAMMAR to (GrammarBlock.serializer() as KSerializer<Block>),
    BlockType.PATTERN to (PatternBlock.serializer() as KSerializer<Block>),
    BlockType.BREAKDOWN to (BreakdownBlock.serializer() as KSerializer<Block>),
    BlockType.VOCAB to (VocabBlock.serializer() as KSerializer<Block>),
    BlockType.EXERCISE to (ExerciseBlock.serializer() as KSerializer<Block>),
    BlockType.WRITING to (WritingBlock.serializer() as KSerializer<Block>),
    BlockType.SUMMARY to (SummaryBlock.serializer() as KSerializer<Block>)
)

/**
 * Tolerant `type` dispatcher. The generated sealed serializer would throw on
 * a family this build has never seen, failing the *entire* file; this one
 * degrades the single block to [UnknownBlock] and keeps the lesson readable.
 */
object BlockSerializer : KSerializer<Block> {

    override val descriptor: SerialDescriptor = JsonObject.serializer().descriptor

    override fun deserialize(decoder: Decoder): Block {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("Block requires a JSON decoder")
        val element = jsonDecoder.decodeJsonElement()
        val type = element.jsonObject["type"]?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
        val serializer = type?.let(BLOCK_SERIALIZERS::get)
            ?: return UnknownBlock(type = type ?: "?", reason = "unknown block type")

        return runCatching { jsonDecoder.json.decodeFromJsonElement(serializer, element) }
            .getOrElse {
                UnknownBlock(
                    type = type,
                    reason = (it as? SerializationException)?.message ?: "malformed $type block"
                )
            }
    }

    override fun serialize(encoder: Encoder, value: Block) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("Block requires a JSON encoder")
        val serializer = BLOCK_SERIALIZERS[value.type]
            ?: throw SerializationException("No serializer for block type '${value.type}'")
        val body = jsonEncoder.json.encodeToJsonElement(serializer, value).jsonObject
        jsonEncoder.encodeJsonElement(
            JsonObject(body + ("type" to JsonPrimitive(value.type)))
        )
    }
}

// ── Shared payload shapes ────────────────────────────────────────

@Serializable
data class VocabPair(
    val german: String,
    val english: String
)

/**
 * ONE paragraph, tagged with the language it is written in.
 *
 * WHY A TAG ON A *PARAGRAPH* — a `String` has no language, so before this
 * type existed the only way to write a German example inside an English
 * explanation was to concatenate the two into one field. The renderer then
 * had nothing to separate them with: an English card grew a German
 * sentence halfway down, and there was no way for the UI to know.
 *
 * `lang` is `"en"` or `"de"`. Anything else is treated as `"en"`, because
 * English is the app's chrome language and is the safe assumption for a
 * tag this build does not recognise.
 *
 * The rule this type exists to enforce: **a paragraph is single-language.**
 * German never shares a paragraph with English. Authors put them in
 * consecutive entries and the renderer routes each run to its own card —
 * see `Prose`/`EnglishCard`/`GermanCard`.
 *
 * Additive by design: blocks carry `paragraphs = emptyList()`, so content
 * written before this field still parses, and the legacy `*English`/
 * `*German` strings remain the fallback via [proseOf]. That is why no
 * `schemaVersion` bump is needed — see the skip rule in [SUPPORTED_SCHEMA_VERSION].
 */
@Serializable
data class LangText(
    val lang: String = "en",
    val text: String = ""
) {
    /** English unless the tag says otherwise in a way this build knows. */
    val isGerman: Boolean get() = lang.equals("de", ignoreCase = true)
}

/**
 * Resolve a block's prose, preferring tagged [paragraphs] and falling back
 * to the pre-tag legacy fields.
 *
 * Two shapes, because blocks come in two shapes:
 * - one field carries English and (optionally) a second carries German —
 *   `bodyEnglish` + `bodyGerman`;
 * - a single field that used to carry both languages at once —
 *   `explanationEnglish`, `bullets`, `passage`.
 *
 * For the second shape the legacy string is emitted as ONE English
 * paragraph. That is not a fix for old content — old content stays exactly
 * as mixed as it was, byte for byte, so nothing regresses — it is a landing
 * pad: old files render unchanged, new files supply `paragraphs` and never
 * hit this branch.
 *
 * Blank legacy fields contribute nothing, so a block with neither source
 * renders no prose at all rather than an empty card.
 *
 * Legacy strings are newline-delimited — that is how `bodyEnglish`,
 * `bodyGerman` and `explanationEnglish` have always carried paragraphs —
 * so each line becomes its own entry. That keeps the per-paragraph spacing
 * the renderers used to produce with `split("\n")`, rather than collapsing
 * a whole teaching passage into one Text.
 */
fun proseOf(
    paragraphs: List<LangText>,
    english: String = "",
    german: String = ""
): List<LangText> {
    if (paragraphs.isNotEmpty()) return paragraphs

    val out = ArrayList<LangText>(4)
    english.linesTo("en", out)
    german.linesTo("de", out)
    return out
}

/** One [LangText] per non-blank line of a legacy field. */
private fun String.linesTo(lang: String, out: MutableList<LangText>) {
    if (isBlank()) return
    split("\n")
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .forEach { out += LangText(lang, it) }
}

/**
 * Group a tagged run into maximal same-language stretches.
 *
 * `[en, de, en]` → `[[en], [de], [en]]`. Consecutive entries in one
 * language collapse into one card, so an explanation that steps between
 * languages reads as alternating cards rather than one striped paragraph.
 *
 * This is what makes ordering survive the split: the author writes the
 * teaching line and its German example in the order they should be read,
 * and the renderer keeps that order while still giving each language its
 * own surface.
 */
fun List<LangText>.runsByLanguage(): List<List<LangText>> {
    if (isEmpty()) return emptyList()
    val runs = ArrayList<List<LangText>>(4)
    var currentLang = ""
    var current = ArrayList<LangText>()
    forEach { p ->
        val key = if (p.isGerman) "de" else "en"
        if (key != currentLang && current.isNotEmpty()) {
            runs += current
            current = ArrayList()
        }
        currentLang = key
        current += p
    }
    if (current.isNotEmpty()) runs += current
    return runs
}

/** Word-order builder — shared by GRAMMAR and EXERCISE/REORDER. */
@Serializable
data class SentenceBuilder(
    val fixedPrefix: String = "",
    val solutionWords: List<String>,
    val wordPool: List<String>
)

// ── Chapter vocab bank ───────────────────────────────────────────

/** Chapter vocab bank — full Stimmung-style cards. */
@Serializable
data class VocabBank(
    val schemaVersion: Int = SUPPORTED_SCHEMA_VERSION,
    val chapterId: String,
    val words: List<VocabCard> = emptyList()
)

@Serializable
data class VocabCard(
    val id: String,
    val word: String,
    val partOfSpeech: PartOfSpeech,
    val level: String = "A1",
    val article: String? = null,          // der/die/das for nouns
    val gender: Gender? = null,
    val regular: Boolean? = null,         // verb regularity
    val plural: String? = null,
    val ipa: String = "",
    val meaningsEnglish: List<String> = emptyList(),
    val domainTags: List<String> = emptyList(),
    val definitionGerman: String = "",
    val exampleGerman: String = "",
    val exampleEnglish: String = "",
    val sectionIds: List<String> = emptyList()  // source sections in this chapter
)

@Serializable
enum class PartOfSpeech { NOUN, VERB, ADJECTIVE, PHRASE, OTHER }

@Serializable
enum class Gender { MASCULINE, FEMININE, NEUTER }

// ── Exam ─────────────────────────────────────────────────────────

/** Goethe-style chapter exam — the same block array as a section. */
@Serializable
data class ExamPaper(
    val schemaVersion: Int = SUPPORTED_SCHEMA_VERSION,
    val chapterId: String,
    val title: String = "",
    val timeLimitMin: Int = 15,
    val passPercent: Int = 70,
    val blocks: List<Block> = emptyList()
) {
    /** Blocks that are actually scored. */
    val exercises: List<ExerciseBlock>
        get() = blocks.filterIsInstance<ExerciseBlock>()
}

/** The "save concept" payload — revisable later from the concept book. */
@Serializable
data class SavedConcept(
    val title: String,
    val rule: String,
    val exampleGerman: String = "",
    val exampleEnglish: String = ""
)
