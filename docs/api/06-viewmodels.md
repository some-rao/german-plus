# 06 — ViewModels (MVVM presentation layer)

Source root: `app/src/main/java/com/germanflow/app/`

Every screen owns exactly one ViewModel (the Exam tab owns two: list + session). Each VM takes the manual-DI `di/AppContainer` as its only constructor dependency (plus navigation-route arguments where needed) and exposes either a `StateFlow<UiState>` or a set of Compose `mutableStateOf` properties. There is **no Hilt/Koin** anywhere in the app.

| File | Lines | Role |
|---|---|---|
| `ui/screens/ExamViewModel.kt` | 271 | Exam tab list VM + single-exam session runner (load, answer, grade, save attempt, save concept) |
| `ui/screens/HomeViewModel.kt` | 144 | Home dashboard: seeds roadmap/SRS from bundled content, runs OTA content sync, assembles goal/streak/continue card state |
| `ui/screens/LearnViewModel.kt` | 113 | Learn tab roadmap: chapter/section cards merged from static content metadata + Room progress |
| `ui/screens/ProfileViewModel.kt` | 209 | Profile: auth, cloud backup/restore, saved concepts, exam attempts, settings writes, reminder re-arm |
| `ui/screens/SectionViewModel.kt` | 199 | Section runner state machine (core → grammar → patterns → writing → practice → done) with persisted position |
| `ui/screens/VocabViewModel.kt` | 190 | Word search over all chapters + daily SRS review session (queue, reveal, rating, study minutes) |

## Wiring: there is **no** `companion object { val Factory = viewModelFactory { … } }`

`grep viewModelFactory` over the whole source tree returns **zero matches**. Each ViewModel's `companion object` contains only a `private const val TAG: String` used by `Logger`. The actual creation path is:

1. `GermanFlowApplication.onCreate()` builds one process-wide container: `container = AppContainer(this)`.
2. `ui/navigation/GermanFlowApp.kt` roots the tree with `LocalAppContainer provides container`.
3. `di/LocalAppContainer.kt` declares:
   - `val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("LocalAppContainer not provided — wrap the tree in GermanFlowApp()") }`
   - `@Composable inline fun <reified VM : ViewModel> rememberVM(noinline create: () -> VM): VM = viewModel(factory = object : ViewModelProvider.Factory { override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T })`
     — an inline generic factory that wraps the caller's lambda; `viewModel(...)` scopes the VM to the current `NavBackStackEntry`, so the lambda is only invoked once per back-stack entry (survives configuration changes).
4. Each screen reads the container and constructs its VM inside `rememberVM`:

| Screen | Construction |
|---|---|
| `HomeScreen.kt:57` | `val vm = rememberVM { HomeViewModel(container) }` |
| `LearnScreen.kt:53` | `val vm = rememberVM { LearnViewModel(container) }` |
| `VocabScreen.kt:53` | `val vm = rememberVM { VocabViewModel(container) }` |
| `ProfileScreen.kt:93` | `val vm = rememberVM { ProfileViewModel(container) }` |
| `SectionScreen.kt:52` | `val vm = rememberVM { SectionViewModel(container, chapterId, sectionId) }` |
| `ExamScreen.kt:43` | `val vm = rememberVM { ExamListViewModel(container) }` |
| `ExamScreen.kt:158` | `val vm = rememberVM { ExamSessionViewModel(container, chapterId) }` |

In every file `container` comes from `val container = LocalAppContainer.current` one line above.

`AppContainer` members used by these VMs: `appContext: Context`, `settings: SettingsRepository`, `progress: ProgressRepository`, `srs: SrsRepository`, `auth: AuthRepository`, `cloudSync: ProgressSyncRepository`.

**Coroutine/dispatcher conventions used throughout:** every VM launches work in `viewModelScope` (defaults to `Dispatchers.Main.immediate`). Switching to IO is done *inside* the repositories, not the VMs: `ContentRepository.load*`, `AuthRepository.signInAnonymously()`, `ProgressSyncRepository.upload()/download()`, `ContentSyncManager.sync()` all wrap `withContext(Dispatchers.IO)`; `SrsRepository`/`ProgressRepository` suspend functions run `runCatching { … }` directly and rely on Room's suspend DAO dispatch. Analytics: `Analytics.log(name: String, vararg params: Pair<String, Any>)` (non-suspend).

**Error-surface policy (read this before re-implementing):** `HomeViewModel`, `LearnViewModel`, `ExamListViewModel` and `VocabViewModel`'s content load **never set an error state** — a manifest/parse failure is only `Logger.w(TAG, …)` and the UI renders the empty/loading-false state as if the content were empty. Errors are surfaced only by `ExamSessionViewModel` (`ExamSessionUi.Error`), `SectionViewModel` (`SectionUi.Error`), `ProfileViewModel` (`BackupState.Failed`) and `VocabViewModel` (`sessionError`).

---

### `ui/screens/ExamViewModel.kt` — exam list + exam session runners
Contains two ViewModels for the Exam tab: `ExamListViewModel` drives the tab's card list (one card per chapter paper plus the user's last attempt), and `ExamSessionViewModel` drives a single exam run (question paging, one-shot answers, grading, attempt persistence, concept saving). Content is parsed from bundled assets via `ContentRepository`; progress comes from `c.progress` (Room).

#### `data class ExamListState(...)` — UI state for the exam tab list
| Field | Type | Default | Notes |
|---|---|---|---|
| `loading` | `Boolean` | `true` | Only `false` ever gets emitted in practice (see states) |
| `papers` | `List<ExamCard>` | `emptyList()` | One card per chapter that has a parseable exam paper |

States: **loading** = the `stateIn` initial value `ExamListState()` (true) — visible only for the instant before collection starts; **content** = `ExamListState(loading = false, papers = …)`, emitted immediately (empty `papers`) because `papers` starts empty and again per attempt emission. **Error state: ABSENT** — a manifest failure only does `Logger.w(TAG, "exam manifest failed: …")`, so the screen shows `loading = false, papers = []`, indistinguishable from "no exams".

#### `data class ExamCard(...)` — one exam card row
| Field | Type | Default | Notes |
|---|---|---|---|
| `chapterId` | `String` | — (required) | Route arg for the session |
| `chapterTitle` | `String` | — (required) | From `manifest.chapters[].title` |
| `level` | `String` | — (required) | From `manifest.chapters[].level` |
| `paper` | `ExamPaper` | — (required) | Fully parsed exam |
| `lastAttempt` | `ExamAttemptEntity?` | — (required, nullable) | Latest attempt for this chapter, `null` if never taken |

#### `private data class PaperMeta(...)` — internal chapter→paper pair used before attempts are joined
| Field | Type | Default | Notes |
|---|---|---|---|
| `chapterId` | `String` | — | |
| `chapterTitle` | `String` | — | |
| `level` | `String` | — | |
| `paper` | `ExamPaper` | — | |

#### `class ExamListViewModel(private val c: AppContainer) : ViewModel()` — loads papers once, streams attempts
| Property / Member | Type | Notes |
|---|---|---|
| `private val papers` | `MutableStateFlow<List<PaperMeta>>` | `MutableStateFlow(emptyList())`; filled by `init` |
| `init { … }` | — | `viewModelScope.launch`: `ContentRepository.loadManifest(c.appContext)`; on Success loops `manifest.data.chapters`, `ContentRepository.loadIndex(c.appContext, ref.id).getOrNull()` then `ContentRepository.loadExam(c.appContext, ref.id, it.examFile).getOrNull()`, appending `PaperMeta(ref.id, ref.title, ref.level, paper)` only when the paper parsed; assigns `papers.value = metas`. On Failure: `Logger.w(TAG, "exam manifest failed: ${manifest.error.message}")` — **no state is set, no retry** |
| `val state` | `StateFlow<ExamListState>` | See below |
| `companion object` | — | `private const val TAG = "ExamList"` — **no `Factory`** |

#### `val state: StateFlow<ExamListState>`
- **Does:** builds the list of `ExamCard`s by joining static `PaperMeta` with the newest exam attempt per chapter.
- **Behaviour:** `papers.flatMapLatest { metas -> … }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExamListState())`. If `metas` is empty → `flowOf(ExamListState(loading = false))`. Otherwise `combine(metas.map { meta -> c.progress.observeExamAttempts(meta.chapterId).map { meta to it.firstOrNull() } }) { pairs -> ExamListState(loading = false, papers = pairs.map { (meta, attempt) -> ExamCard(...) }) }`. Sharing: `WhileSubscribed(5_000)` (upstream stays hot 5 s after the last collector). Initial value: `ExamListState()` (`loading = true`). Upstream sources: the `papers` `MutableStateFlow`, and one `ProgressRepository.observeExamAttempts(chapterId): Flow<List<ExamAttemptEntity>>` (Room `examAttemptDao().observeForChapter`) per chapter, re-subscribed whenever `papers` changes.

---

#### `sealed interface ExamSessionUi` — tri-state for the exam runner
| Variant | Fields | Meaning |
|---|---|---|
| `data object Loading` | — | Initial + during `load()` |
| `data class Error(val message: String)` | `message: String` | Index or exam parse failure (index is fatal, exam file failure) |
| `data class Loaded(val paper: ExamPaper)` | `paper: ExamPaper` | Ready to answer |

States: **loading / error / content all present** — this is one of the two VMs that *does* surface errors.

#### `data class ExamResult(...)` — grading outcome
| Field | Type | Default | Notes |
|---|---|---|---|
| `scorePercent` | `Int` | — | `correct * 100 / total` (integer division) |
| `correct` | `Int` | — | |
| `total` | `Int` | — | |
| `passed` | `Boolean` | — | `scorePercent >= paper.passPercent ?: 70` |

#### `class ExamSessionViewModel(private val c: AppContainer, private val chapterId: String) : ViewModel()` — runs one exam
| Property / Member | Type | Notes |
|---|---|---|
| `var uiState: ExamSessionUi` | `ExamSessionUi` | `by mutableStateOf(ExamSessionUi.Loading)`, `private set` |
| `var index: Int` | `Int` | `by mutableIntStateOf(0)`, `private set`; current question position |
| `var answers: IntArray?` | `IntArray?` | `by mutableStateOf(null)`, `private set`; selected option per question, `-1` = unanswered |
| `var result: ExamResult?` | `ExamResult?` | `by mutableStateOf(null)`, `private set`; non-null once graded |
| `var savedConcepts: Set<String>` | `Set<String>` | `by mutableStateOf(setOf<String>())`, `private set`; keys `"$chapterId:${question.id}"` |
| `private var attemptLogged: Boolean` | `Boolean` | default `false`; guards one attempt write per run |
| `init { load() }` | — | |
| `companion object` | — | `private const val TAG = "ExamSession"` — **no `Factory`** |

**`private fun load(): Unit`** — sets `uiState = Loading`, then `viewModelScope.launch`: (1) `ContentRepository.loadIndex(c.appContext, chapterId)` (**suspend, `Dispatchers.IO` internally**) → Failure assigns `uiState = ExamSessionUi.Error(r.error.message)` and `return@launch`; (2) `ContentRepository.loadExam(c.appContext, chapterId, indexFile.examFile)` (**suspend, IO**) → Success: `answers = IntArray(r.data.questions.size) { -1 }`, `uiState = Loaded(r.data)`; Failure: `uiState = Error(r.error.message)`; (3) `savedConcepts = c.progress.observeConcepts().first().map { it.conceptKey }.toSet()` (Room flow, one-shot).

**`fun retry(): Unit`** — delegates to `load()`.

**Derived getters (no backing field):**
- `val paper: ExamPaper?` — `(uiState as? ExamSessionUi.Loaded)?.paper`
- `val blocks: List<Block>` — `paper?.blocks ?: emptyList()`; the whole ordered array, passages included
- `val currentBlock: Block?` — `blocks.getOrNull(index)`
- `val isLast: Boolean` — `index >= blocks.lastIndex`

**`fun blockState(blockId: String): BlockState`** — `BlockState(answers[blockId], blockId in revealed)`.

**`fun setAnswer(blockId: String, value: ExerciseAnswer): Unit`** — records the value without locking it in; a no-op once the block is in `revealed`. Used while a fill-blank or match exercise is still being worked on.

**`fun answer(blockId: String, value: ExerciseAnswer): Unit`** — records *and* reveals; a no-op once revealed, so an answer is immutable after it is committed. Both of these mirror `SectionViewModel` exactly.

**`fun answeredCurrent(): Boolean`** — `true` for a missing block and for any non-`EXERCISE` block (a reading passage must never strand the learner); otherwise `block.id in revealed`.

**`fun earnedPoints(): Int` / `fun totalPoints(): Int`** — sum `ExerciseGrader.earned(it, answers[it.id])` and `ExerciseGrader.total(it)` across `blocks.filterIsInstance<ExerciseBlock>()`. These replace the v1 `correctCount()`.

**`fun next(): Unit`** — `if (!answeredCurrent()) return`; `if (index < blocks.lastIndex) index++ else finish()`; navigation action "Next / Submit".

**`fun back(): Unit`** — `if (index > 0 && result == null) index--`; disabled after grading.

**`private fun finish(): Unit`** — grading + submit: early-returns if `result != null`; computes `correct = correctCount()`, `score = correct * 100 / qs.size`, `passPercent = paper?.passPercent ?: 70`, `passed = score >= passPercent`, sets `result = ExamResult(...)`. Then, guarded by `attemptLogged` (set true immediately), `viewModelScope.launch { … }` runs **`c.progress.saveExamAttempt(chapterId = chapterId, scorePercent = score, passPercent = passPercent, questionsTotal = qs.size, questionsCorrect = correct)`** (suspend Room insert) followed by **`Analytics.log(Analytics.EXAM_TAKEN, "chapter" to chapterId, "score" to score, "passed" to passed)`**.

**`fun retake(): Unit`** — resets `answers = emptyMap()`, `revealed = emptySet()`, `index = 0`, `result = null`, `attemptLogged = false` (so a second attempt can be recorded).

**`fun toggleConcept(block: ExerciseBlock): Unit`** — save/unsave an explanation: returns if `block.concept == null`; builds `SavedConceptEntity(conceptKey = "$chapterId:${block.id}", chapterId = chapterId, questionId = block.id, topic = block.topic, title = concept.title, rule = concept.rule, exampleGerman = concept.exampleGerman, exampleEnglish = concept.exampleEnglish, savedAt = System.currentTimeMillis())`; `viewModelScope.launch { c.progress.toggleConcept(entity) }` (suspend, toggles Room `conceptDao` and increments `userState.conceptsSaved`). On `Success`: `savedConcepts = if (r.data) savedConcepts + key else savedConcepts - key`; when newly saved also `Analytics.log(Analytics.CONCEPT_SAVED, "chapter" to chapterId, "topic" to block.topic)`. On `Failure`: **`Logger.w(TAG, "toggleConcept failed: …")` only — no UI error, `savedConcepts` left unchanged.** The parameter changed from `ExamQuestion` to `ExerciseBlock` in v2; because `concept` lives on `ExerciseBlock` rather than on any one variant, "save concept" now works on a fill-blank or a reorder exercise as readily as on multiple choice.

**Internal helpers:** `private fun load(): Unit` — (re)fetch index + exam + saved concepts, sets `Loading`/`Error`/`Loaded`; `private fun finish(): Unit` — grade, set `result`, persist attempt once, log `EXAM_TAKEN`.

---

### `ui/screens/HomeViewModel.kt` — Home dashboard state assembly
Drives `HomeScreen.kt`: greeting/streak header, daily-goal ring, "continue" card (active chapter + section), due-review count, badge row. On first construction it also performs one-time bootstrap work — seeding the roadmap and SRS deck from bundled content and running the OTA content sync — so the rest of the app has data on a fresh install. All rendering state comes from Room + settings + content, nothing hardcoded.

#### `data class HomeUiState(...)` — What Home renders — assembled from Room + content, nothing hardcoded
| Field | Type | Default | Notes |
|---|---|---|---|
| `loading` | `Boolean` | `true` | Set `false` by the combine in `state` |
| `user` | `UserStateEntity` | `UserStateEntity()` | Streak (`currentStreak`, `longestStreak`), `totalMinutes`, `totalReviews`, `examsPassed`, `conceptsSaved` |
| `minutesToday` | `Int` | `0` | From `observeStudyDay(today)` |
| `goalMinutes` | `Int` | `15` | From `settings.dailyGoalMinutes` |
| `dueCount` | `Int` | `0` | SRS cards due now |
| `sectionsDone` | `Int` | `0` | Sections with status `"DONE"` across all chapters |
| `activeChapterId` | `String?` | `null` | First chapter with status `"ACTIVE"`, else first chapter |
| `activeSectionId` | `String?` | `null` | First section `"ACTIVE"`, else first `"LOCKED"` of the active chapter |
| `chapterTitle` | `String` | `""` | From the content title map; `""` if not loaded |
| `sectionTitle` | `String` | `""` | Same |
| `allSectionsLocked` | `Boolean` | `true` | `sections.none { it.status != "LOCKED" }` — also `true` when there are no sections |

Derived: `val goalProgress: Float` — `if (goalMinutes <= 0) 1f else (minutesToday.toFloat() / goalMinutes).coerceIn(0f, 1f)`.

States: **loading** = initial `HomeUiState()`; **content** = any emission of the `combine` (always `loading = false`). **Error state: ABSENT** — manifest failure only `Logger.w(TAG, "manifest load failed: …")` (titles stay empty, titles render blank), content-sync failure only `Logger.w(TAG, "content sync skipped: …")`; the goal ring still renders.

#### `private data class RoadmapInfo(...)` — chapters + flattened sections pair
| Field | Type | Default | Notes |
|---|---|---|---|
| `chapters` | `List<ChapterProgressEntity>` | — | |
| `sections` | `List<SectionProgressEntity>` | — | Sections of all chapters, flattened |

#### `class HomeViewModel(private val c: AppContainer) : ViewModel()` — Home state + bootstrap
| Property / Member | Type | Notes |
|---|---|---|
| `private val today: String` | `String` | `LocalDate.now().toString()` captured **once at VM construction** (ISO date; used for the study-day lookup) |
| `private val titles: MutableStateFlow<Map<String, String>>` | `MutableStateFlow<Map<String, String>>` | `MutableStateFlow(emptyMap())`; chapter-id → title and section-id → title |
| `init { bootstrap() }` | — | |
| `private val roadmap: Flow<RoadmapInfo>` | `Flow<RoadmapInfo>` | See below |
| `val state: StateFlow<HomeUiState>` | `StateFlow<HomeUiState>` | See below |
| `companion object` | — | `private const val TAG = "Home"` — **no `Factory`** |

#### `private fun bootstrap(): Unit`
- **Does:** two idempotent first-frame jobs (doc comment in source: "seed roadmap + SRS cards from bundled content", "OTA content sync (changed-files-only, offline-safe)"), both inside one `viewModelScope.launch`.
- **Behaviour:**
  1. `ContentRepository.loadManifest(c.appContext)` (**suspend, `Dispatchers.IO` internally**). `Success` → for each `manifest.data.chapters` ref: `titleMap[ref.id] = ref.title`; `ContentRepository.loadIndex(c.appContext, ref.id).getOrNull()` (skip chapter if null) then every `index.sections` id→title; **`c.progress.seedRoadmap(ref.id, ref.number, index.sections.map { it.id })`** (suspend, Room write, idempotent insert-or-update of LOCKED/ACTIVE roadmap rows); **`ContentRepository.loadVocab(c.appContext, ref.id, index.vocabFile).getOrNull()?.let { bank -> c.srs.syncFromVocab(bank) }`** (suspend, Room insert-ignore of SRS cards, returns `AppResult<Int>` whose result is ignored). Finally `titles.value = titleMap`. `Failure` → `Logger.w(TAG, "manifest load failed: ${manifest.error.message}")` only.
  2. **`ContentSyncManager.sync(c.appContext)`** (**suspend, `withContext(Dispatchers.IO)`**): `fold(onSuccess = { outcome -> if (outcome is SyncOutcome.Updated) { Logger.i(TAG, "content updated to v${outcome.version} (${outcome.downloaded} files)"); Analytics.log(Analytics.CONTENT_SYNCED, "version" to outcome.version) } }, onFailure = { Logger.w(TAG, "content sync skipped: ${it.message}") })`. Sync failure is never surfaced to the UI.

#### `private val roadmap: Flow<RoadmapInfo>`
- **Does:** derive chapters + their sections.
- **Behaviour:** `c.progress.observeChapters().flatMapLatest { chapters -> if (chapters.isEmpty()) flowOf(RoadmapInfo(emptyList(), emptyList())) else combine(chapters.map { ch -> c.progress.observeSections(ch.chapterId) }) { arr -> RoadmapInfo(chapters, arr.flatMap { it.toList() }) } }`. Upstreams: Room `chapterDao().observeAll()` and one `sectionDao().observeForChapter(chapterId)` per chapter (re-switched whenever the chapter list changes). No sharing of its own — it is consumed inside `state`.

#### `val state: StateFlow<HomeUiState>`
- **Does:** merges user/study-day/settings/due-count/roadmap+titles into the renderable screen model.
- **Behaviour:** `combine(...)` of five sources — (1) `c.progress.observeUserState().map { it ?: UserStateEntity() }`, (2) `c.progress.observeStudyDay(today).map { it?.minutes ?: 0 }`, (3) `c.settings.settings.map { it.dailyGoalMinutes }` (DataStore `Flow<AppSettings>`), (4) `c.srs.observeDueCount()` (**non-suspend**, `srsDao().observeDueCount(now = System.currentTimeMillis())` default captured per subscription), (5) `combine(roadmap, titles) { info, titleMap -> info to titleMap }`. Mapping picks the active chapter/section (see field notes), counts `DONE` sections, looks up titles (empty string when the map has not loaded), and sets `loading = false`. Shared with `.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())` — initial value `HomeUiState()` (`loading = true`), upstream kept 5 s after the last collector.

**Internal helpers:** `private fun bootstrap(): Unit` — seed content + OTA sync on first frame; `private val roadmap: Flow<RoadmapInfo>` — chapters joined with all their sections.

---

### `ui/screens/LearnViewModel.kt` — Learn roadmap (chapters → sections)
Drives `LearnScreen.kt`, rendering one card per chapter with its progress bar and a row of section chips (status + best practice %). Static content metadata (titles, section lists) is loaded once from bundled JSON; live status comes from Room. Status strings are plain `String`s with values `LOCKED | ACTIVE | DONE`.

#### `data class LearnUiState(...)` — full roadmap render model
| Field | Type | Default | Notes |
|---|---|---|---|
| `loading` | `Boolean` | `true` | Set `false` by the `combine` in `state` |
| `chapters` | `List<LearnChapter>` | `emptyList()` | Sorted by `ref.number` |

States: **loading** = initial `LearnUiState()`; **content** = `LearnUiState(loading = false, chapters = …)`. **Error state: ABSENT** — manifest failure is only `Logger.w(TAG, "manifest failed: …")`; with `meta` empty the combine still emits `chapters = []`, i.e. an empty (but "loaded") roadmap.

#### `data class LearnChapter(...)` — one chapter card
| Field | Type | Default | Notes |
|---|---|---|---|
| `ref` | `ChapterRef` | — | Static content ref (id, number, title, level…) |
| `status` | `String` | — | `progress?.status ?: "LOCKED"`; comment: `LOCKED \| ACTIVE \| DONE` |
| `percent` | `Int` | — | `done * 100 / sections.size`, `0` when no sections (integer division) |
| `sections` | `List<LearnSection>` | — | In content order |

#### `data class LearnSection(...)` — one section chip
| Field | Type | Default | Notes |
|---|---|---|---|
| `ref` | `SectionRef` | — | Static section ref |
| `status` | `String` | — | Room status, or fallback (see `state`) |
| `bestPercent` | `Int` | — | `sectionProgress.practiceBestPercent ?: 0` |

Derived: `val unlocked: Boolean get() = status != "LOCKED"`.

#### `private data class ChapterMeta(...)` — static content metadata (titles, section lists) loaded once
| Field | Type | Default | Notes |
|---|---|---|---|
| `ref` | `ChapterRef` | — | |
| `sections` | `List<SectionRef>` | — | `index?.sections ?: emptyList()` when the index failed to parse |

#### `class LearnViewModel(private val c: AppContainer) : ViewModel()` — merges content metadata with Room progress
| Property / Member | Type | Notes |
|---|---|---|
| `private val meta: MutableStateFlow<Map<String, ChapterMeta>>` | `MutableStateFlow<Map<String, ChapterMeta>>` | `MutableStateFlow(emptyMap())`; chapter-id → metadata |
| `init { … }` | — | `viewModelScope.launch`: `ContentRepository.loadManifest(c.appContext)` (**suspend, IO**) → per ref `ContentRepository.loadIndex(c.appContext, ref.id).getOrNull()`, `map[ref.id] = ChapterMeta(ref, index?.sections ?: emptyList())`, `meta.value = map`; Failure → `Logger.w(TAG, "manifest failed: …")` only |
| `private val sectionRows: StateFlow<Map<String, List<SectionProgressEntity>>>` | see below | |
| `val state: StateFlow<LearnUiState>` | `StateFlow<LearnUiState>` | See below |
| `companion object` | — | `private const val TAG = "Learn"` — **no `Factory`** |

#### `private val sectionRows: StateFlow<Map<String, List<SectionProgressEntity>>>`
- **Does:** live section-progress rows per chapter.
- **Behaviour:** `meta.flatMapLatest { metaMap -> if (metaMap.isEmpty()) flowOf(emptyMap()) else combine(metaMap.keys.map { chapterId -> c.progress.observeSections(chapterId).map { chapterId to it } }) { pairs -> pairs.toMap() } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())`. **Sharing: `Eagerly`** (the only eager flow in this layer — it collects Room even with no subscriber so `state` is instant). Initial: `emptyMap()`. Upstreams: `meta` + one `sectionDao().observeForChapter()` per known chapter.

#### `val state: StateFlow<LearnUiState>`
- **Does:** builds the whole roadmap.
- **Behaviour:** `combine(meta, c.progress.observeChapters(), sectionRows) { metaMap, chapters, rows -> … }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LearnUiState())`. Mapping: `metaMap.values.sortedBy { it.ref.number }`; per chapter find `ChapterProgressEntity` by id (missing → status `"LOCKED"`); per section (index `i`) status = matching row's `status`, or fallback `if (i == 0 && progress != null && progress.status != "LOCKED") "ACTIVE" else "LOCKED"`; `bestPercent` from the row's `practiceBestPercent`; `percent` from `DONE` section count. Initial value `LearnUiState()` (`loading = true`). Upstreams: `meta` `MutableStateFlow`, `chapterDao().observeAll()`, `sectionRows`.

**Internal helpers:** `private val meta: MutableStateFlow<Map<String, ChapterMeta>>` — one-shot content metadata cache; `private val sectionRows: StateFlow<…>` — per-chapter section rows (eager).

---

### `ui/screens/ProfileViewModel.kt` — Profile: auth, backup/restore, settings, stats
Drives `ProfileScreen.kt`: header stats (streak/minutes/badges), saved-concept list, exam-attempt list, theme/blur/daily-goal/reminder settings rows, and the cloud backup/restore flow with a confirmation dialog. It is the only VM that performs authentication. Streak and badges are **not** refreshed by an explicit action here — they are pure functions of `UserStateEntity` computed in the screen (`Badges.compute(state.user, state.sectionsDone, state.user.examsPassed)`); streak numbers advance only as a side effect of `ProgressRepository.recordStudy` called from the Section/Vocab VMs.

#### `data class ProfileUiState(...)` — section/chapter counters (+ `user` after merge)
| Field | Type | Default | Notes |
|---|---|---|---|
| `user` | `UserStateEntity` | `UserStateEntity()` | Only non-default in `fullState` (merged in) |
| `sectionsDone` | `Int` | `0` | Sections with status `"DONE"` |
| `chaptersDone` | `Int` | `0` | Chapters with status `"DONE"` |

States: **content only** — there is no `loading` flag; the initial `ProfileUiState()` emitted by `stateIn` doubles as the pre-data state. **Error state: ABSENT** (Room flows are assumed healthy).

#### `sealed interface BackupState` — async backup/restore feedback
| Variant | Fields | Meaning |
|---|---|---|
| `data object Idle` | — | Nothing in flight / result cleared |
| `data class Working(val label: String)` | `label: String` | `"Backing up…"`, `"Fetching backup…"`, `"Restoring…"` |
| `data class Success(val message: String)` | `message: String` | `"Progress backed up"`, `"Backup restored"` |
| `data class Failed(val message: String)` | `message: String` | Auth/upload/download/restore error, or `"No backup found for this account"` |

All four states are reachable; `Success`/`Failed` are auto-cleared by the screen calling `clearBackupResult()` after a few seconds.

#### `class ProfileViewModel(private val c: AppContainer) : ViewModel()` — profile + account actions
| Property / Member | Type | Notes |
|---|---|---|
| `var authUser: AuthUser?` | `AuthUser?` | `by mutableStateOf(null)`, `private set`; seeded from `c.auth.currentUser()` in `init` |
| `var backupState: BackupState` | `BackupState` | `by mutableStateOf(BackupState.Idle)`, `private set` |
| `var lastBackupAt: Long?` | `Long?` | `by mutableStateOf(null)`, `private set`; **null until a backup happens this session** (epoch ms from `cloudSync.upload()`) |
| `var restorePreview: ProgressSnapshot?` | `ProgressSnapshot?` | `by mutableStateOf(null)`, `private set`; fetched snapshot awaiting confirmation |
| `val settings: StateFlow<AppSettings>` | `StateFlow<AppSettings>` | `c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())`; initial = default `AppSettings()` |
| `val concepts: StateFlow<List<SavedConceptEntity>>` | `StateFlow<List<SavedConceptEntity>>` | `c.progress.observeConcepts().stateIn(…, WhileSubscribed(5_000), emptyList())` |
| `val attempts: StateFlow<List<ExamAttemptEntity>>` | `StateFlow<List<ExamAttemptEntity>>` | `c.progress.observeAllExamAttempts().stateIn(…, WhileSubscribed(5_000), emptyList())` |
| `val state: StateFlow<ProfileUiState>` | `StateFlow<ProfileUiState>` | See below |
| `val fullState: StateFlow<ProfileUiState>` | `StateFlow<ProfileUiState>` | See below |
| `init { … }` | — | `authUser = c.auth.currentUser()` (non-suspend, `runCatching` inside the repo); then `viewModelScope.launch { val s = c.settings.settings.first(); if (s.reminderEnabled) ReminderScheduler.schedule(c.appContext, s.reminderHour, s.reminderMinute) }` — "Re-arm the daily reminder on every app start (alarms die on reboot)" (`ReminderScheduler.schedule(context, hour, minute)` is a plain AlarmManager call) |
| `companion object` | — | `private const val TAG = "Profile"` — **no `Factory`** |

#### `val state: StateFlow<ProfileUiState>` — section/chapter counters
- **Does:** counts `DONE` sections and chapters.
- **Behaviour:** `c.progress.observeChapters().flatMapLatest { chapters -> if (chapters.isEmpty()) flowOf(ProfileUiState()) else combine(chapters.map { ch -> c.progress.observeSections(ch.chapterId) }) { arr -> ProfileUiState(sectionsDone = …, chaptersDone = …) } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())`. Upstreams: `chapterDao().observeAll()` + one `sectionDao().observeForChapter()` per chapter. `user` stays default here.

#### `val fullState: StateFlow<ProfileUiState>` — what the screen actually collects
- **Does:** `state` with the user row merged in for header stats.
- **Behaviour:** `combine(state, c.progress.observeUserState().map { it ?: UserStateEntity() }) { base, user -> base.copy(user = user) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())`. Screen usage: `val state by vm.fullState.collectAsState()`.

#### `private fun withAuth(onError: (String) -> Unit, block: suspend () -> Unit)` — lazy sign-in gate
- **Does:** guarantees `block` runs with a live session.
- **Contract:** launches on `viewModelScope` (Main). If `authUser == null` → `c.auth.signInAnonymously()` (**suspend, `withContext(Dispatchers.IO)`**): `Success` → `authUser = r.data` and `Analytics.log(Analytics.SIGN_IN, "method" to "anonymous")`, then falls through to `block()`; `Failure` → `Logger.w(TAG, "signIn failed: …")`, **`onError(r.error.message)` and `return@launch` — `block` is NOT executed (execution is blocked)**. If already signed in, `block()` runs immediately. So backup/restore are one tap: sign-in is attempted lazily inside the same action, and auth errors are routed to the caller's `onError` (always wired to `backupState = BackupState.Failed(it)`).

**User actions:**

- **`fun signIn(): Unit`** — `withAuth({ backupState = BackupState.Failed(it) }) { /* sign-in only */ }`; the no-op block means success only populates `authUser`. Screen entry point: the `"Sign in for backup"` row (`onClick = vm::signIn`).
- **`fun signOut(): Unit`** — `c.auth.signOut()` (non-suspend, `runCatching` in repo), `authUser = null`. Does **not** clear local progress or `backupState`.
- **`fun backup(): Unit`** — **backup action.** Guard: `if (backupState is BackupState.Working) return` (single-flight). Sets `backupState = Working("Backing up…")`, then `withAuth({ backupState = Failed(it) }) { backupState = when (val r = c.cloudSync.upload()) { Success -> lastBackupAt = r.data; Success("Progress backed up") … Failure -> Failed(r.error.message) } }`. `upload()` is **suspend, `withContext(Dispatchers.IO)`**, returns `AppResult<Long>` (epoch ms) and fails with `AppError.Unavailable("Not signed in — cloud backup off")` when there is no uid. Screen entry: `onClick = vm::backup` (`"Back up now"` row).
- **`fun prepareRestore(): Unit`** — **restore step 1 (fetch for confirmation dialog).** Same `Working` guard; `Working("Fetching backup…")`; `withAuth(…)` → `c.cloudSync.download()` (**suspend, IO**) returns `AppResult<ProgressSnapshot?>`: `Success(null)` → `Failed("No backup found for this account")`; `Success(snapshot)` → `restorePreview = snapshot` and `backupState = Idle` (the screen observes `restorePreview != null` to open the confirm dialog); `Failure` → `Failed(message)`. Screen entry: `onClick = vm::prepareRestore`.
- **`fun confirmRestore(): Unit`** — **restore step 2 (replace local state).** `val snapshot = restorePreview ?: return`; clears `restorePreview`, sets `Working("Restoring…")`, then `viewModelScope.launch { c.cloudSync.restore(snapshot) }` (**suspend**, Room transaction + cloud write) → `Success` → `Success("Backup restored")`, `Failure` → `Failed(message)`. Note: this path does **not** go through `withAuth` (identity was already established while fetching). Screen entry: dialog confirm button.
- **`fun dismissRestore(): Unit`** — `restorePreview = null` (cancels without applying).
- **`fun clearBackupResult(): Unit`** — `backupState = Idle` (called by the screen's timed `LaunchedEffect` after `Success`/`Failed`).

**Settings writes** (all funnel through `launchSetting`):

- **`fun setThemeMode(mode: ThemeMode): Unit`** — `launchSetting { c.settings.setThemeMode(mode) }` (suspend DataStore write).
- **`fun setReduceBlur(reduce: Boolean): Unit`** — `launchSetting { c.settings.setReduceDynamicBlur(reduce) }`.
- **`fun setDailyGoal(minutes: Int): Unit`** — `launchSetting { c.settings.setDailyGoalMinutes(minutes) }`.
- **`fun setReminder(enabled: Boolean, hour: Int = 19, minute: Int = 0): Unit`** — defaults verbatim: `hour = 19`, `minute = 0`. Runs `launchSetting { c.settings.setReminder(enabled, hour, minute) }` **and, synchronously on the caller's (main) thread**, `ReminderScheduler.schedule(c.appContext, hour, minute)` when `enabled`, else `ReminderScheduler.cancel(c.appContext)`.

**Internal helpers:** `private fun withAuth(onError: (String) -> Unit, block: suspend () -> Unit)` — lazy anonymous sign-in gate, blocks `block` on auth failure; `private fun launchSetting(block: suspend () -> Unit)` — `viewModelScope.launch { runCatching { block() }.onFailure { Logger.w(TAG, "setting write failed", it) } }` (settings write failures are logged, never surfaced).

---

### `ui/screens/SectionViewModel.kt` — section runner state machine
Drives `SectionScreen.kt` for one `(chapterId, sectionId)` route: it loads the section JSON + vocab bank, computes the ordered step list (core pages → grammar → patterns → writing → practice → done), persists the user's position as `pagesRead` so Learn can resume, grades practice questions, and on completion unlocks the next section, records study minutes/first-completion analytics, and promotes chapter words into the SRS deck. Position, answers, and reveal state are Compose snapshot state (not a `StateFlow`).

#### `sealed interface Step` — ordered learning steps inside one section runner session
| Variant | Fields | Notes |
|---|---|---|
| `data object Core` | — | Added only if `section.corePages.isNotEmpty()` |
| `data object Grammar` | — | Added only if `section.grammar != null` |
| `data class Pattern(val index: Int)` | `index: Int` | One per `section.patterns` entry |
| `data object Writing` | — | Added only if `section.writing != null` |
| `data class Practice(val index: Int)` | `index: Int` | One per `section.practice` entry |
| `data object Done` | — | Always appended last |

#### `sealed interface SectionUi` — runner tri-state
| Variant | Fields | Notes |
|---|---|---|
| `data object Loading` | — | Initial + during `load()` |
| `data class Error(val message: String)` | `message: String` | Index failure, `"Section $sectionId not in chapter index"`, or section-file failure |
| `data class Loaded(val section: Section, val vocab: VocabBank?, val estimatedMin: Int, val wasDone: Boolean)` | - | `vocab` is nullable (vocab load failure is tolerated silently) |

States: **loading / error / content all present** — errors are both logged (`Logger.e`) and surfaced.

#### `class SectionViewModel(private val c: AppContainer, private val chapterId: String, private val sectionId: String) : ViewModel()` — section state machine
| Property / Member | Type | Notes |
|---|---|---|
| `var uiState: SectionUi` | `SectionUi` | `by mutableStateOf(SectionUi.Loading)`, `private set` |
| `var stepIndex: Int` | `Int` | `by mutableIntStateOf(0)`, `private set`; index into `section.blocks`, up to `totalSteps - 1` |
| `var answers: Map<String, ExerciseAnswer>` | `Map` | `by mutableStateOf(emptyMap())`, `private set`; per-block answer, **keyed by block id** because the four exercise variants collect different shapes of answer |
| `var revealed: Set<String>` | `Set` | `by mutableStateOf(emptySet())`, `private set`; block ids whose attempt has been committed — what an exercise reads to decide whether to tint |
| `var finished: Boolean` | `Boolean` | `by mutableStateOf(false)`, `private set`; completion guard |
| `private var estimatedMin: Int` | `Int` | default `8`; overwritten from `ref.estimatedMin` in `load()` |
| `private var wasDone: Boolean` | `Boolean` | default `false`; `progress?.status == "DONE"` |
| `init { load() }` | — | |
| `companion object` | — | `private const val TAG = "Section"` — **no `Factory`** |

**`private fun load(): Unit`** — sets `uiState = Loading`, then `viewModelScope.launch`:
1. `ContentRepository.loadIndex(c.appContext, chapterId)` (**suspend, IO**) → Failure `fail(r.error.message)`.
2. `index.sections.find { it.id == sectionId }` → null → `fail("Section $sectionId not in chapter index")`; else `estimatedMin = ref.estimatedMin`.
3. `ContentRepository.loadSection(c.appContext, chapterId, ref.file)` (**suspend, IO**) → Failure `fail(...)`.
4. `ContentRepository.loadVocab(c.appContext, chapterId, index.vocabFile).getOrNull()` — **failure ignored, `vocab` may be null**.
5. `val progress = c.progress.observeSections(chapterId).first().find { it.sectionId == sectionId }`; `wasDone = progress?.status == "DONE"`.
6. `steps = buildList { corePages→Step.Core if non-empty; grammar→Step.Grammar; patterns→Step.Pattern(i); writing→Step.Writing; practice→Step.Practice(i); add Step.Done }`; `practiceAnswers = IntArray(section.practice.size) { -1 }`.
7. Resume: `val stored = progress?.pagesRead ?: 0`; `stepIndex = if (wasDone) 0 else stored.coerceIn(0, steps.lastIndex)` — a completed section restarts from the top on revisit.
8. `uiState = SectionUi.Loaded(section, vocab, steps, estimatedMin, wasDone)`.

**`private fun fail(message: String): Unit`** — `Logger.e(TAG, "load failed for $chapterId/$sectionId: $message")` **and** `uiState = SectionUi.Error(message)`.

**`fun retry(): Unit`** — `load()`.

**Section navigation (user actions):**
- **`fun goNext(): Unit`** — requires `SectionUi.Loaded`; `if (stepIndex < loaded.steps.lastIndex) { stepIndex++; practiceRevealed = false; persistPosition() }`.
- **`fun goBack(): Unit`** — `if (stepIndex > 0) { stepIndex--; practiceRevealed = false; persistPosition() }`.
- Screen wiring: `SectionScreen.kt:213` calls `vm.finish(onFinished)` when the current step is `Step.Done`.

**`private fun persistPosition(): Unit`** — `viewModelScope.launch { c.progress.updatePagesRead(chapterId, sectionId, stepIndex) }` (**suspend**, returns `AppResult<Unit>`, result ignored → Room write, no error handling beyond the repo's own logging).

**Practice grading:**
- **`fun selectPracticeAnswer(questionIndex: Int, optionIndex: Int): Unit`** — guards (`practiceAnswers == null`, index out of range, already answered `!= -1`); writes in place then `practiceAnswers = answers.copyOf()` and sets `practiceRevealed = true` (answer is locked in; explanation shows immediately).
- **`fun practicePercent(): Int`** — `correct * 100 / questions.size` over all practice questions (unanswered count as wrong); `0` when not loaded, answers null, or nothing answered.

**`fun finish(onFinished: () -> Unit)`** — **section completion action.** If `finished` already, calls `onFinished()` synchronously and returns (idempotent). Otherwise sets `finished = true` and `viewModelScope.launch { runCatching { … }.onFailure { Logger.e(TAG, "finish failed", it) }; onFinished() }`, where the block:
1. `val best = practicePercent()`;
2. **`c.progress.completeSection(chapterId, sectionId, best)`** (suspend; Room transaction: section status → `DONE`/next unlocked, chapter may flip to `DONE`);
3. if `!wasDone` (first completion only): `val goal = c.settings.settings.first().dailyGoalMinutes`, **`c.progress.recordStudy(minutes = estimatedMin, reviews = 0, dailyGoalMinutes = goal)`** (suspend, `db.withTransaction`; accumulates today's minutes, sets `goalMet`, and advances `currentStreak`/`longestStreak`/`totalMinutes`/`totalReviews` via `StreakLogic`), then **`Analytics.log(Analytics.LESSON_SECTION_COMPLETED, "chapter" to chapterId, "section" to sectionId, "minutes" to estimatedMin, "practice_best" to best)`**;
4. `(uiState as? SectionUi.Loaded)?.vocab?.let { c.srs.syncFromVocab(it) }` (suspend, insert-ignore new SRS cards).

`onFinished()` runs at the end of the coroutine **whether or not** the block threw (navigation still happens on failure; failure is only logged).

**Internal helpers:** `private fun load(): Unit` — full content + progress load, sets `Loading`/`Error`/`Loaded`; `private fun fail(message: String): Unit` — log + set `Error`; `private fun persistPosition(): Unit` — fire-and-forget `updatePagesRead`.

---

### `ui/screens/VocabViewModel.kt` — word search + daily review session
Drives `VocabScreen.kt`: a search field over every chapter's vocabulary (`word`, `meaningsEnglish`, `ipa`, `domainTags`), a due-count badge, and the SRS review session UI (question → reveal → four SM-2 rating buttons → summary). All vocab is loaded once from bundled JSON into memory; only the due count is database-backed.

#### `data class WordEntry(...)` — One searchable/displayable word row
| Field | Type | Default | Notes |
|---|---|---|---|
| `card` | `VocabCard` | — | |
| `chapterId` | `String` | — | |
| `chapterTitle` | `String` | — | Falls back to `chapterId` if the title map has no entry |

#### `data class ReviewSession(...)` — Active review session (daily SRS deck)
| Field | Type | Default | Notes |
|---|---|---|---|
| `queue` | `List<SrsCardEntity>` | — (required) | Up to 30 due cards |
| `index` | `Int` | `0` | Current card position |
| `revealed` | `Boolean` | `false` | Answer shown? |
| `ratings` | `List<Rating>` | `emptyList()` | Ratings given this session, in order |
| `done` | `Boolean` | `false` | Queue exhausted |

Derived (no backing fields): `val current: SrsCardEntity get() = queue[index]` (**no bounds check** — only valid while `!done`), `val position: String get() = "${index + 1} / ${queue.size}"`, `val minutes: Int get() = maxOf(1, queue.size / 4)` (used as the study-minutes estimate).

#### `class VocabViewModel(private val c: AppContainer) : ViewModel()` — search + review session
| Property / Member | Type | Notes |
|---|---|---|
| `private val banks: MutableStateFlow<List<Pair<String, VocabBank>>>` | `MutableStateFlow<List<Pair<String, VocabBank>>>` | `MutableStateFlow(emptyList())`; chapter-id → parsed vocab bank, in manifest order |
| `private val chapterTitles: MutableStateFlow<Map<String, String>>` | `MutableStateFlow<Map<String, String>>` | `MutableStateFlow(emptyMap())` |
| `private val queryFlow: MutableStateFlow<String>` | `MutableStateFlow<String>` | `MutableStateFlow("")`; search text |
| `var session: ReviewSession?` | `ReviewSession?` | `by mutableStateOf(null)`, `private set`; `null` = no active session |
| `var sessionError: String?` | `String?` | `by mutableStateOf(null)`, `private set`; **the only error surface in this VM** |
| `val wordById: Map<String, VocabCard>` | `Map<String, VocabCard>` | `get() = _wordById`; backing `private var _wordById: Map<String, VocabCard> = emptyMap()` — built once in `init` as `loaded.flatMap { it.second.words }.associateBy { it.id }` (used by `sessionWord()`) |
| `init { … }` | — | `viewModelScope.launch`: `ContentRepository.loadManifest(c.appContext)` (**suspend, IO**) → Success: per ref `ContentRepository.loadIndex(...).getOrNull()` (skip on null), `titles[ref.id] = ref.title`, `ContentRepository.loadVocab(c.appContext, ref.id, index.vocabFile).getOrNull()?.let { loaded += ref.id to it }`; then `banks.value = loaded`, `chapterTitles.value = titles`, `_wordById = …`. Failure → `Logger.w(TAG, "vocab load failed: …")` only (**no error state; search simply returns nothing**) |
| `val dueCount: StateFlow<Int>` | `StateFlow<Int>` | See below |
| `val words: StateFlow<List<WordEntry>>` | `StateFlow<List<WordEntry>>` | See below |
| `fun setQuery(value: String)` | — | `queryFlow.value = value` |
| `companion object` | — | `private const val TAG = "Vocab"` — **no `Factory`** |

#### `val dueCount: StateFlow<Int>`
- **Does:** number of SRS cards due now (Home + the Vocab header badge).
- **Behaviour:** `c.srs.observeDueCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)`. Upstream: `srsDao().observeDueCount(now)` with default `now: Long = System.currentTimeMillis()` evaluated at collection time. Initial: `0`.

#### `val words: StateFlow<List<WordEntry>>`
- **Does:** search-filtered word rows, grouped order preserved (chapter order).
- **Behaviour:** `combine(banks, chapterTitles, queryFlow) { bankList, titles, query -> … }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())`. Filter: `q = query.trim().lowercase()`; keep the card when `q.isEmpty() || card.word.lowercase().contains(q) || card.meaningsEnglish.any { it.lowercase().contains(q) } || card.ipa.lowercase().contains(q) || card.domainTags.any { it.lowercase().contains(q) }`, mapped to `WordEntry(it, chapterId, titles[chapterId] ?: chapterId)`. Initial: `emptyList()`. Sharing: `WhileSubscribed(5_000)`.

**User actions (review session):**

- **`fun startSession(): Unit`** — guard `if (session != null) return`; `viewModelScope.launch { c.srs.dueCards(limit = 30) }` (**suspend**; full signature `dueCards(now: Long = System.currentTimeMillis(), limit: Int = 50)` — here only `limit = 30` is overridden). `Success` with an empty list → `sessionError = null` and **no session is created** (the screen keeps its "nothing due" empty state); non-empty → `session = ReviewSession(queue = r.data)`; `Failure` → `sessionError = r.error.message` (surfaceable error). Screen: called on first composition and from the "Review now" buttons.
- **`fun reveal(): Unit`** — `session = session?.copy(revealed = true)` (show the answer before rating).
- **`fun rate(rating: Rating): Unit`** — **SRS answer grading.** Guards: `session == null`, `s.done`, `!s.revealed` → return (rating is only possible after reveal). Then, in order:
  1. `viewModelScope.launch { c.srs.answer(card, rating) }` — **suspend, fire-and-forget** (full signature `answer(card, rating, now = System.currentTimeMillis())`; writes the SM-2-updated card and appends a `ReviewLogEntity` in one flow; result is **not** observed and failures only log inside the repo);
  2. `Analytics.log(Analytics.REVIEW_ANSWERED, "rating" to rating.name, "chapter" to card.chapterId)` — logged synchronously regardless of DB outcome;
  3. `val rated = s.copy(ratings = s.ratings + rating)`; if `s.index + 1 >= s.queue.size` → `session = rated.copy(done = true)` and `finishSession()`; else `session = rated.copy(index = s.index + 1, revealed = false)`.
  Screen maps the four buttons to `Rating.AGAIN / HARD / GOOD / EASY`.
- **`fun endSession(): Unit`** — `session = null; sessionError = null` (leaving early; **no study minutes are recorded**).

**`fun intervalPreview(card: SrsCardEntity, rating: Rating): String`** — SM-2 preview for a rating button: `Sm2.schedule(SrsState(card.ease, card.intervalDays, card.reps, card.lapses), rating)` (pure, non-suspend) → `"1d"` when `next.intervalDays == 1`, else `"${next.intervalDays}d"`.

**`fun sessionWord(): VocabCard?`** — `session?.let { _wordById[it.current.wordId] }`; resolves the card text for the current queue item.

**Internal helpers:** `private fun finishSession(): Unit` — "Log study minutes once, at the end of a session": `session ?: return`, then `viewModelScope.launch { runCatching { val goal = c.settings.settings.first().dailyGoalMinutes; c.progress.recordStudy(minutes = s.minutes, reviews = s.queue.size, dailyGoalMinutes = goal) }.onFailure { Logger.e(TAG, "recordStudy failed", it) } }` (suspend Room transaction; advances the streak; errors only logged).

---

## Cross-cutting notes for re-implementation

- **Sharing policies:** everything is `SharingStarted.WhileSubscribed(5_000)` **except** `LearnViewModel.sectionRows`, which is `SharingStarted.Eagerly`.
- **Initial values:** `HomeUiState()`/`LearnUiState()`/`ExamListState()` (`loading = true`), `ProfileUiState()`, `AppSettings()`, `emptyList()`, `emptyMap()`, `0` — these are the pre-data frames the UI must handle.
- **`mutableStateOf` vs `StateFlow`:** `ExamSessionViewModel`, `SectionViewModel`, `ProfileViewModel` and `VocabViewModel`'s session expose Compose snapshot state (`var x by mutableStateOf(...) private set`) collected directly by the screen; only `state`/`settings`/`concepts`/`attempts`/`fullState`/`dueCount`/`words` are `StateFlow`s.
- **User actions index:** backup → `ProfileViewModel.backup()`; restore → `prepareRestore()` → `confirmRestore()` / `dismissRestore()`; sign-in/out → `signIn()` / `signOut()`; exam submit → `ExamSessionViewModel.next()` → `finish()` (plus `retake()`, `retry()`, `toggleConcept()`); SRS grading → `VocabViewModel.rate()` after `reveal()`, session lifecycle via `startSession()` / `endSession()`; section navigation → `SectionViewModel.goNext()` / `goBack()` / `finish(onFinished)` / `retry()`; streak/badge refresh → **no explicit action**; streak advances inside `ProgressRepository.recordStudy` (called by `SectionViewModel.finish` and `VocabViewModel.finishSession`), badges are computed in the screens from `UserStateEntity`.
- **Analytics events emitted here:** `EXAM_TAKEN`, `CONCEPT_SAVED`, `CONTENT_SYNCED`, `SIGN_IN`, `LESSON_SECTION_COMPLETED`, `REVIEW_ANSWERED`.
- **Log-only failures (no UI error):** `HomeViewModel.bootstrap` (manifest + sync), `LearnViewModel.init` (manifest), `ExamListViewModel.init` (manifest), `ExamSessionViewModel.toggleConcept`, `ProfileViewModel.launchSetting`, `SectionViewModel.finish` (partial), `VocabViewModel.init` (manifest) and `VocabViewModel.finishSession`.
