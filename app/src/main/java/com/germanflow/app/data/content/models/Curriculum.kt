package com.germanflow.app.data.content.models

import kotlinx.serialization.Serializable

/**
 * The split curriculum schema (v1) — see curriculum-data repo README.
 *
 * manifest.json            → chapters[] (index files + versions)
 * chapter_NN/index.json    → sections[] + vocab/exam file refs
 * chapter_NN/sN_*.json     → corePages + grammar + patterns + writing + practice
 * chapter_NN/vocab.json    → full Stimmung-style word cards
 * chapter_NN/exam.json     → Goethe simulation + saveable concepts
 *
 * Every file carries schemaVersion so a future format bump degrades
 * gracefully (app skips the file) instead of crashing on old clients.
 */

/** Highest schema version this build understands. */
const val SUPPORTED_SCHEMA_VERSION = 1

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

/** One section = one module bundle (Core Learning + all practice modules). */
@Serializable
data class Section(
    val schemaVersion: Int = SUPPORTED_SCHEMA_VERSION,
    val id: String,
    val title: String,
    val corePages: List<CorePage> = emptyList(),
    val grammar: GrammarModule? = null,
    val patterns: List<PatternModule> = emptyList(),
    val writing: WritingModule? = null,
    val practice: List<PracticeQuestion> = emptyList()
)

/** A single read-only page in the swipeable Core Learning sequence. */
@Serializable
data class CorePage(
    val id: String,
    val kind: PageKind,
    val headline: String,
    val bodyGerman: String = "",
    val bodyEnglish: String = "",
    val vocabHighlight: List<VocabPair> = emptyList(),
    val culturalTip: String? = null
)

@Serializable
enum class PageKind { DIALOGUE, GRAMMAR, VOCAB, PRONUNCIATION, PATTERN, CULTURE }

@Serializable
data class VocabPair(
    val german: String,
    val english: String
)

/** Grammar module: explanation + interactive sentence builder. */
@Serializable
data class GrammarModule(
    val id: String = "grammar",
    val ruleHeadline: String,
    val explanationEnglish: String,
    val englishBridge: String = "",
    val commonMistake: String = "",
    val targetSentenceGerman: String,
    val targetSentenceEnglish: String,
    val builder: SentenceBuilder? = null
)

@Serializable
data class SentenceBuilder(
    val fixedPrefix: String = "",
    val solutionWords: List<String>,
    val wordPool: List<String>
)

/** Sentence pattern: formula + substitution examples. */
@Serializable
data class PatternModule(
    val id: String,
    val title: String,
    val formula: String,
    val explanationEnglish: String = "",
    val examples: List<VocabPair> = emptyList()
)

/** Writing module: build the sentence from a word pool (no typing). */
@Serializable
data class WritingModule(
    val id: String = "writing",
    val promptEnglish: String,
    val solutionWords: List<String>,
    val wordPool: List<String>
)

@Serializable
data class PracticeQuestion(
    val id: String,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanationEnglish: String = ""
)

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

/** Goethe-style chapter exam; each question can pin a concept. */
@Serializable
data class ExamPaper(
    val schemaVersion: Int = SUPPORTED_SCHEMA_VERSION,
    val chapterId: String,
    val title: String = "",
    val timeLimitMin: Int = 15,
    val passPercent: Int = 70,
    val questions: List<ExamQuestion> = emptyList()
)

@Serializable
data class ExamQuestion(
    val id: String,
    val topic: String = "",
    val passage: String = "",
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanationEnglish: String = "",
    val concept: SavedConcept? = null
)

/** The "save concept" payload — revisable later from the concept book. */
@Serializable
data class SavedConcept(
    val title: String,
    val rule: String,
    val exampleGerman: String = "",
    val exampleEnglish: String = ""
)
