package com.germanflow.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.content.ContentRepository
import com.germanflow.app.data.content.models.ChapterRef
import com.germanflow.app.data.content.models.SectionRef
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One chapter card on the roadmap. */
data class LearnUiState(
    val loading: Boolean = true,
    val chapters: List<LearnChapter> = emptyList()
)

data class LearnChapter(
    val ref: ChapterRef,
    val status: String,                    // LOCKED | ACTIVE | DONE
    val percent: Int,
    val sections: List<LearnSection>
)

data class LearnSection(
    val ref: SectionRef,
    val status: String,
    val bestPercent: Int
) {
    val unlocked: Boolean get() = status != "LOCKED"
}

/** Static content metadata (titles, section lists) loaded once. */
private data class ChapterMeta(val ref: ChapterRef, val sections: List<SectionRef>)

@OptIn(ExperimentalCoroutinesApi::class)
class LearnViewModel(private val c: AppContainer) : ViewModel() {

    private val meta = MutableStateFlow<Map<String, ChapterMeta>>(emptyMap())

    init {
        viewModelScope.launch {
            when (val manifest = ContentRepository.loadManifest(c.appContext)) {
                is AppResult.Success -> {
                    val map = mutableMapOf<String, ChapterMeta>()
                    for (ref in manifest.data.chapters) {
                        val index = ContentRepository.loadIndex(c.appContext, ref.id).getOrNull()
                        map[ref.id] = ChapterMeta(ref, index?.sections ?: emptyList())
                    }
                    meta.value = map
                }
                is AppResult.Failure ->
                    Logger.w(TAG, "manifest failed: ${manifest.error.message}")
            }
        }
    }

    private val sectionRows: StateFlow<Map<String, List<com.germanflow.app.data.db.SectionProgressEntity>>> =
        meta.flatMapLatest { metaMap ->
            if (metaMap.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(
                    metaMap.keys.map { chapterId ->
                        c.progress.observeSections(chapterId).map { chapterId to it }
                    }
                ) { pairs -> pairs.toMap() }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val state: StateFlow<LearnUiState> = combine(
        meta,
        c.progress.observeChapters(),
        sectionRows
    ) { metaMap, chapters, rows ->
        val learnChapters = metaMap.values
            .sortedBy { it.ref.number }
            .map { m ->
                val progress = chapters.find { it.chapterId == m.ref.id }
                val sectionProgress = rows[m.ref.id].orEmpty()
                val sections = m.sections.mapIndexed { i, ref ->
                    LearnSection(
                        ref = ref,
                        status = sectionProgress.find { it.sectionId == ref.id }?.status
                            ?: if (i == 0 && progress != null && progress.status != "LOCKED") "ACTIVE" else "LOCKED",
                        bestPercent = sectionProgress.find { it.sectionId == ref.id }?.practiceBestPercent ?: 0
                    )
                }
                val done = sections.count { it.status == "DONE" }
                LearnChapter(
                    ref = m.ref,
                    status = progress?.status ?: "LOCKED",
                    percent = if (sections.isEmpty()) 0 else done * 100 / sections.size,
                    sections = sections
                )
            }
        LearnUiState(loading = false, chapters = learnChapters)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LearnUiState())

    companion object {
        private const val TAG = "Learn"
    }
}
