package com.germanflow.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.data.content.ContentRepository
import com.germanflow.app.data.db.SectionProgressEntity
import com.germanflow.app.data.db.UserStateEntity
import com.germanflow.app.data.sync.ContentSyncManager
import com.germanflow.app.data.sync.SyncOutcome
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * What Home renders — assembled from Room + content, nothing hardcoded.
 *
 * Deliberately carries no reviews/exam/achievement totals: Home shows the
 * goal ring plus the header streak chip and nothing more, while Profile
 * owns the stat tiles and badges (see [HomeScreen]). That is why there is
 * no `sectionsDone` here any more — its only consumer was the achievement
 * showcase Home no longer has.
 */
data class HomeUiState(
    val loading: Boolean = true,
    val user: UserStateEntity = UserStateEntity(),
    val minutesToday: Int = 0,
    val goalMinutes: Int = 15,
    val dueCount: Int = 0,
    val activeChapterId: String? = null,
    val activeSectionId: String? = null,
    val chapterTitle: String = "",
    val sectionTitle: String = "",
    val allSectionsLocked: Boolean = true
) {
    val goalProgress: Float
        get() = if (goalMinutes <= 0) 1f else (minutesToday.toFloat() / goalMinutes).coerceIn(0f, 1f)
}

private data class RoadmapInfo(
    val chapters: List<com.germanflow.app.data.db.ChapterProgressEntity>,
    val sections: List<SectionProgressEntity>
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val c: AppContainer) : ViewModel() {

    private val today: String = LocalDate.now().toString()
    private val titles = MutableStateFlow<Map<String, String>>(emptyMap())

    init {
        bootstrap()
    }

    /**
     * First frame work, all idempotent:
     *  1. seed roadmap + SRS cards from bundled content
     *  2. OTA content sync (changed-files-only, offline-safe)
     */
    private fun bootstrap() {
        viewModelScope.launch {
            when (val manifest = ContentRepository.loadManifest(c.appContext)) {
                is AppResult.Success -> {
                    val titleMap = mutableMapOf<String, String>()
                    for (ref in manifest.data.chapters) {
                        val index = ContentRepository.loadIndex(c.appContext, ref.id).getOrNull()
                        titleMap[ref.id] = ref.title
                        if (index == null) continue
                        index.sections.forEach { titleMap[it.id] = it.title }
                        c.progress.seedRoadmap(ref.id, ref.number, index.sections.map { it.id })
                        ContentRepository.loadVocab(c.appContext, ref.id, index.vocabFile)
                            .getOrNull()
                            ?.let { bank -> c.srs.syncFromVocab(bank) }
                    }
                    titles.value = titleMap
                }
                is AppResult.Failure ->
                    Logger.w(TAG, "manifest load failed: ${manifest.error.message}")
            }

            ContentSyncManager.sync(c.appContext).fold(
                onSuccess = { outcome ->
                    if (outcome is SyncOutcome.Updated) {
                        Logger.i(TAG, "content updated to v${outcome.version} (${outcome.downloaded} files)")
                        com.germanflow.app.core.Analytics.log(
                            com.germanflow.app.core.Analytics.CONTENT_SYNCED,
                            "version" to outcome.version
                        )
                    }
                },
                onFailure = { Logger.w(TAG, "content sync skipped: ${it.message}") }
            )
        }
    }

    private val roadmap: Flow<RoadmapInfo> =
        c.progress.observeChapters().flatMapLatest { chapters ->
            if (chapters.isEmpty()) {
                flowOf(RoadmapInfo(emptyList(), emptyList()))
            } else {
                combine(chapters.map { ch -> c.progress.observeSections(ch.chapterId) }) { arr ->
                    RoadmapInfo(chapters, arr.flatMap { it.toList() })
                }
            }
        }

    val state: StateFlow<HomeUiState> = combine(
        c.progress.observeUserState().map { it ?: UserStateEntity() },
        c.progress.observeStudyDay(today).map { it?.minutes ?: 0 },
        c.settings.settings.map { it.dailyGoalMinutes },
        c.srs.observeDueCount(),
        combine(roadmap, titles) { info, titleMap -> info to titleMap }
    ) { user, minutesToday, goal, due, (roadmapInfo, titleMap) ->
        val activeChapter = roadmapInfo.chapters.firstOrNull { it.status == "ACTIVE" }
            ?: roadmapInfo.chapters.firstOrNull()
        val sections = activeChapter?.let { ch ->
            roadmapInfo.sections.filter { it.chapterId == ch.chapterId }
        } ?: emptyList()
        val activeSection = sections.firstOrNull { it.status == "ACTIVE" }
            ?: sections.firstOrNull { it.status == "LOCKED" }

        HomeUiState(
            loading = false,
            user = user,
            minutesToday = minutesToday,
            goalMinutes = goal,
            dueCount = due,
            activeChapterId = activeChapter?.chapterId,
            activeSectionId = activeSection?.sectionId,
            chapterTitle = activeChapter?.chapterId?.let { titleMap[it].orEmpty() } ?: "",
            sectionTitle = activeSection?.sectionId?.let { titleMap[it].orEmpty() } ?: "",
            allSectionsLocked = sections.none { it.status != "LOCKED" }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    companion object {
        private const val TAG = "Home"
    }
}
