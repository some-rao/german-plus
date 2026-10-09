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
import com.germanflow.app.data.content.models.ExamPaper
import com.germanflow.app.data.content.models.ExamQuestion
import com.germanflow.app.data.db.ExamAttemptEntity
import com.germanflow.app.data.db.SavedConceptEntity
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

data class ExamResult(
    val scorePercent: Int,
    val correct: Int,
    val total: Int,
    val passed: Boolean
)

class ExamSessionViewModel(
    private val c: AppContainer,
    private val chapterId: String
) : ViewModel() {

    var uiState: ExamSessionUi by mutableStateOf(ExamSessionUi.Loading)
        private set
    var index by mutableIntStateOf(0)
        private set
    /** Selected option per question (−1 unanswered). */
    var answers by mutableStateOf<IntArray?>(null)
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
                    answers = IntArray(r.data.questions.size) { -1 }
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

    val currentQuestion: ExamQuestion?
        get() = paper?.questions?.getOrNull(index)

    val isLast: Boolean
        get() = paper?.questions?.let { index >= it.lastIndex } ?: false

    fun selectAnswer(optionIndex: Int) {
        val qs = paper?.questions ?: return
        if (index !in qs.indices) return
        val a = answers ?: return
        if (a[index] != -1) return
        a[index] = optionIndex
        answers = a.copyOf()
    }

    fun answeredCurrent(): Boolean = (answers?.getOrNull(index) ?: -1) >= 0

    fun correctCount(): Int {
        val qs = paper?.questions ?: return 0
        val a = answers ?: return 0
        return qs.indices.count { i -> a[i] == qs[i].correctIndex }
    }

    fun next() {
        val qs = paper?.questions ?: return
        if (index < qs.lastIndex) index++
        else finish()
    }

    fun back() {
        if (index > 0 && result == null) index--
    }

    private fun finish() {
        if (result != null) return
        val qs = paper?.questions ?: return
        val correct = correctCount()
        val score = correct * 100 / qs.size
        val passPercent = paper?.passPercent ?: 70
        val passed = score >= passPercent
        result = ExamResult(score, correct, qs.size, passed)

        if (!attemptLogged) {
            attemptLogged = true
            viewModelScope.launch {
                c.progress.saveExamAttempt(
                    chapterId = chapterId,
                    scorePercent = score,
                    passPercent = passPercent,
                    questionsTotal = qs.size,
                    questionsCorrect = correct
                )
                Analytics.log(
                    Analytics.EXAM_TAKEN,
                    "chapter" to chapterId,
                    "score" to score,
                    "passed" to passed
                )
            }
        }
    }

    fun retake() {
        val qs = paper?.questions ?: return
        answers = IntArray(qs.size) { -1 }
        index = 0
        result = null
        attemptLogged = false
    }

    fun toggleConcept(question: ExamQuestion) {
        val concept = question.concept ?: return
        val key = "$chapterId:${question.id}"
        viewModelScope.launch {
            val entity = SavedConceptEntity(
                conceptKey = key,
                chapterId = chapterId,
                questionId = question.id,
                topic = question.topic,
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
                            "topic" to question.topic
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
