package com.germanflow.app.data.progress

import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.db.AppDatabase
import com.germanflow.app.data.db.ChapterProgressEntity
import com.germanflow.app.data.db.ExamAttemptEntity
import com.germanflow.app.data.db.SavedConceptEntity
import com.germanflow.app.data.db.SectionProgressEntity
import com.germanflow.app.data.db.StudyDayEntity
import com.germanflow.app.data.db.UserStateEntity
import kotlinx.coroutines.flow.Flow
import androidx.room.withTransaction
import java.time.LocalDate

/**
 * Progress rules: roadmap status (LOCKED/ACTIVE/DONE), streaks, daily
 * goal minutes, concept book, exam attempts.
 *
 * All multi-row mutations run in a single Room transaction — a crash
 * mid-write can never leave section N+1 unlocked while N is unfinished.
 * Failures return AppResult.Failure(AppError.Storage).
 */
class ProgressRepository(private val db: AppDatabase) {

    fun observeChapters(): Flow<List<ChapterProgressEntity>> = db.chapterDao().observeAll()

    fun observeSections(chapterId: String): Flow<List<SectionProgressEntity>> =
        db.sectionDao().observeForChapter(chapterId)

    fun observeUserState(): Flow<UserStateEntity?> = db.userStateDao().observe()

    fun observeStudyDay(date: String): Flow<StudyDayEntity?> = db.studyDayDao().observe(date)

    /**
     * The last [days] study days, newest first — but ONLY days that have
     * a row: a day without a study session is simply absent. Anyone
     * charting a fixed calendar window must re-fill those gaps (see
     * [buildWeekWindow]) or the chart silently compresses the week.
     */
    fun observeRecentDays(days: Int): Flow<List<StudyDayEntity>> =
        db.studyDayDao().observeRecent(days)

    suspend fun studyDay(date: String): StudyDayEntity? = db.studyDayDao().get(date)

    /**
     * Reconcile the roadmap with the chapter index — idempotent, called on
     * every Home load and before every section run.
     *
     * WHY reconciliation and not just seeding: content is a living tree.
     * An OTA update can add, rename or drop sections, and a device that
     * already has rows for the OLD shape would otherwise keep the new
     * section ids LOCKED forever (their completion could never be recorded
     * either, so the chapter stayed at 0 %). On a content-shape change:
     *
     *  - a row missing for an index section is inserted, its status derived
     *    from the walk (the first not-done section is ACTIVE, later ones
     *    LOCKED),
     *  - a row whose section left the index is dropped,
     *  - every row is re-numbered to the index order,
     *  - stale status is repaired (a LOCKED section after all-DONE becomes
     *    ACTIVE; an ACTIVE section behind an unfinished one becomes LOCKED),
     *  - the chapter row is created if missing, and a wrongly-DONE chapter
     *    is reopened until its last section is actually DONE.
     */
    suspend fun seedRoadmap(
        chapterId: String,
        chapterNumber: Int,
        sectionIds: List<String>
    ): AppResult<Unit> = runCatching {
        if (sectionIds.isEmpty()) return@runCatching
        db.withTransaction {
            val existing = db.sectionDao().getForChapter(chapterId).associateBy { it.sectionId }

            (existing.keys - sectionIds.toSet()).forEach { staleId ->
                db.sectionDao().deleteById(chapterId, staleId)
            }

            var allPriorDone = true
            val reconciled = sectionIds.mapIndexed { index, id ->
                val row = existing[id]
                val reconciledRow = when {
                    row != null && row.status == "DONE" ->
                        row.copy(orderInChapter = index)
                    row != null && allPriorDone ->
                        row.copy(orderInChapter = index, status = "ACTIVE")
                    row != null ->
                        row.copy(orderInChapter = index, status = "LOCKED")
                    else -> SectionProgressEntity(
                        chapterId = chapterId,
                        sectionId = id,
                        orderInChapter = index,
                        status = if (allPriorDone) "ACTIVE" else "LOCKED"
                    )
                }
                if (reconciledRow.status != "DONE") allPriorDone = false
                reconciledRow
            }
            db.sectionDao().upsertAll(reconciled)

            val chapterStatus = if (reconciled.all { it.status == "DONE" }) "DONE" else "ACTIVE"
            val chapter = db.chapterDao().get(chapterId)
            when {
                chapter == null -> db.chapterDao().upsert(
                    ChapterProgressEntity(
                        chapterId = chapterId,
                        number = chapterNumber,
                        status = chapterStatus,
                        lastOpenedAt = System.currentTimeMillis()
                    )
                )
                chapter.status != chapterStatus ->
                    db.chapterDao().upsert(chapter.copy(status = chapterStatus))
            }
        }
    }.toAppResult("seedRoadmap failed")

    /** Persist core-pager position so Learn resumes where the user left. */
    suspend fun updatePagesRead(chapterId: String, sectionId: String, pagesRead: Int): AppResult<Unit> =
        runCatching {
            val section = db.sectionDao().get(chapterId, sectionId) ?: return@runCatching
            db.sectionDao().upsert(section.copy(pagesRead = pagesRead))
        }.toAppResult("updatePagesRead failed")

    /**
     * Mark a section DONE (with its practice best %), unlock the next
     * section in the chapter — or close the chapter when it was last.
     */
    suspend fun completeSection(
        chapterId: String,
        sectionId: String,
        practiceBestPercent: Int
    ): AppResult<Unit> = runCatching {
        db.withTransaction {
            val sections = db.sectionDao().getForChapter(chapterId)
            val done = sections.map { if (it.sectionId == sectionId) it.copy(
                status = "DONE",
                practiceBestPercent = maxOf(it.practiceBestPercent, practiceBestPercent),
                completedAt = System.currentTimeMillis()
            ) else it }

            val idx = done.indexOfFirst { it.sectionId == sectionId }
            if (idx < 0) {
                // No row for this section: the roadmap has not been reconciled
                // with the content tree yet (a section id that OTA renamed).
                // Doing nothing is the safe move — the old code marked the
                // whole chapter DONE here, which hid every remaining section.
                Logger.w(
                    "Progress",
                    "completeSection: no roadmap row for $chapterId/$sectionId — run seedRoadmap first"
                )
                return@withTransaction
            }
            val result = if (idx + 1 < done.size) {
                done.mapIndexed { i, s -> if (i == idx + 1) s.copy(status = "ACTIVE") else s }
            } else done

            db.sectionDao().upsertAll(result)  // insert-or-update in one call
            if (idx + 1 >= done.size) {
                // chapter finished
                val chapter = db.chapterDao().get(chapterId)
                if (chapter != null) db.chapterDao().upsert(chapter.copy(status = "DONE"))
            }
        }
    }.toAppResult("completeSection failed")

    /**
     * Record a study session (minutes + reviews) and advance the streak.
     * Idempotent within a calendar day: minutes accumulate, streak applies
     * once (StreakLogic ignores same-day repeats).
     */
    suspend fun recordStudy(
        minutes: Int,
        reviews: Int,
        dailyGoalMinutes: Int,
        today: LocalDate = LocalDate.now()
    ): AppResult<UserStateEntity> = runCatching {
        db.withTransaction {
            val date = StreakLogic.isoDate(today)
            val day = db.studyDayDao().get(date) ?: StudyDayEntity(date = date)
            val updatedDay = day.copy(
                minutes = day.minutes + minutes,
                reviews = day.reviews + reviews
            ).let { it.copy(goalMet = StreakLogic.goalMet(it.minutes, dailyGoalMinutes)) }
            db.studyDayDao().upsert(updatedDay)

            val state = db.userStateDao().get() ?: UserStateEntity()
            val newStreak = StreakLogic.nextStreak(state.currentStreak, state.lastStudyDate, today)
            val updated = state.copy(
                currentStreak = newStreak,
                longestStreak = StreakLogic.nextLongest(newStreak, state.longestStreak),
                lastStudyDate = date,
                totalMinutes = state.totalMinutes + minutes,
                totalReviews = state.totalReviews + reviews
            )
            db.userStateDao().upsert(updated)
            updated
        }
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = {
            Logger.e("Progress", "recordStudy failed", it)
            AppResult.Failure(AppError.Storage("recordStudy failed: ${it.message}", it))
        }
    )

    /** Toggle a concept in the book — returns true if now saved. */
    suspend fun toggleConcept(entity: SavedConceptEntity): AppResult<Boolean> = runCatching {
        val existing = db.conceptDao().get(entity.conceptKey)
        if (existing != null) {
            db.conceptDao().delete(entity.conceptKey)
            false
        } else {
            db.conceptDao().upsert(entity)
            val state = db.userStateDao().get() ?: UserStateEntity()
            db.userStateDao().upsert(state.copy(conceptsSaved = state.conceptsSaved + 1))
            true
        }
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Storage("toggleConcept failed: ${it.message}", it)) }
    )

    fun observeConcepts(): Flow<List<SavedConceptEntity>> = db.conceptDao().observeAll()

    /**
     * Remove one concept from the book — the Concepts screen's delete.
     * Callers own failure handling (the DAO cannot fail silently either
     * way: the observed book re-emits only what actually changed).
     */
    suspend fun deleteConcept(conceptKey: String) = db.conceptDao().delete(conceptKey)

    /**
     * Re-insert a previously removed concept — the undo half of
     * [deleteConcept]. A plain upsert, deliberately NOT routed through
     * [toggleConcept]: undo must restore the exact row (same savedAt, so
     * the card returns to its original slot), and the `conceptsSaved`
     * stat was already counted on the original save — [toggleConcept]'s
     * delete branch never decrements it, so undo must not re-increment.
     */
    suspend fun upsertConcept(entity: SavedConceptEntity) = db.conceptDao().upsert(entity)

    fun observeExamAttempts(chapterId: String): Flow<List<ExamAttemptEntity>> =
        db.examAttemptDao().observeForChapter(chapterId)

    fun observeAllExamAttempts(): Flow<List<ExamAttemptEntity>> =
        db.examAttemptDao().observeAll()

    fun observeConceptCount(): Flow<Int> = db.conceptDao().observeCount()

    suspend fun saveExamAttempt(
        chapterId: String,
        scorePercent: Int,
        passPercent: Int,
        questionsTotal: Int,
        questionsCorrect: Int,
        takenAt: Long = System.currentTimeMillis()
    ): AppResult<Boolean> = runCatching {
        val passed = scorePercent >= passPercent
        db.withTransaction {
            db.examAttemptDao().insert(
                com.germanflow.app.data.db.ExamAttemptEntity(
                    chapterId = chapterId,
                    scorePercent = scorePercent,
                    passed = passed,
                    questionsTotal = questionsTotal,
                    questionsCorrect = questionsCorrect,
                    takenAt = takenAt
                )
            )
            if (passed) {
                val state = db.userStateDao().get() ?: UserStateEntity()
                db.userStateDao().upsert(state.copy(examsPassed = state.examsPassed + 1))
            }
        }
        passed
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Storage("saveExamAttempt failed: ${it.message}", it)) }
    )
}

/**
 * One slot of Home's 7-day activity window: the study row if the day
 * had one, a zero-filled placeholder if it did not.
 */
data class WeekDayEntry(
    val date: String,      // ISO yyyy-MM-dd — the same key the DB stores
    val dayLabel: String,  // weekday initial, from the active string table
    val minutes: Int,
    val reviews: Int,
    val goalMet: Boolean,
    val isToday: Boolean
)

/**
 * The last 7 calendar days ending [today] (today included), oldest
 * first — dense, gap-filled, in chart order.
 *
 * WHY this exists: [com.germanflow.app.data.db.StudyDayDao.observeRecent]
 * returns rows only for days the user actually studied, newest first.
 * Mapping that straight onto 7 bars would SKIP un-studied days and
 * silently compress the week — two sessions three days apart would
 * render as neighbours and the chart would lie about the spacing. This
 * function rebuilds the real calendar window from the clock's [today],
 * looks every date up in the sparse rows, and zero-fills the gaps, so
 * every slot is present exactly once, in chronological order, with
 * [WeekDayEntry.isToday] flagged.
 *
 * Pure: the clock is a parameter ([today]) and the weekday initials
 * come in as [weekInitials] (Monday first; [WeekDayEntry.dayLabel] is
 * derived by day-of-week index). No Android/Compose types — JVM-testable
 * (WeekWindowTest).
 */
fun buildWeekWindow(
    rows: List<StudyDayEntity>,
    today: LocalDate,
    weekInitials: List<String>
): List<WeekDayEntry> {
    val byDate = rows.associateBy { it.date }
    return (6 downTo 0).map { offset ->
        val date = today.minusDays(offset.toLong())
        val iso = StreakLogic.isoDate(date)
        val row = byDate[iso]
        WeekDayEntry(
            date = iso,
            // DayOfWeek is 1-based with Monday = 1 (ISO); -1 makes it a
            // Monday-first index into weekInitials. getOrElse (not %)
            // because a malformed string table with an empty list would
            // otherwise divide by zero on chart day.
            dayLabel = weekInitials.getOrElse((date.dayOfWeek.value - 1).mod(7)) { "?" },
            minutes = row?.minutes ?: 0,
            reviews = row?.reviews ?: 0,
            goalMet = row?.goalMet ?: false,
            isToday = offset == 0
        )
    }
}

private inline fun <T> Result<T>.toAppResult(message: String): AppResult<T> = fold(
    onSuccess = { AppResult.Success(it) },
    onFailure = {
        Logger.e("Progress", message, it)
        AppResult.Failure(AppError.Storage("$message: ${it.message}", it))
    }
)
