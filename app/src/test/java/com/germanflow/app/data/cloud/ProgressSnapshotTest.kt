package com.germanflow.app.data.cloud

import com.germanflow.app.core.AppResult
import com.germanflow.app.data.db.ChapterProgressEntity
import com.germanflow.app.data.db.SectionProgressEntity
import com.germanflow.app.data.db.SrsCardEntity
import com.germanflow.app.data.db.StudyDayEntity
import com.germanflow.app.data.db.UserStateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cloud backup codec contract. A regression here means backups silently
 * lose fields (or restores crash) — release blocker.
 */
class ProgressSnapshotTest {

    private fun sampleSnapshot() = ProgressSnapshot(
        uid = "abc123",
        savedAt = 1_700_000_000_000L,
        userState = UserStateEntity(
            currentStreak = 7,
            longestStreak = 12,
            lastStudyDate = "2026-10-09",
            totalMinutes = 340,
            totalReviews = 210,
            conceptsSaved = 3,
            examsPassed = 1
        ),
        chapters = listOf(ChapterProgressEntity("chapter_01", 1, "ACTIVE", 42L)),
        sections = listOf(
            SectionProgressEntity("chapter_01", "s1_begruessung", 0, "DONE", 4, 100, 43L),
            SectionProgressEntity("chapter_01", "s2_satzbau", 1, "ACTIVE", 2, 66, 0L)
        ),
        srsCards = listOf(
            SrsCardEntity(id = 9L, chapterId = "chapter_01", wordId = "w_stadt",
                ease = 2.65f, intervalDays = 6, reps = 2, lapses = 1, dueAt = 123L),
            SrsCardEntity(id = 10L, chapterId = "chapter_01", wordId = "w_name")
        ),
        studyDays = listOf(StudyDayEntity("2026-10-09", 15, 20, true)),
        examAttempts = emptyList(),
        concepts = emptyList()
    )

    @Test
    fun `round trip preserves every field`() {
        val original = sampleSnapshot()
        val decoded = ProgressSnapshot.decode(original.encode())
        assertTrue(decoded is AppResult.Success)
        assertEquals(original, (decoded as AppResult.Success).data)
    }

    @Test
    fun `future snapshot version is rejected not crashed`() {
        val raw = sampleSnapshot().encode().replace(
            "\"version\":1",
            "\"version\":99"
        )
        val result = ProgressSnapshot.decode(raw)
        assertTrue("future version must fail typed", result is AppResult.Failure)
    }

    @Test
    fun `unknown fields from a newer app are ignored`() {
        val raw = sampleSnapshot().encode()
            .insertBeforeLastBrace(",\"someFutureField\":{\"nested\":true}")
        val result = ProgressSnapshot.decode(raw)
        assertTrue("forward-compat decode must succeed", result is AppResult.Success)
    }

    @Test
    fun `garbage input is a typed parse failure`() {
        val result = ProgressSnapshot.decode("{not json")
        assertTrue(result is AppResult.Failure)
    }

    @Test
    fun `srs scheduling state survives backup`() {
        val decoded = ProgressSnapshot.decode(sampleSnapshot().encode())
        val card = (decoded as AppResult.Success).data.srsCards.first { it.wordId == "w_stadt" }
        assertEquals(2.65f, card.ease, 0.001f)
        assertEquals(6, card.intervalDays)
        assertEquals(2, card.reps)
        assertEquals(1, card.lapses)
    }

    private fun String.insertBeforeLastBrace(suffix: String): String {
        val idx = lastIndexOf('}')
        return substring(0, idx) + suffix + substring(idx)
    }
}
