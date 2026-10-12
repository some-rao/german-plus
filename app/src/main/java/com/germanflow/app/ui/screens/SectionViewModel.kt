package com.germanflow.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.germanflow.app.core.Analytics
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.content.ContentRepository
import com.germanflow.app.data.content.models.Block
import com.germanflow.app.data.content.models.ExerciseBlock
import com.germanflow.app.data.cloud.AutoBackup
import com.germanflow.app.data.content.models.Section
import com.germanflow.app.data.content.models.VocabBank
import com.germanflow.app.data.progress.ExerciseAnswer
import com.germanflow.app.data.progress.ExerciseGrader
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface SectionUi {
    data object Loading : SectionUi
    data class Error(val message: String) : SectionUi
    data class Loaded(
        val section: Section,
        val vocab: VocabBank?,
        val estimatedMin: Int,
        val wasDone: Boolean
    ) : SectionUi
}

/** Answer + reveal state for a single block, handed to its renderer. */
data class BlockState(
    val answer: ExerciseAnswer? = null,
    val revealed: Boolean = false
)

/**
 * Section runner state machine.
 *
 * Schema v2: a section is an ordered list of typed blocks, and the array
 * order *is* the walk order — the app no longer imposes a shape on the
 * lesson. `stepIndex` is an index into `blocks`, with one extra stop at
 * the end for the completion card.
 *
 * `pagesRead` is persisted as that index, so Learn resumes where the
 * learner stopped exactly as before.
 */
class SectionViewModel(
    private val c: AppContainer,
    private val chapterId: String,
    private val sectionId: String
) : ViewModel() {

    var uiState: SectionUi by mutableStateOf(SectionUi.Loading)
        private set
    var stepIndex by mutableStateOf(0)
        private set

    /** Per-block exercise answers, keyed by block id. */
    var answers by mutableStateOf<Map<String, ExerciseAnswer>>(emptyMap())
        private set

    /** Blocks whose attempt has been committed and can show its result. */
    var revealed by mutableStateOf(setOf<String>())
        private set

    var finished by mutableStateOf(false)
        private set

    private var estimatedMin: Int = 8
    private var wasDone: Boolean = false

    init {
        load()
    }

    private fun load() {
        uiState = SectionUi.Loading
        viewModelScope.launch {
            val index = when (val r = ContentRepository.loadIndex(c.appContext, chapterId)) {
                is AppResult.Success -> r.data
                is AppResult.Failure -> return@launch fail(r.error.message)
            }
            val ref = index.sections.find { it.id == sectionId }
                ?: return@launch fail("Section $sectionId not in chapter index")
            estimatedMin = ref.estimatedMin

            // Reconcile the roadmap with the content tree BEFORE reading it:
            // an OTA update can rename/add sections, and stale rows would
            // leave this section LOCKED and its completion unrecordable
            // (ProgressRepository.seedRoadmap has the rules).
            c.progress.seedRoadmap(chapterId, index.number, index.sections.map { it.id })

            val section = when (val r = ContentRepository.loadSection(c.appContext, chapterId, ref.file)) {
                is AppResult.Success -> r.data
                is AppResult.Failure -> return@launch fail(r.error.message)
            }
            val vocab = ContentRepository.loadVocab(c.appContext, chapterId, index.vocabFile).getOrNull()

            val progress = c.progress.observeSections(chapterId).first()
                .find { it.sectionId == sectionId }
            wasDone = progress?.status == "DONE"

            answers = emptyMap()
            revealed = emptySet()

            // Resume: stored position, unless the section is already done
            // (revisits start from the top).
            val stored = progress?.pagesRead ?: 0
            stepIndex = if (wasDone) 0 else stored.coerceIn(0, section.blocks.size)

            uiState = SectionUi.Loaded(section, vocab, estimatedMin, wasDone)
        }
    }

    private fun fail(message: String) {
        Logger.e(TAG, "load failed for $chapterId/$sectionId: $message")
        uiState = SectionUi.Error(message)
    }

    fun retry() = load()

    // ── Navigation ──────────────────────────────────────────────

    val section: Section?
        get() = (uiState as? SectionUi.Loaded)?.section

    /** Blocks plus the terminal summary — the denominator for progress. */
    val totalSteps: Int
        get() = (section?.blocks?.size ?: 0) + 1

    /** The block under the cursor, or null on the summary stop. */
    val currentBlock: Block?
        get() = section?.blocks?.getOrNull(stepIndex)

    val atDone: Boolean
        get() = stepIndex >= totalSteps - 1

    fun goNext() {
        if (stepIndex < totalSteps - 1) {
            stepIndex++
            persistPosition()
        }
    }

    fun goBack() {
        if (stepIndex > 0) {
            stepIndex--
            persistPosition()
        }
    }

    private fun persistPosition() {
        viewModelScope.launch {
            c.progress.updatePagesRead(chapterId, sectionId, stepIndex)
        }
    }

    // ── Exercise answers ─────────────────────────────────────────

    fun blockState(blockId: String): BlockState =
        BlockState(answers[blockId], blockId in revealed)

    /** Record a value without locking it in — used while filling or matching. */
    fun setAnswer(blockId: String, value: ExerciseAnswer) {
        if (blockId in revealed) return
        answers = answers + (blockId to value)
    }

    /** Commit an answer for one block and reveal its result. */
    fun answer(blockId: String, value: ExerciseAnswer) {
        if (blockId in revealed) return
        answers = answers + (blockId to value)
        revealed = revealed + blockId
    }

    /** REORDER reports completion without a comparable value. */
    fun markSolved(blockId: String) = answer(blockId, ExerciseAnswer.Solved)

    /** Earned/total points across every EXERCISE block, as a percentage. */
    fun practicePercent(): Int {
        val blocks = section?.blocks?.filterIsInstance<ExerciseBlock>() ?: return 0
        val total = blocks.sumOf { ExerciseGrader.total(it) }
        if (total == 0) return 0
        val earned = blocks.sumOf { ExerciseGrader.earned(it, answers[it.id]) }
        return ExerciseGrader.percent(earned, total)
    }

    /**
     * Completion: unlock next section, log study minutes (first
     * completion only), promote chapter words into the SRS deck, then hand
     * the new state to [AutoBackup].
     *
     * The backup is fire-and-forget and last on purpose: it must see the
     * snapshot AFTER `completeSection`, `recordStudy` and the SRS sync have
     * landed, and it must never delay `onFinished()` — which is the
     * navigation out of this screen. It is deliberately outside the
     * `!wasDone` guard too: a revisit still changes what a backup would
     * contain (a better practice score, promoted cards), and the 45s
     * debounce inside AutoBackup is what keeps that from costing writes.
     */
    fun finish(onFinished: () -> Unit) {
        if (finished) {
            onFinished()
            return
        }
        finished = true
        viewModelScope.launch {
            runCatching {
                val best = practicePercent()
                c.progress.completeSection(chapterId, sectionId, best)

                if (!wasDone) {
                    val goal = c.settings.settings.first().dailyGoalMinutes
                    c.progress.recordStudy(
                        minutes = estimatedMin,
                        reviews = 0,
                        dailyGoalMinutes = goal
                    )
                    Analytics.log(
                        Analytics.LESSON_SECTION_COMPLETED,
                        "chapter" to chapterId,
                        "section" to sectionId,
                        "minutes" to estimatedMin,
                        "practice_best" to best
                    )
                }
                (uiState as? SectionUi.Loaded)?.vocab?.let { c.srs.syncFromVocab(it) }

                // Silent cloud backup of what was just recorded. No-op for a
                // guest, an anonymous session or a build without Firebase
                // config, and it returns before the write starts, so a slow
                // or offline network can never hold up `onFinished()`.
                AutoBackup.runAfterSection(c)
            }.onFailure { Logger.e(TAG, "finish failed", it) }
            onFinished()
        }
    }

    companion object {
        private const val TAG = "Section"
    }
}
