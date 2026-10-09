package com.germanflow.app.data.progress

import com.germanflow.app.data.db.UserStateEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgesTest {

    private fun state(
        streak: Int = 0,
        reviews: Int = 0,
        minutes: Int = 0,
        exams: Int = 0
    ) = UserStateEntity(
        currentStreak = streak,
        longestStreak = streak,
        totalReviews = reviews,
        totalMinutes = minutes,
        examsPassed = exams
    )

    private fun unlocked(ids: Set<String>, state: UserStateEntity, sections: Int, exams: Int) =
        Badges.compute(state, sections, exams).filter { it.unlocked }.map { it.id }.toSet()

    @Test
    fun `fresh learner has nothing unlocked`() {
        val ids = unlocked(emptySet(), state(), sections = 0, exams = 0)
        assertTrue("expected no badges, got $ids", ids.isEmpty())
    }

    @Test
    fun `first lesson unlocks first steps only`() {
        val ids = unlocked(emptySet(), state(), sections = 1, exams = 0)
        assertTrue("first_lesson" in ids)
        assertTrue(ids.none { it.startsWith("streak") })
    }

    @Test
    fun `streak badges gate on longest streak not current`() {
        // currentStreak would be irrelevant here — Badges uses longestStreak
        val ids = unlocked(emptySet(), state(streak = 7), sections = 0, exams = 0)
        assertTrue("streak_3" in ids)
        assertTrue("streak_7" in ids)
        assertFalse("streak_30" in ids)
    }

    @Test
    fun `review and hour thresholds`() {
        val ids = unlocked(
            emptySet(),
            state(reviews = 120, minutes = 610),
            sections = 0,
            exams = 0
        )
        assertTrue("reviews_100" in ids)
        assertFalse("reviews_500" in ids)
        assertTrue("hours_10" in ids)
    }

    @Test
    fun `exam badge needs a passed exam`() {
        val passed = unlocked(emptySet(), state(exams = 1), sections = 0, exams = 1)
        assertTrue("exam_passed" in passed)

        val failed = unlocked(emptySet(), state(exams = 0), sections = 0, exams = 0)
        assertFalse("exam_passed" in failed)
    }
}
