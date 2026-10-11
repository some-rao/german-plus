package com.germanflow.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * DAOs return Flows for observation and suspend for mutations.
 * No business logic here — repositories own the rules; DAOs own the SQL.
 */

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters ORDER BY number")
    fun observeAll(): Flow<List<ChapterProgressEntity>>

    @Query("SELECT * FROM chapters WHERE chapterId = :id")
    suspend fun get(id: String): ChapterProgressEntity?

    @Upsert
    suspend fun upsert(entity: ChapterProgressEntity)

    @Upsert
    suspend fun upsertAll(entities: List<ChapterProgressEntity>)

    @Query("DELETE FROM chapters")
    suspend fun deleteAll()

    @Query("SELECT * FROM chapters")
    suspend fun getAll(): List<ChapterProgressEntity>
}

@Dao
interface SectionDao {
    @Query("SELECT * FROM sections WHERE chapterId = :chapterId ORDER BY orderInChapter")
    fun observeForChapter(chapterId: String): Flow<List<SectionProgressEntity>>

    @Query("SELECT * FROM sections WHERE chapterId = :chapterId ORDER BY orderInChapter")
    suspend fun getForChapter(chapterId: String): List<SectionProgressEntity>

    @Query("SELECT * FROM sections")
    suspend fun all(): List<SectionProgressEntity>

    @Query("SELECT * FROM sections WHERE chapterId = :chapterId AND sectionId = :sectionId")
    suspend fun get(chapterId: String, sectionId: String): SectionProgressEntity?

    @Upsert
    suspend fun upsert(entity: SectionProgressEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SectionProgressEntity>)

    @Query("DELETE FROM sections WHERE chapterId = :chapterId AND sectionId = :sectionId")
    suspend fun deleteById(chapterId: String, sectionId: String)

    @Query("DELETE FROM sections")
    suspend fun deleteAll()
}

@Dao
interface SrsDao {
    @Query("SELECT * FROM srs_cards WHERE dueAt <= :now AND suspended = 0 ORDER BY dueAt LIMIT :limit")
    suspend fun dueCards(now: Long, limit: Int = 50): List<SrsCardEntity>

    @Query("SELECT COUNT(*) FROM srs_cards WHERE dueAt <= :now AND suspended = 0")
    fun observeDueCount(now: Long): Flow<Int>

    @Query("SELECT * FROM srs_cards WHERE chapterId = :chapterId")
    suspend fun forChapter(chapterId: String): List<SrsCardEntity>

    @Query("SELECT * FROM srs_cards")
    suspend fun allCards(): List<SrsCardEntity>

    @Query("SELECT COUNT(*) FROM srs_cards WHERE chapterId = :chapterId")
    fun observeLearnedCount(chapterId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entities: List<SrsCardEntity>)

    @Insert
    suspend fun insertAll(entities: List<SrsCardEntity>)

    @Query("DELETE FROM srs_cards")
    suspend fun deleteAll()

    @Update
    suspend fun update(card: SrsCardEntity)
}

@Dao
interface ReviewLogDao {
    @Insert
    suspend fun insert(entity: ReviewLogEntity)

    @Query("SELECT COUNT(*) FROM review_log")
    fun observeTotalReviews(): Flow<Int>

    @Query("SELECT * FROM review_log WHERE reviewedAt >= :since ORDER BY reviewedAt DESC")
    suspend fun since(since: Long): List<ReviewLogEntity>
}

@Dao
interface StudyDayDao {
    @Query("SELECT * FROM study_days WHERE date = :date")
    fun observe(date: String): Flow<StudyDayEntity?>

    @Query("SELECT * FROM study_days WHERE date = :date")
    suspend fun get(date: String): StudyDayEntity?

    @Query("SELECT * FROM study_days ORDER BY date DESC LIMIT :days")
    fun observeRecent(days: Int): Flow<List<StudyDayEntity>>

    @Query("SELECT * FROM study_days")
    suspend fun all(): List<StudyDayEntity>

    @Upsert
    suspend fun upsert(entity: StudyDayEntity)

    @Upsert
    suspend fun upsertAll(entities: List<StudyDayEntity>)

    @Query("DELETE FROM study_days")
    suspend fun deleteAll()
}

@Dao
interface ConceptDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SavedConceptEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SavedConceptEntity>)

    @Query("SELECT COUNT(*) FROM saved_concepts")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM saved_concepts")
    suspend fun deleteAll()

    @Query("DELETE FROM saved_concepts WHERE conceptKey = :key")
    suspend fun delete(key: String)

    @Query("SELECT * FROM saved_concepts WHERE conceptKey = :key")
    suspend fun get(key: String): SavedConceptEntity?

    @Query("SELECT * FROM saved_concepts ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<SavedConceptEntity>>

    @Query("SELECT * FROM saved_concepts")
    suspend fun all(): List<SavedConceptEntity>
}

@Dao
interface ExamAttemptDao {
    @Insert
    suspend fun insert(entity: ExamAttemptEntity): Long

    @Insert
    suspend fun insertAll(entities: List<ExamAttemptEntity>)

    @Query("DELETE FROM exam_attempts")
    suspend fun deleteAll()

    @Query("SELECT * FROM exam_attempts WHERE chapterId = :chapterId ORDER BY takenAt DESC")
    fun observeForChapter(chapterId: String): Flow<List<ExamAttemptEntity>>

    @Query("SELECT MAX(takenAt) FROM exam_attempts WHERE passed = 1")
    fun observeLatestPassTimestamp(): Flow<Long?>

    @Query("SELECT * FROM exam_attempts")
    suspend fun all(): List<ExamAttemptEntity>

    @Query("SELECT * FROM exam_attempts ORDER BY takenAt DESC")
    fun observeAll(): Flow<List<ExamAttemptEntity>>
}

@Dao
interface UserStateDao {
    @Query("SELECT * FROM user_state WHERE id = 1")
    fun observe(): Flow<UserStateEntity?>

    @Query("SELECT * FROM user_state WHERE id = 1")
    suspend fun get(): UserStateEntity?

    @Upsert
    suspend fun upsert(entity: UserStateEntity)

    @Query("DELETE FROM user_state")
    suspend fun deleteAll()
}
