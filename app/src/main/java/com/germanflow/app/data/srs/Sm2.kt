package com.germanflow.app.data.srs

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * SM-2 spaced repetition (SuperMemo 2) — pure logic, zero Android
 * imports so it can be unit-tested on the JVM.
 *
 * Ratings map to SuperMemo quality:
 *   AGAIN = 1 (lapse), HARD = 3, GOOD = 4, EASY = 5
 *
 * Scheduling rules (documented variant of classic SM-2):
 *   AGAIN  → ease −0.20 (floor 1.3), reps reset, interval 1 day
 *   HARD   → ease −0.15, interval grows slowly (prev + 1 at minimum)
 *   GOOD   → classic: 1d, 6d, then prev × ease
 *   EASY   → ease +0.15, faster graduation: 4d first, then prev × ease × 1.3
 *
 * Interval is in whole days; the caller converts to a due timestamp.
 */
enum class Rating { AGAIN, HARD, GOOD, EASY }

/** Mutable scheduling state as stored in SrsCardEntity. */
data class SrsState(
    val ease: Float = 2.5f,
    val intervalDays: Int = 0,
    val reps: Int = 0,
    val lapses: Int = 0
)

object Sm2 {
    const val MIN_EASE = 1.3f
    const val DEFAULT_EASE = 2.5f

    /** Compute the next state after one review. */
    fun schedule(state: SrsState, rating: Rating): SrsState = when (rating) {
        Rating.AGAIN -> state.copy(
            ease = max(MIN_EASE, state.ease - 0.2f),
            intervalDays = 1,
            reps = 0,
            lapses = state.lapses + 1
        )

        Rating.HARD -> state.copy(
            ease = max(MIN_EASE, state.ease - 0.15f),
            intervalDays = if (state.reps == 0) 1 else max(state.intervalDays + 1, (state.intervalDays * 1.2f).roundToInt()),
            reps = state.reps + 1
        )

        Rating.GOOD -> state.copy(
            intervalDays = when (state.reps + 1) {
                1 -> 1
                2 -> 6
                else -> max(1, (state.intervalDays * state.ease).roundToInt())
            },
            reps = state.reps + 1
        )

        Rating.EASY -> state.copy(
            ease = state.ease + 0.15f,
            intervalDays = when (state.reps + 1) {
                1 -> 4
                else -> max(1, (state.intervalDays * state.ease * 1.3f).roundToInt())
            },
            reps = state.reps + 1
        )
    }

    /** Due timestamp for a scheduled state, given "now" in epoch millis. */
    fun dueAt(state: SrsState, now: Long): Long =
        now + state.intervalDays * DAY_MS

    const val DAY_MS = 24L * 60 * 60 * 1000
}
