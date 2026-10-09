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
import com.germanflow.app.data.content.models.Section
import com.germanflow.app.data.content.models.VocabBank
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Ordered learning steps inside one section runner session. */
sealed interface Step {
    data object Core : Step
    data object Grammar : Step
    data class Pattern(val index: Int) : Step
    data object Writing : Step
    data class Practice(val index: Int) : Step
    data object Done : Step
}

sealed interface SectionUi {
    data object Loading : SectionUi
    data class Error(val message: String) : SectionUi
    data class Loaded(
        val section: Section,
        val vocab: VocabBank?,
        val steps: List<Step>,
        val estimatedMin: Int,
        val wasDone: Boolean
    ) : SectionUi
}

/**
 * Section runner state machine: core pages → grammar → patterns →
 * writing → practice → done. The step position is persisted as
 * "pagesRead" so Learn resumes where the user stopped.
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
    /** Selected option per practice question (−1 = unanswered). */
    var practiceAnswers by mutableStateOf<IntArray?>(null)
        private set
    /** Whether the current practice question shows its explanation. */
    var practiceRevealed by mutableStateOf(false)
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

            val section = when (val r = ContentRepository.loadSection(c.appContext, chapterId, ref.file)) {
                is AppResult.Success -> r.data
                is AppResult.Failure -> return@launch fail(r.error.message)
            }
            val vocab = ContentRepository.loadVocab(c.appContext, chapterId, index.vocabFile).getOrNull()

            val progress = c.progress.observeSections(chapterId).first()
                .find { it.sectionId == sectionId }
            wasDone = progress?.status == "DONE"

            val steps = buildList {
                if (section.corePages.isNotEmpty()) add(Step.Core)
                section.grammar?.let { add(Step.Grammar) }
                section.patterns.forEachIndexed { i, _ -> add(Step.Pattern(i)) }
                section.writing?.let { add(Step.Writing) }
                section.practice.forEachIndexed { i, _ -> add(Step.Practice(i)) }
                add(Step.Done)
            }
            practiceAnswers = IntArray(section.practice.size) { -1 }

            // Resume: stored position, unless the section is already done
            // (revisits start from the top) or there are no steps.
            val stored = progress?.pagesRead ?: 0
            stepIndex = if (wasDone) 0 else stored.coerceIn(0, steps.lastIndex)

            uiState = SectionUi.Loaded(section, vocab, steps, estimatedMin, wasDone)
        }
    }

    private fun fail(message: String) {
        Logger.e(TAG, "load failed for $chapterId/$sectionId: $message")
        uiState = SectionUi.Error(message)
    }

    fun retry() = load()

    fun goNext() {
        val loaded = uiState as? SectionUi.Loaded ?: return
        if (stepIndex < loaded.steps.lastIndex) {
            stepIndex++
            practiceRevealed = false
            persistPosition()
        }
    }

    fun goBack() {
        if (stepIndex > 0) {
            stepIndex--
            practiceRevealed = false
            persistPosition()
        }
    }

    private fun persistPosition() {
        viewModelScope.launch {
            c.progress.updatePagesRead(chapterId, sectionId, stepIndex)
        }
    }

    fun selectPracticeAnswer(questionIndex: Int, optionIndex: Int) {
        val answers = practiceAnswers ?: return
        if (questionIndex !in answers.indices || answers[questionIndex] != -1) return
        answers[questionIndex] = optionIndex
        practiceAnswers = answers.copyOf()
        practiceRevealed = true
    }

    /** correct/total across answered questions, as a percentage. */
    fun practicePercent(): Int {
        val loaded = uiState as? SectionUi.Loaded ?: return 0
        val questions = loaded.section.practice
        val answers = practiceAnswers ?: return 0
        val answered = answers.count { it >= 0 }
        if (answered == 0) return 0
        val correct = questions.indices.count { i -> answers[i] == questions[i].correctIndex }
        return correct * 100 / questions.size
    }

    /**
     * Completion: unlock next section, log study minutes (first
     * completion only), promote chapter words into the SRS deck.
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
            }.onFailure { Logger.e(TAG, "finish failed", it) }
            onFinished()
        }
    }

    companion object {
        private const val TAG = "Section"
    }
}
