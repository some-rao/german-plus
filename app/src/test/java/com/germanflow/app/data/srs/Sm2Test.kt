package com.germanflow.app.data.srs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SM-2 scheduling contract. If these break, every user's review queue
 * changes silently — treat failures here as release blockers.
 */
class Sm2Test {

    private val fresh = SrsState()

    @Test
    fun `new card graduated with GOOD goes 1 day`() {
        val next = Sm2.schedule(fresh, Rating.GOOD)
        assertEquals(1, next.intervalDays)
        assertEquals(1, next.reps)
        assertEquals(2.5f, next.ease, 0.001f)
    }

    @Test
    fun `classic SM-2 progression 1 then 6 then times ease`() {
        var s = Sm2.schedule(fresh, Rating.GOOD)          // rep 1 → 1d
        assertEquals(1, s.intervalDays)
        s = Sm2.schedule(s, Rating.GOOD)                  // rep 2 → 6d
        assertEquals(6, s.intervalDays)
        s = Sm2.schedule(s, Rating.GOOD)                  // rep 3 → 6 × 2.5 = 15d
        assertEquals(15, s.intervalDays)
        s = Sm2.schedule(s, Rating.GOOD)                  // rep 4 → 15 × 2.5 = 38d (rounded)
        assertEquals(38, s.intervalDays)
    }

    @Test
    fun `AGAIN lapses - ease drops, reps reset, card due tomorrow`() {
        var s = Sm2.schedule(fresh, Rating.GOOD)
        s = Sm2.schedule(s, Rating.GOOD)
        val lapsed = Sm2.schedule(s, Rating.AGAIN)
        assertEquals(2.3f, lapsed.ease, 0.001f)   // 2.5 − 0.2
        assertEquals(0, lapsed.reps)
        assertEquals(1, lapsed.intervalDays)
        assertEquals(1, lapsed.lapses)
    }

    @Test
    fun `ease never falls below the 1-3 floor`() {
        var s = SrsState(ease = 1.35f, intervalDays = 9, reps = 4)
        repeat(10) { s = Sm2.schedule(s, Rating.AGAIN) }
        assertTrue("ease floored at 1.3, was ${s.ease}", s.ease >= Sm2.MIN_EASE)
        assertEquals(1.3f, s.ease, 0.001f)
    }

    @Test
    fun `EASY raises ease and graduates faster than GOOD`() {
        val easy = Sm2.schedule(fresh, Rating.EASY)
        assertEquals(4, easy.intervalDays)         // fast first graduation
        assertEquals(2.65f, easy.ease, 0.001f)     // 2.5 + 0.15
        val good = Sm2.schedule(fresh, Rating.GOOD)
        assertTrue(easy.intervalDays > good.intervalDays)
    }

    @Test
    fun `HARD grows slower than GOOD and trims ease slightly`() {
        var s = Sm2.schedule(fresh, Rating.GOOD)   // 1d
        s = Sm2.schedule(s, Rating.GOOD)           // 6d
        val hard = Sm2.schedule(s, Rating.HARD)    // 6×1.2=7.2→7, but min 7
        assertEquals(7, hard.intervalDays)
        assertEquals(2.35f, hard.ease, 0.001f)     // 2.5 − 0.15
    }

    @Test
    fun `dueAt adds interval days to now`() {
        val now = 1_700_000_000_000L
        val s = Sm2.schedule(fresh, Rating.GOOD)   // 1 day
        assertEquals(now + Sm2.DAY_MS, Sm2.dueAt(s, now))
    }
}
