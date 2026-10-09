package com.germanflow.app.data.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StreakLogicTest {

    private val today: LocalDate = LocalDate.of(2026, 10, 9)

    @Test
    fun `first ever study starts the streak at 1`() {
        assertEquals(1, StreakLogic.nextStreak(0, "", today))
        assertEquals(1, StreakLogic.nextStreak(0, null, today))
    }

    @Test
    fun `same day study does not inflate the streak`() {
        assertEquals(5, StreakLogic.nextStreak(5, "2026-10-09", today))
    }

    @Test
    fun `yesterday continues the streak`() {
        assertEquals(6, StreakLogic.nextStreak(5, "2026-10-08", today))
    }

    @Test
    fun `gap of two or more days resets to 1`() {
        assertEquals(1, StreakLogic.nextStreak(5, "2026-10-07", today))
        assertEquals(1, StreakLogic.nextStreak(100, "2026-01-01", today))
    }

    @Test
    fun `longest streak is monotonic`() {
        assertEquals(9, StreakLogic.nextLongest(9, 4))
        assertEquals(9, StreakLogic.nextLongest(3, 9))
    }

    @Test
    fun `goal met at or above threshold, and a zero goal always counts`() {
        assertTrue(StreakLogic.goalMet(15, 15))
        assertTrue(StreakLogic.goalMet(20, 15))
        assertFalse(StreakLogic.goalMet(14, 15))
        assertTrue(StreakLogic.goalMet(0, 0))
    }
}
