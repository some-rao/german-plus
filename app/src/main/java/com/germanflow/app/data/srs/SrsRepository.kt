package com.germanflow.app.data.srs

import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.content.models.VocabBank
import com.germanflow.app.data.db.AppDatabase
import com.germanflow.app.data.db.ReviewLogEntity
import com.germanflow.app.data.db.SrsCardEntity
import kotlinx.coroutines.flow.Flow

/**
 * Owns the SM-2 card lifecycle:
 *
 *  1. syncFromVocab(bank) — every vocab card becomes a review card
 *     (insert-ignore, so existing scheduling is never reset).
 *  2. dueCards(now)       — what the Home "due reviews" queue hands out.
 *  3. answer(card, rating) — apply SM-2, persist card + append review log.
 *
 * DB failures surface as AppResult.Failure (AppError.Storage) — the
 * caller decides (Home shows a notice, logging continues with cache).
 */
class SrsRepository(private val db: AppDatabase) {

    /** Insert any cards the chapter doesn't have yet. Idempotent. */
    suspend fun syncFromVocab(bank: VocabBank, now: Long = System.currentTimeMillis()): AppResult<Int> =
        runCatching {
            val existing = db.srsDao().forChapter(bank.chapterId).map { it.wordId }.toSet()
            val missing = bank.words
                .filter { it.id !in existing }
                .map {
                    SrsCardEntity(
                        chapterId = bank.chapterId,
                        wordId = it.id,
                        dueAt = 0L,          // new cards are due immediately
                        createdAt = now
                    )
                }
            db.srsDao().insertIgnore(missing)
            missing.size
        }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = {
                Logger.e("SRS", "syncFromVocab failed for ${bank.chapterId}", it)
                AppResult.Failure(AppError.Storage("SRS sync failed: ${it.message}", it))
            }
        )

    suspend fun dueCards(now: Long = System.currentTimeMillis(), limit: Int = 50): AppResult<List<SrsCardEntity>> =
        runCatching { db.srsDao().dueCards(now, limit) }
            .fold(
                onSuccess = { AppResult.Success(it) },
                onFailure = { AppResult.Failure(AppError.Storage("dueCards failed: ${it.message}", it)) }
            )

    fun observeDueCount(now: Long = System.currentTimeMillis()): Flow<Int> =
        db.srsDao().observeDueCount(now)

    fun observeLearnedCount(chapterId: String): Flow<Int> =
        db.srsDao().observeLearnedCount(chapterId)

    /** Apply a rating: schedule the card and log the review atomically. */
    suspend fun answer(card: SrsCardEntity, rating: Rating, now: Long = System.currentTimeMillis()): AppResult<SrsCardEntity> =
        runCatching {
            val next = Sm2.schedule(
                SrsState(card.ease, card.intervalDays, card.reps, card.lapses),
                rating
            )
            val updated = card.copy(
                ease = next.ease,
                intervalDays = next.intervalDays,
                reps = next.reps,
                lapses = next.lapses,
                dueAt = Sm2.dueAt(next, now)
            )
            db.srsDao().update(updated)
            db.reviewLogDao().insert(
                ReviewLogEntity(
                    chapterId = card.chapterId,
                    wordId = card.wordId,
                    rating = rating.name,
                    intervalDays = next.intervalDays,
                    reviewedAt = now
                )
            )
            updated
        }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = {
                Logger.e("SRS", "answer failed for ${card.wordId}", it)
                AppResult.Failure(AppError.Storage("SRS answer failed: ${it.message}", it))
            }
        )
}
