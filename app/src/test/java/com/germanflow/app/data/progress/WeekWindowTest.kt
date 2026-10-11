package com.germanflow.app.data.progress

import com.germanflow.app.data.db.StudyDayEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Home's week chart contract. A regression here means the chart lies:
 * skipped days disappear (compressing the week), the bars render in
 * DAO order (newest first) instead of chart order, or today falls out
 * of its own window.
 */
class WeekWindowTest {

    private val initials = listOf("M", "T", "W", "T", "F", "S", "S")

    /** 2026-10-05 is a Monday, so the window starts exactly one week back. */
    private val monday: LocalDate = LocalDate.of(2026, 10, 5)

    private fun row(date: String, minutes: Int, goalMet: Boolean = true) =
        StudyDayEntity(date = date, minutes = minutes, reviews = minutes * 2, goalMet = goalMet)

    @Test
    fun `window is always seven entries and un-studied days are zero filled`() {
        // Only two sessions in the week the DAO would return; the other
        // five days have no row at all.
        val rows = listOf(
            row("2026-10-06", 20),
            row("2026-10-09", 5, goalMet = false)
        )
        val week = buildWeekWindow(rows, LocalDate.of(2026, 10, 9), initials)

        assertEquals(7, week.size)
        // Days with a row keep their data...
        assertEquals(20, week[3].minutes)   // 2026-10-06
        assertTrue(week[3].goalMet)
        assertEquals(5, week[6].minutes)    // 2026-10-09
        assertFalse(week[6].goalMet)
        // ...and the five gaps are present, not skipped.
        val gaps = listOf(0, 1, 2, 4, 5)
        gaps.forEach { i ->
            assertEquals("gap $i must be zero-filled", 0, week[i].minutes)
            assertEquals(0, week[i].reviews)
            assertFalse(week[i].goalMet)
        }
    }

    @Test
    fun `today is the last entry and flagged even with no row yet`() {
        val week = buildWeekWindow(emptyList(), monday, initials)

        assertEquals(7, week.size)
        assertTrue(week.last().isToday)
        assertEquals("2026-10-05", week.last().date)
        assertEquals(0, week.last().minutes)
        assertTrue(week.dropLast(1).none { it.isToday })
    }

    @Test
    fun `dao desc order becomes chronological chart order`() {
        // The DAO returns newest first; the chart must not.
        val rows = listOf(row("2026-10-09", 30), row("2026-10-06", 10))
        val week = buildWeekWindow(rows, LocalDate.of(2026, 10, 9), initials)

        assertEquals(
            listOf(
                "2026-10-03", "2026-10-04", "2026-10-05", "2026-10-06",
                "2026-10-07", "2026-10-08", "2026-10-09"
            ),
            week.map { it.date }
        )
        assertEquals(listOf(0, 0, 0, 10, 0, 0, 30), week.map { it.minutes })
    }

    @Test
    fun `week spanning a month boundary keeps its calendar dates`() {
        val week = buildWeekWindow(emptyList(), monday, initials)

        assertEquals(
            listOf(
                "2026-09-29", "2026-09-30", "2026-10-01", "2026-10-02",
                "2026-10-03", "2026-10-04", "2026-10-05"
            ),
            week.map { it.date }
        )
    }

    @Test
    fun `leap day inside the window is a normal slot`() {
        // 2024-02-29 (Thursday) sits mid-window when today is 2024-03-01.
        val rows = listOf(row("2024-02-29", 45))
        val week = buildWeekWindow(rows, LocalDate.of(2024, 3, 1), initials)

        assertEquals(7, week.size)
        val leap = week.single { it.date == "2024-02-29" }
        assertEquals(45, leap.minutes)
        assertTrue(leap.goalMet)
        assertEquals("T", leap.dayLabel)      // Thursday
        // 2024-03-01 minus six days is Feb 24, not the 23rd — Feb has 29
        // days this year, and the window is exactly seven entries ending today.
        assertEquals("2024-02-24", week.first().date)  // Friday
    }

    @Test
    fun `today can itself be the leap day`() {
        val week = buildWeekWindow(emptyList(), LocalDate.of(2024, 2, 29), initials)

        assertTrue(week.last().isToday)
        assertEquals("2024-02-29", week.last().date)
        assertEquals("2024-02-23", week.first().date)
    }

    @Test
    fun `day labels follow monday-first weekday index of the string table`() {
        val week = buildWeekWindow(emptyList(), monday, initials)

        // 2026-10-05 is a Monday, so a TRAILING seven-day window ending
        // today runs Tuesday..Monday, not Mon..Sun. The label must follow
        // the real date, not the shape of the string table — this is the
        // assertion that would catch a chart starting on the wrong day.
        assertEquals(listOf("T", "W", "T", "F", "S", "S", "M"), week.map { it.dayLabel })
        assertEquals("T", week.first().dayLabel)  // Tuesday 2026-09-29
        assertEquals("M", week.last().dayLabel)   // Monday  2026-10-05
    }

    @Test
    fun `rows outside the window are ignored not stretched into it`() {
        // The DAO's LIMIT returns older rows when the week is sparse; they
        // must not pull the window open. One row lands inside the window,
        // one is far too old and one is tomorrow — the last two must vanish.
        val rows = listOf(
            row("2026-09-01", 60),   // older than the window
            row("2026-10-02", 40),   // inside it (Friday)
            row("2026-10-06", 10)    // tomorrow — outside it
        )
        val week = buildWeekWindow(rows, monday, initials)

        assertEquals(7, week.size)
        // 2026-10-02 is slot 3 (2026-09-29 is slot 0); no slot gained a
        // bar from a date the window does not contain.
        assertEquals(listOf(0, 0, 0, 40, 0, 0, 0), week.map { it.minutes })
    }
}
