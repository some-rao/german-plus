package com.germanflow.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.germanflow.app.core.Analytics
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.content.ContentRepository
import com.germanflow.app.data.content.models.Block
import com.germanflow.app.data.content.models.ExamPaper
import com.germanflow.app.data.content.models.ExerciseBlock
import com.germanflow.app.data.db.ExamAttemptEntity
import com.germanflow.app.data.db.SavedConceptEntity
import com.germanflow.app.data.progress.ExerciseAnswer
import com.germanflow.app.data.progress.ExerciseGrader
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// ── Exam tab (list) ────────────────────────────────────────────────

data class ExamListState(
    val loading: Boolean = true,
    val papers: List<ExamCard> = emptyList()
)

data class ExamCard(
    val chapterId: String,
    val chapterTitle: String,
    val level: String,
    val paper: ExamPaper,
    val lastAttempt: ExamAttemptEntity?
)

private data class PaperMeta(
    val chapterId: String,
    val chapterTitle: String,
    val level: String,
    val paper: ExamPaper
)

@OptIn(ExperimentalCoroutinesApi::class)
class ExamListViewModel(private val c: AppContainer) : ViewModel() {

    private val papers = MutableStateFlow<List<PaperMeta>>(emptyList())

    init {
        viewModelScope.launch {
            when (val manifest = ContentRepository.loadManifest(c.appContext)) {
                is AppResult.Success -> {
                    val metas = mutableListOf<PaperMeta>()
                    for (ref in manifest.data.chapters) {
                        val index = ContentRepository.loadIndex(c.appContext, ref.id).getOrNull()
                        val paper = index?.let {
                            ContentRepository.loadExam(c.appContext, ref.id, it.examFile).getOrNull()
                        }
                        if (paper != null) metas += PaperMeta(ref.id, ref.title, ref.level, paper)
                    }
                    papers.value = metas
                }
                is AppResult.Failure ->
                    Logger.w(TAG, "exam manifest failed: ${manifest.error.message}")
            }
        }
    }

    val state: StateFlow<ExamListState> = papers.flatMapLatest { metas ->
        if (metas.isEmpty()) {
            flowOf(ExamListState(loading = false))
        } else {
            combine(
                metas.map { meta ->
                    c.progress.observeExamAttempts(meta.chapterId).map { meta to it.firstOrNull() }
                }
            ) { pairs ->
                ExamListState(
                    loading = false,
                    papers = pairs.map { (meta, attempt) ->
                        ExamCard(meta.chapterId, meta.chapterTitle, meta.level, meta.paper, attempt)
                    }
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExamListState())

    companion object {
        private const val TAG = "ExamList"
    }
}

// ── Exam session (runner) ──────────────────────────────────────────

sealed interface ExamSessionUi {
    data object Loading : ExamSessionUi
    data class Error(val message: String) : ExamSessionUi
    data class Loaded(val paper: ExamPaper) : ExamSessionUi
}

/**
 * Points-based result ([earned]/[total] are points, not question counts).
 * `scorePercent` is still `earned * 100 / total`, so the pass comparison and
 * the stored attempt are unchanged in meaning.
 */
data class ExamResult(
    val scorePercent: Int,
    val earned: Int,
    val total: Int,
    val passed: Boolean
)

/**
 * Exam runner. Schema v2: the paper is the same ordered block array as a
 * section — reading passages are [Block]s too — and only EXERCISE blocks
 * are scored. Answers are keyed by block id because exercise variants
 * collect different shapes of answer.
 */
class ExamSessionViewModel(
    private val c: AppContainer,
    private val chapterId: String
) : ViewModel() {

    var uiState: ExamSessionUi by mutableStateOf(ExamSessionUi.Loading)
        private set
    var index by mutableIntStateOf(0)
        private set

    /** Per-block answers, keyed by block id. */
    var answers by mutableStateOf<Map<String, ExerciseAnswer>>(emptyMap())
        private set

    /** Blocks whose attempt has been committed and can show its result. */
    var revealed by mutableStateOf(setOf<String>())
        private set

    var result by mutableStateOf<ExamResult?>(null)
        private set
    var savedConcepts by mutableStateOf(setOf<String>())
        private set

    private var attemptLogged = false

    init {
        load()
    }

    private fun load() {
        uiState = ExamSessionUi.Loading
        viewModelScope.launch {
            val indexFile = when (val r = ContentRepository.loadIndex(c.appContext, chapterId)) {
                is AppResult.Success -> r.data
                is AppResult.Failure -> return@launch run {
                    uiState = ExamSessionUi.Error(r.error.message)
                }
            }
            when (val r = ContentRepository.loadExam(c.appContext, chapterId, indexFile.examFile)) {
                is AppResult.Success -> {
                    answers = emptyMap()
                    revealed = emptySet()
                    uiState = ExamSessionUi.Loaded(r.data)
                }
                is AppResult.Failure -> uiState = ExamSessionUi.Error(r.error.message)
            }

            savedConcepts = c.progress.observeConcepts().first()
                .map { it.conceptKey }
                .toSet()
        }
    }

    fun retry() = load()

    val paper: ExamPaper?
        get() = (uiState as? ExamSessionUi.Loaded)?.paper

    val blocks: List<Block>
        get() = paper?.blocks ?: emptyList()

    val currentBlock: Block?
        get() = blocks.getOrNull(index)

    val isLast: Boolean
        get() = index >= blocks.lastIndex

    fun blockState(blockId: String): BlockState =
        BlockState(answers[blockId], blockId in revealed)

    fun setAnswer(blockId: String, value: ExerciseAnswer) {
        if (blockId in revealed) return
        answers = answers + (blockId to value)
    }

    fun answer(blockId: String, value: ExerciseAnswer?) {
        if (blockId in revealed) return
        // A null value is a deliberate "reveal with nothing entered": the
        // grader scores it 0, and the reveal still teaches (the correct
        // answers light up). The exam must never dead-end on an exercise
        // whose internal check button the learner cannot reach.
        if (value != null) answers = answers + (blockId to value)
        revealed = revealed + blockId
    }

    /**
     * Commit the current block with whatever has been entered so far and
     * reveal it. The exam's Answer button calls this: the bottom bar is
     * the only control guaranteed on screen, so it — not the per-block
     * check card that may sit below the fold — must be able to finish any
     * exercise. After the reveal the same button advances the paper.
     */
    fun commitCurrent() {
        val block = currentBlock as? ExerciseBlock ?: return
        answer(block.id, answers[block.id])
    }

    /** Whether the learner may move on: non-exercises always may. */
    fun answeredCurrent(): Boolean {
        val block = currentBlock ?: return true
        if (block !is ExerciseBlock) return true
        return block.id in revealed
    }

    /** Points earned so far, and the paper's total. */
    fun earnedPoints(): Int =
        blocks.filterIsInstance<ExerciseBlock>().sumOf { ExerciseGrader.earned(it, answers[it.id]) }

    fun totalPoints(): Int =
        blocks.filterIsInstance<ExerciseBlock>().sumOf { ExerciseGrader.total(it) }

    fun next() {
        if (!answeredCurrent()) return
        if (index < blocks.lastIndex) index++ else finish()
    }

    fun back() {
        if (index > 0 && result == null) index--
    }

    private fun finish() {
        if (result != null) return
        val exercises = blocks.filterIsInstance<ExerciseBlock>()
        val total = exercises.sumOf { ExerciseGrader.total(it) }
        val earned = exercises.sumOf { ExerciseGrader.earned(it, answers[it.id]) }
        val score = ExerciseGrader.percent(earned, total)
        val passPercent = paper?.passPercent ?: 70
        result = ExamResult(score, earned, total, score >= passPercent)

        if (!attemptLogged) {
            attemptLogged = true
            // Stored columns are question counts, so report the count of
            // fully-answered exercises rather than partial points.
            val complete = exercises.count {
                ExerciseGrader.earned(it, answers[it.id]) == ExerciseGrader.total(it)
            }
            viewModelScope.launch {
                c.progress.saveExamAttempt(
                    chapterId = chapterId,
                    scorePercent = score,
                    passPercent = passPercent,
                    questionsTotal = exercises.size,
                    questionsCorrect = complete
                )
                Analytics.log(
                    Analytics.EXAM_TAKEN,
                    "chapter" to chapterId,
                    "score" to score,
                    "passed" to result!!.passed
                )
            }
        }
    }

    fun retake() {
        answers = emptyMap()
        revealed = emptySet()
        index = 0
        result = null
        attemptLogged = false
    }

    fun toggleConcept(block: ExerciseBlock) {
        val concept = block.concept ?: return
        val key = "$chapterId:${block.id}"
        viewModelScope.launch {
            val entity = SavedConceptEntity(
                conceptKey = key,
                chapterId = chapterId,
                questionId = block.id,
                topic = block.topic,
                title = concept.title,
                rule = concept.rule,
                exampleGerman = concept.exampleGerman,
                exampleEnglish = concept.exampleEnglish,
                savedAt = System.currentTimeMillis()
            )
            when (val r = c.progress.toggleConcept(entity)) {
                is AppResult.Success -> {
                    savedConcepts = if (r.data) savedConcepts + key else savedConcepts - key
                    if (r.data) {
                        Analytics.log(
                            Analytics.CONCEPT_SAVED,
                            "chapter" to chapterId,
                            "topic" to block.topic
                        )
                    }
                }
                is AppResult.Failure -> Logger.w(TAG, "toggleConcept failed: ${r.error.message}")
            }
        }
    }

    companion object {
        private const val TAG = "ExamSession"
    }
}
