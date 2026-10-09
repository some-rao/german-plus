package com.germanflow.app.data.progress

import com.germanflow.app.data.db.UserStateEntity

/** Achievement showcase item — computed, never persisted. */
data class Badge(
    val id: String,
    val title: String,
    val icon: BadgeIcon,
    val unlocked: Boolean
)

enum class BadgeIcon { FLAME, BOOK, TROPHY, STAR, CHECK }

/**
 * Badge rules — pure function of progress state so Profile/Home can
 * render the showcase from Room data alone (and JVM tests can pin it).
 */
object Badges {

    fun compute(state: UserStateEntity, sectionsDone: Int, examsPassed: Int): List<Badge> = listOf(
        Badge("first_lesson", "First steps", BadgeIcon.CHECK, sectionsDone >= 1),
        Badge("streak_3", "3-day streak", BadgeIcon.FLAME, state.longestStreak >= 3),
        Badge("streak_7", "Week streak", BadgeIcon.FLAME, state.longestStreak >= 7),
        Badge("streak_30", "Monthly streak", BadgeIcon.FLAME, state.longestStreak >= 30),
        Badge("reviews_100", "100 reviews", BadgeIcon.STAR, state.totalReviews >= 100),
        Badge("reviews_500", "500 reviews", BadgeIcon.STAR, state.totalReviews >= 500),
        Badge("hours_10", "10 hours studied", BadgeIcon.BOOK, state.totalMinutes >= 600),
        Badge("exam_passed", "Exam passed", BadgeIcon.TROPHY, examsPassed >= 1)
    )
}
