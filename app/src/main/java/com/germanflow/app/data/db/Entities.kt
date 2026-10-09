package com.germanflow.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * P4 persistence — user progress, SRS state, attempts.
 *
 * Content is NOT in Room: curriculum ships as JSON (P3) and stays there.
 * Everything here is user-generated state, which is exactly what Room
 * is for. Enums are stored as strings so migrations stay readable.
 *
 * Entities marked @Serializable also travel in the cloud backup
 * snapshot (P5) — one source of truth, no parallel DTOs to drift.
 */

/** Chapter-level roadmap status. */
@Serializable
@Entity(tableName = "chapters")
data class ChapterProgressEntity(
    @PrimaryKey val chapterId: String,
    val number: Int,
    val status: String = "LOCKED",          // LOCKED | ACTIVE | DONE
    val lastOpenedAt: Long = 0L
)

/** Section-level module status within a chapter. */
@Serializable
@Entity(
    tableName = "sections",
    primaryKeys = ["chapterId", "sectionId"]
)
data class SectionProgressEntity(
    val chapterId: String,
    val sectionId: String,
    val orderInChapter: Int,
    val status: String = "LOCKED",          // LOCKED | ACTIVE | DONE
    val pagesRead: Int = 0,                 // core-pager position (resume)
    val practiceBestPercent: Int = 0,
    val completedAt: Long = 0L
)

/**
 * One SM-2 card per vocab word. word ids are unique *per chapter*,
 * so the composite key is (chapterId, wordId).
 */
@Serializable
@Entity(
    tableName = "srs_cards",
    indices = [Index(value = ["chapterId", "wordId"], unique = true), Index("dueAt")]
)
data class SrsCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val chapterId: String,
    val wordId: String,
    val ease: Float = 2.5f,
    val intervalDays: Int = 0,
    val reps: Int = 0,
    val lapses: Int = 0,
    val dueAt: Long = 0L,                   // 0 = due now (new card)
    val suspended: Boolean = false,
    val createdAt: Long = 0L
)

/** Append-only history — stats, reviews-per-day, future FSRS tuning. */
@Entity(tableName = "review_log")
data class ReviewLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val chapterId: String,
    val wordId: String,
    val rating: String,                     // AGAIN | HARD | GOOD | EASY
    val intervalDays: Int,
    val reviewedAt: Long
)

/** Daily study totals — powers streaks and the daily goal. */
@Serializable
@Entity(tableName = "study_days")
data class StudyDayEntity(
    @PrimaryKey val date: String,           // ISO-8601 yyyy-MM-dd (local)
    val minutes: Int = 0,
    val reviews: Int = 0,
    val goalMet: Boolean = false
)

/** Concept book entries saved from exam questions (P3 exam.json concept). */
@Serializable
@Entity(tableName = "saved_concepts")
data class SavedConceptEntity(
    @PrimaryKey val conceptKey: String,     // "$chapterId:$questionId"
    val chapterId: String,
    val questionId: String,
    val topic: String,
    val title: String,
    val rule: String,
    val exampleGerman: String = "",
    val exampleEnglish: String = "",
    val savedAt: Long = 0L
)

/** Goethe-simulation attempts — Profile shows these as exams passed. */
@Serializable
@Entity(tableName = "exam_attempts")
data class ExamAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val chapterId: String,
    val scorePercent: Int,
    val passed: Boolean,
    val questionsTotal: Int,
    val questionsCorrect: Int,
    val takenAt: Long = 0L
)

/** Single-row counter table (id always 1). */
@Serializable
@Entity(tableName = "user_state")
data class UserStateEntity(
    @PrimaryKey val id: Int = 1,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val lastStudyDate: String = "",         // ISO yyyy-MM-dd, "" = never
    val totalMinutes: Int = 0,
    val totalReviews: Int = 0,
    val conceptsSaved: Int = 0,
    val examsPassed: Int = 0
)
