package com.germanflow.app.data.content

import com.germanflow.app.data.content.models.Block
import com.germanflow.app.data.content.models.BreakdownBlock
import com.germanflow.app.data.content.models.ChapterIndex
import com.germanflow.app.data.content.models.ExamPaper
import com.germanflow.app.data.content.models.ExerciseBlock
import com.germanflow.app.data.content.models.Gender
import com.germanflow.app.data.content.models.Manifest
import com.germanflow.app.data.content.models.NoteBlock
import com.germanflow.app.data.content.models.PartOfSpeech
import com.germanflow.app.data.content.models.Section
import com.germanflow.app.data.content.models.SummaryBlock
import com.germanflow.app.data.content.models.UnknownBlock
import com.germanflow.app.data.content.models.VocabBank
import com.germanflow.app.data.progress.ExerciseAnswer
import com.germanflow.app.data.progress.ExerciseGrader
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
            assertTrue("index must exist for ${ref.id}", File(assets.parentFile!!.parentFile!!, "assets/curriculum/${ref.indexFile}").exists())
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
            assertTrue("section must carry blocks", section.blocks.isNotEmpty())

            val ids = section.blocks.map { it.id }
            assertEquals("block ids must be unique in ${ref.id}", ids.size, ids.toSet().size)

            section.blocks.filterIsInstance<ExerciseBlock>().forEach { ex ->
                when (ex.variant) {
                    "MULTIPLE_CHOICE" -> assertTrue(
                        "mcq correctIndex in range for ${ex.id}",
                        ex.correctIndex in ex.options.indices
                    )
                    "FILL_BLANK" -> assertTrue("fill blank needs items for ${ex.id}", ex.items.isNotEmpty())
                    "MATCH" -> assertTrue("match needs pairs for ${ex.id}", ex.pairs.isNotEmpty())
                    "REORDER" -> assertNotNull("reorder needs a builder for ${ex.id}", ex.builder)
                }
                assertTrue("exercise points must be positive for ${ex.id}", ex.points > 0)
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
        assertTrue(paper.exercises.size >= 4)
        paper.exercises.filter { it.variant == "MULTIPLE_CHOICE" }.forEach { q ->
            assertTrue("correctIndex in range for ${q.id}", q.correctIndex in q.options.indices)
        }
        paper.exercises.forEach { q ->
            assertTrue("points must be positive on ${q.id}", q.points > 0)
            assertNotNull("concept block expected on ${q.id}", q.concept)
            assertTrue("concept rule required on ${q.id}", !q.concept!!.rule.isBlank())
        }
    }

    // ── Block system ────────────────────────────────────────────

    @Test
    fun `block type dispatches to its family`() {
        assertEquals(
            NoteBlock::class,
            decode("""{"type":"NOTE","variant":"CULTURE","id":"b1","title":"t"}""")::class
        )
        assertEquals(
            BreakdownBlock::class,
            decode("""{"type":"BREAKDOWN","id":"b2","sentenceGerman":"Ich"}""")::class
        )
        assertEquals(
            SummaryBlock::class,
            decode("""{"type":"SUMMARY","id":"b3","bullets":["a"]}""")::class
        )
    }

    @Test
    fun `unknown block type degrades instead of failing the file`() {
        val block = decode("""{"type":"HOLOGRAM","id":"b9"}""")
        assertTrue("unknown family must become UnknownBlock", block is UnknownBlock)
        assertEquals("HOLOGRAM", block.type)
    }

    @Test
    fun `malformed block degrades instead of failing the file`() {
        // options is required for a usable MCQ, but a wrong-typed field must
        // not take the whole section down with it.
        val block = decode("""{"type":"EXERCISE","id":"b4","points":"lots"}""")
        assertTrue(block is UnknownBlock)
    }

    @Test
    fun `unknown variant still deserializes as its family`() {
        val block = decode("""{"type":"NOTE","variant":"JOKE","id":"b5","title":"ha"}""")
        assertTrue("a new flavour must not break an old build", block is NoteBlock)
        assertEquals("JOKE", block.variant)
    }

    @Test
    fun `blocks round trip through the serializer`() {
        val original = decode("""{"type":"NOTE","variant":"TIP","id":"b6","title":"hi"}""")
        val encoded = json.encodeToString(Block.serializer(), original)
        val decoded = json.decodeFromString<Block>(encoded)
        assertEquals("NOTE", decoded.type)
        assertEquals("b6", decoded.id)
    }

    @Test
    fun `grader splits points evenly across fill blank items`() {
        val block = ExerciseBlock(
            id = "g1",
            variant = "FILL_BLANK",
            points = 4,
            items = listOf(
                com.germanflow.app.data.content.models.FillItem("Ich ___ Deutsch", listOf("lerne")),
                com.germanflow.app.data.content.models.FillItem("Er ___ Kaffee", listOf("trinkt")),
                com.germanflow.app.data.content.models.FillItem("Wir ___ gut", listOf("sprechen")),
                com.germanflow.app.data.content.models.FillItem("Sie ___ alt", listOf("ist"))
            )
        )
        assertEquals(0, ExerciseGrader.earned(block, null))
        assertEquals(
            "two of four right = half the points",
            2,
            ExerciseGrader.earned(block, ExerciseAnswer.Typed(listOf("lerne", " falsch", "sprechen", "x")))
        )
        assertEquals(
            "all four right = every point",
            4,
            ExerciseGrader.earned(block, ExerciseAnswer.Typed(listOf("lerne", "trinkt", "sprechen", "ist")))
        )
    }

    @Test
    fun `grader counts match pairs against the declared points`() {
        val block = ExerciseBlock(
            id = "g2",
            variant = "MATCH",
            points = 5,
            pairs = listOf(
                com.germanflow.app.data.content.models.VocabPair("der Kaffee", "coffee"),
                com.germanflow.app.data.content.models.VocabPair("das Brot", "bread"),
                com.germanflow.app.data.content.models.VocabPair("die Milch", "milk")
            )
        )
        // 0 matches its own slot, 2 matches its own slot -> 2 of 3 correct.
        assertEquals(
            "two of three correct",
            3,
            ExerciseGrader.earned(block, ExerciseAnswer.Matching(listOf(0, 2, 2)))
        )
        assertEquals(
            "nothing lined up",
            0,
            ExerciseGrader.earned(block, ExerciseAnswer.Matching(listOf(1, 2, 0)))
        )
        assertEquals(
            5,
            ExerciseGrader.earned(block, ExerciseAnswer.Matching(listOf(0, 1, 2)))
        )
    }

    private fun decode(raw: String): Block =
        json.decodeFromString<Block>(raw)
}
