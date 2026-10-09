package com.germanflow.app.data.progress

import java.time.LocalDate

/**
 * Streak + daily-goal rules — pure LocalDate math, JVM-testable.
 *
 * Contract:
 *  - studying twice in one day never inflates the streak
 *  - gap of ≥2 days resets to 1 (the day you study restarts it)
 *  - consecutive days increment by exactly 1
 *  - longest streak is monotonic (max of history)
 */
object StreakLogic {

    /** New current streak after studying on [today]. */
    fun nextStreak(currentStreak: Int, lastStudyDate: String?, today: LocalDate): Int = when {
        lastStudyDate == today.toString() -> currentStreak        // same day: unchanged
        lastStudyDate == today.minusDays(1).toString() -> currentStreak + 1  // consecutive
        else -> 1                                                  // first ever, or a gap
    }

    /** Longest streak is max(previous, new). */
    fun nextLongest(currentStreak: Int, longest: Int): Int =
        maxOf(currentStreak, longest)

    /** Did the day's study minutes hit the goal? (goal ≤ 0 = always met) */
    fun goalMet(minutesToday: Int, dailyGoalMinutes: Int): Boolean =
        dailyGoalMinutes <= 0 || minutesToday >= dailyGoalMinutes

    /** Epoch-day key used everywhere a "date" is stored (local calendar day). */
    fun isoDate(date: LocalDate): String = date.toString()
}
