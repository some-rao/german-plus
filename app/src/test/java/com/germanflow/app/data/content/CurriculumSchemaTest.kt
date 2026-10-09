package com.germanflow.app.data.content

import com.germanflow.app.data.content.models.ChapterIndex
import com.germanflow.app.data.content.models.ExamPaper
import com.germanflow.app.data.content.models.Gender
import com.germanflow.app.data.content.models.Manifest
import com.germanflow.app.data.content.models.PartOfSpeech
import com.germanflow.app.data.content.models.Section
import com.germanflow.app.data.content.models.VocabBank
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Schema guard for bundled curriculum assets — the JVM twin of
 * tools/curriculum/validate.py. If a content edit breaks the Kotlin
 * models, this fails at build time, not on a user's phone.
 *
 * Reads the asset files directly from the source tree (unit tests run
 * against the module directory).
 */
class CurriculumSchemaTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val assets = File("src/main/assets/curriculum")

    private fun read(rel: String): String =
        File(assets, rel).readText()

    @Test
    fun `manifest parses and points at an existing index`() {
        val manifest = json.decodeFromString<Manifest>(read("manifest.json"))
        assertTrue(manifest.contentVersion >= 1)
        assertTrue(manifest.chapters.isNotEmpty())
        manifest.chapters.forEach { ref ->
            assertTrue("index must exist for ${ref.id}", File(assets.parentFile.parentFile, "assets/curriculum/${ref.indexFile}").exists())
        }
    }

    @Test
    fun `chapter one index parses with valid section refs`() {
        val index = json.decodeFromString<ChapterIndex>(read("chapter_01/index.json"))
        assertEquals("chapter_01", index.chapterId)
        assertTrue(index.sections.isNotEmpty())
        index.sections.forEach { ref ->
            val section = json.decodeFromString<Section>(read("chapter_01/${ref.file}"))
            assertEquals("section file id must match its index ref", ref.id, section.id)
            assertTrue(section.corePages.isNotEmpty())
            section.practice.forEach { q ->
                assertTrue(
                    "practice correctIndex in range for ${q.id}",
                    q.correctIndex in q.options.indices
                )
            }
            section.writing?.let { w ->
                assertTrue(
                    "writing solution words ⊆ pool",
                    w.solutionWords.all { it in w.wordPool }
                )
            }
        }
    }

    @Test
    fun `vocab bank parses with full card fields`() {
        val bank = json.decodeFromString<VocabBank>(read("chapter_01/vocab.json"))
        assertEquals("chapter_01", bank.chapterId)
        assertTrue(bank.words.isNotEmpty())
        val ids = bank.words.map { it.id }
        assertEquals("word ids must be unique", ids.size, ids.toSet().size)
        bank.words.forEach { card ->
            assertTrue("ipa required for ${card.id}", card.ipa.isNotBlank())
            assertTrue("meanings required for ${card.id}", card.meaningsEnglish.isNotEmpty())
            if (card.partOfSpeech == PartOfSpeech.NOUN) {
                assertNotNull("article required for noun ${card.id}", card.article)
                assertNotNull("gender required for noun ${card.id}", card.gender)
            }
        }
        // The signature card from the user's Stimmung spec must exist.
        val stimmung = bank.words.find { it.word == "Stadt" }
        assertNotNull("Stadt card (spec example) must exist", stimmung)
        assertEquals(Gender.FEMININE, stimmung?.gender)
    }

    @Test
    fun `exam paper parses with in-range answers and concepts`() {
        val paper = json.decodeFromString<ExamPaper>(read("chapter_01/exam.json"))
        assertEquals("chapter_01", paper.chapterId)
        assertTrue(paper.questions.size >= 4)
        paper.questions.forEach { q ->
            assertTrue("correctIndex in range for ${q.id}", q.correctIndex in q.options.indices)
            assertNotNull("concept block expected on ${q.id}", q.concept)
            assertTrue("concept rule required on ${q.id}", !q.concept!!.rule.isBlank())
        }
    }
}
