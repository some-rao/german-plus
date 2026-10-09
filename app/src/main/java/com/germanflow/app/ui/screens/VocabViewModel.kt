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
import com.germanflow.app.data.content.models.VocabBank
import com.germanflow.app.data.content.models.VocabCard
import com.germanflow.app.data.db.SrsCardEntity
import com.germanflow.app.data.srs.Rating
import com.germanflow.app.data.srs.Sm2
import com.germanflow.app.data.srs.SrsState
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One searchable/displayable word row. */
data class WordEntry(
    val card: VocabCard,
    val chapterId: String,
    val chapterTitle: String
)

/** Active review session (daily SRS deck). */
data class ReviewSession(
    val queue: List<SrsCardEntity>,
    val index: Int = 0,
    val revealed: Boolean = false,
    val ratings: List<Rating> = emptyList(),
    val done: Boolean = false
) {
    val current: SrsCardEntity get() = queue[index]
    val position: String get() = "${index + 1} / ${queue.size}"
    val minutes: Int get() = maxOf(1, queue.size / 4)
}

class VocabViewModel(private val c: AppContainer) : ViewModel() {

    private val banks = MutableStateFlow<List<Pair<String, VocabBank>>>(emptyList())
    private val chapterTitles = MutableStateFlow<Map<String, String>>(emptyMap())
    private val queryFlow = MutableStateFlow("")

    var session by mutableStateOf<ReviewSession?>(null)
        private set
    var sessionError by mutableStateOf<String?>(null)
        private set

    val wordById: Map<String, VocabCard>
        get() = _wordById
    private var _wordById: Map<String, VocabCard> = emptyMap()

    init {
        viewModelScope.launch {
            when (val manifest = ContentRepository.loadManifest(c.appContext)) {
                is AppResult.Success -> {
                    val loaded = mutableListOf<Pair<String, VocabBank>>()
                    val titles = mutableMapOf<String, String>()
                    for (ref in manifest.data.chapters) {
                        val index = ContentRepository.loadIndex(c.appContext, ref.id).getOrNull()
                        titles[ref.id] = ref.title
                        if (index == null) continue
                        ContentRepository.loadVocab(c.appContext, ref.id, index.vocabFile)
                            .getOrNull()
                            ?.let { loaded += ref.id to it }
                    }
                    banks.value = loaded
                    chapterTitles.value = titles
                    _wordById = loaded.flatMap { it.second.words }.associateBy { it.id }
                }
                is AppResult.Failure ->
                    Logger.w(TAG, "vocab load failed: ${manifest.error.message}")
            }
        }
    }

    val dueCount: StateFlow<Int> = c.srs.observeDueCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Search-filtered word rows, grouped order preserved (chapter order). */
    val words: StateFlow<List<WordEntry>> = combine(banks, chapterTitles, queryFlow) { bankList, titles, query ->
        val q = query.trim().lowercase()
        bankList.flatMap { (chapterId, bank) ->
            bank.words
                .filter { card ->
                    q.isEmpty() ||
                        card.word.lowercase().contains(q) ||
                        card.meaningsEnglish.any { it.lowercase().contains(q) } ||
                        card.ipa.lowercase().contains(q) ||
                        card.domainTags.any { it.lowercase().contains(q) }
                }
                .map { WordEntry(it, chapterId, titles[chapterId] ?: chapterId) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setQuery(value: String) {
        queryFlow.value = value
    }

    // ── Review session ────────────────────────────────────────────

    fun startSession() {
        if (session != null) return
        viewModelScope.launch {
            when (val r = c.srs.dueCards(limit = 30)) {
                is AppResult.Success -> {
                    if (r.data.isEmpty()) {
                        sessionError = null
                    } else {
                        session = ReviewSession(queue = r.data)
                    }
                }
                is AppResult.Failure -> sessionError = r.error.message
            }
        }
    }

    fun reveal() {
        session = session?.copy(revealed = true)
    }

    fun rate(rating: Rating) {
        val s = session ?: return
        if (s.done || !s.revealed) return
        val card = s.current

        viewModelScope.launch { c.srs.answer(card, rating) }
        Analytics.log(
            Analytics.REVIEW_ANSWERED,
            "rating" to rating.name,
            "chapter" to card.chapterId
        )

        val rated = s.copy(ratings = s.ratings + rating)
        if (s.index + 1 >= s.queue.size) {
            session = rated.copy(done = true)
            finishSession()
        } else {
            session = rated.copy(index = s.index + 1, revealed = false)
        }
    }

    /** Log study minutes once, at the end of a session. */
    private fun finishSession() {
        val s = session ?: return
        viewModelScope.launch {
            runCatching {
                val goal = c.settings.settings.first().dailyGoalMinutes
                c.progress.recordStudy(
                    minutes = s.minutes,
                    reviews = s.queue.size,
                    dailyGoalMinutes = goal
                )
            }.onFailure { Logger.e(TAG, "recordStudy failed", it) }
        }
    }

    fun endSession() {
        session = null
        sessionError = null
    }

    /** SM-2 preview for a rating button ("1d", "6d", …). */
    fun intervalPreview(card: SrsCardEntity, rating: Rating): String {
        val next = Sm2.schedule(
            SrsState(card.ease, card.intervalDays, card.reps, card.lapses),
            rating
        )
        return when (next.intervalDays) {
            1 -> "1d"
            else -> "${next.intervalDays}d"
        }
    }

    fun sessionWord(): VocabCard? =
        session?.let { _wordById[it.current.wordId] }

    companion object {
        private const val TAG = "Vocab"
    }
}
