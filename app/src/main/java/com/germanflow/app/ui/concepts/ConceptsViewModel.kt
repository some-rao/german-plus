package com.germanflow.app.ui.concepts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.content.ContentRepository
import com.germanflow.app.data.db.SavedConceptEntity
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * One chapter's worth of saved concepts, ready to render as a group.
 *
 * [chapterTitle] comes from the shipped content JSON via the same manifest
 * walk [HomeViewModel] and [com.germanflow.app.ui.screens.VocabViewModel]
 * use — chapter names are learning CONTENT, never chrome, so they must not
 * be hardcoded English. The id is kept alongside the title so LazyColumn
 * keys and fallbacks never depend on display text.
 */
data class ConceptChapterGroup(
    val chapterId: String,
    val chapterTitle: String,
    val concepts: List<SavedConceptEntity>
)

/**
 * What the Concepts screen renders.
 *
 * Filtering and grouping live HERE, not in the composable: recomposition
 * must never re-run the search logic, and a plain data class is what a
 * unit test would assert against.
 *
 * [pendingDelete] is the row whose Undo window is still open — the concept
 * is ALREADY gone from the database (undo re-inserts it), so the field
 * only gates how long "Undo" stays offered. [totalCount] is the unfiltered
 * book size, so the screen can tell "nothing saved yet" (true empty state)
 * apart from "your search matched nothing".
 */
data class ConceptsUiState(
    val query: String = "",
    val totalCount: Int = 0,
    val groups: List<ConceptChapterGroup> = emptyList(),
    val pendingDelete: SavedConceptEntity? = null
)

/**
 * Backs the dedicated Saved Concepts screen — browse, search and
 * delete-with-undo for the concept book.
 *
 * WHY a dedicated screen: Profile used to render the book as an inline
 * expand/collapse list, which forced every rule to be truncated to fit a
 * row. Here the rule text is rendered in full, which is the entire reason
 * this route exists.
 */
class ConceptsViewModel(private val c: AppContainer) : ViewModel() {

    private val queryFlow = MutableStateFlow("")

    /** chapterId → chapter title, from the content manifest (see class KDoc). */
    private val chapterTitles = MutableStateFlow<Map<String, String>>(emptyMap())

    /**
     * Roadmap chapter order — the manifest lists chapters in curriculum
     * order, which is also the order the roadmap seeds them in, so groups
     * follow the learner's path through the course instead of whatever
     * order the newest saves happen to produce.
     */
    private val chapterOrder = MutableStateFlow<List<String>>(emptyList())

    /** The concept whose Undo snackbar is currently offered. */
    private val pending = MutableStateFlow<SavedConceptEntity?>(null)

    init {
        viewModelScope.launch {
            // Titles only — unlike Home we need no section titles and no
            // seeding, so one manifest pass is enough.
            when (val manifest = ContentRepository.loadManifest(c.appContext)) {
                is AppResult.Success -> {
                    val titles = mutableMapOf<String, String>()
                    val order = mutableListOf<String>()
                    for (ref in manifest.data.chapters) {
                        titles[ref.id] = ref.title
                        order += ref.id
                    }
                    chapterTitles.value = titles
                    chapterOrder.value = order
                }
                is AppResult.Failure ->
                    Logger.w(TAG, "manifest load failed — ${manifest.error.message}")
            }
        }
    }

    val state: StateFlow<ConceptsUiState> = combine(
        c.progress.observeConcepts(),
        chapterTitles,
        chapterOrder,
        queryFlow,
        pending
    ) { concepts, titles, order, query, pendingDelete ->
        val q = query.trim().lowercase()
        // Search spans the learner-facing text fields; chapterId/questionId
        // are internal keys, not things anyone types.
        val filtered = concepts.filter { concept ->
            q.isEmpty() ||
                concept.title.lowercase().contains(q) ||
                concept.rule.lowercase().contains(q) ||
                concept.topic.lowercase().contains(q)
        }
        // observeConcepts() is ORDER BY savedAt DESC, and groupBy preserves
        // encounter order — so within a chapter the most recently saved
        // concept stays first. Only the CHAPTER groups are re-ordered, by
        // roadmap position; chapters the manifest doesn't know (content
        // removed by an OTA update) sink to the end in their encounter
        // order rather than disappearing.
        val rank = order.withIndex().associate { (index, id) -> id to index }
        val groups = filtered
            .groupBy { it.chapterId }
            .entries
            .sortedBy { rank[it.key] ?: Int.MAX_VALUE }
            .map { (chapterId, list) ->
                ConceptChapterGroup(
                    chapterId = chapterId,
                    // Content title, falling back to the stored id — never
                    // to a hardcoded English/German chapter name.
                    chapterTitle = titles[chapterId] ?: chapterId,
                    concepts = list
                )
            }
        ConceptsUiState(
            query = query,
            totalCount = concepts.size,
            groups = groups,
            pendingDelete = pendingDelete
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ConceptsUiState())

    fun setQuery(value: String) {
        queryFlow.value = value
    }

    /**
     * Delete a concept and open its Undo window.
     *
     * The observed book updates itself (Room re-emits [observeConcepts]),
     * so this only mutates the DB and the pending slot. Setting
     * [pending] replaces any previous pending row — that row's undo
     * window is over, which is exactly the "auto-commit on next delete"
     * that keeps the Undo offer from silently outliving its snackbar.
     * The pending slot is only written on SUCCESS so the snackbar can
     * never claim a delete that didn't happen.
     */
    fun delete(concept: SavedConceptEntity) {
        viewModelScope.launch {
            runCatching { c.progress.deleteConcept(concept.conceptKey) }
                .onSuccess { pending.value = concept }
                .onFailure {
                    // Previous pending is dropped (committed) either way:
                    // the UI only shows one undo at a time.
                    pending.value = null
                    Logger.e(TAG, "deleteConcept failed", it)
                }
        }
    }

    /**
     * Undo the pending delete — [deleteConcept] removed the row, so undo
     * is a plain re-[upsertConcept] of the exact entity that was observed
     * before the delete (same key, same savedAt — the card reappears in
     * its original chapter slot, not as a new save).
     */
    fun undo() {
        val concept = pending.value ?: return
        pending.value = null
        viewModelScope.launch {
            runCatching { c.progress.upsertConcept(concept) }
                .onFailure { Logger.e(TAG, "upsertConcept failed", it) }
        }
    }

    /**
     * The undo window is over — the snackbar is gone (or being replaced),
     * so the delete becomes final. Nothing is written: the row is already
     * deleted; this only forgets the entity so [undo] can't resurrect it
     * after the UI stopped offering it.
     */
    fun commitPendingDelete() {
        pending.value = null
    }

    companion object {
        private const val TAG = "Concepts"
    }
}
