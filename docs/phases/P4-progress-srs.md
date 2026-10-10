# P4 — Progress & SRS: Room, SM-2, DataStore, manual DI

**Commit:** `88dd70c` · 2026-10-09 · 13 files, +958

## Goal

Persist user progress and build the spaced-repetition engine — the actual learning loop —
using Room + SM-2, with settings in DataStore and everything composed through the manual DI
container.

## What was done

### 1. Room database (`data/db/`)

`AppDatabase.kt` (builder + version), `Entities.kt` (8 entities), `Daos.kt` (all queries).

| Entity | PK | Purpose |
|---|---|---|
| `ChapterProgressEntity` | `chapterId` | chapter status `LOCKED\|ACTIVE\|DONE`, `lastOpenedAt` |
| `SectionProgressEntity` | composite `(chapterId, sectionId)` | status, `pagesRead` (resume), `practiceBestPercent`, `completedAt` |
| `SrsCardEntity` | auto `id` | SM-2 state: `ease`, `intervalDays`, `reps`, `lapses`, `dueAt`, `suspended` |
| `ReviewLogEntity` | auto `id` | every review: rating, interval, timestamp |
| `StudyDayEntity` | `date` (yyyy-MM-dd) | minutes, reviews, `goalMet` — streak input |
| `SavedConceptEntity` | `conceptKey` = `"$chapterId:$questionId"` | saveable exam concepts |
| `ExamAttemptEntity` | auto `id` | score, passed, counts |
| `UserStateEntity` | `id = 1` (singleton) | streaks, totals, `examsPassed` |

Indexes: `srs_cards` has unique `(chapterId, wordId)` (prevents duplicate cards when
`ensureCards()` runs on every content load) and `dueAt` (due-queue queries).

### 2. SM-2 algorithm (`data/srs/Sm2.kt`)

Pure function — no Android dependencies, fully unit-testable.

- Ratings: `AGAIN | HARD | GOOD | EASY`
- State: `ease` (default **2.5**, floor **1.3**), `intervalDays`, `reps`, `lapses`, `dueAt`
- `dueAt = 0` means "new card, due immediately"

Branch structure and exact formulas → [`../api/02-data.md`](../api/02-data.md); branch
diagram → [`../behavior/activity.md`](../behavior/activity.md) §3.

### 3. Repositories

| Repository | Responsibility |
|---|---|
| `ProgressRepository` | roadmap observe + `seedRoadmap` (idempotent), `markPagesRead`, `completeSection`, practice records — all multi-table writes inside `withTransaction` |
| `SrsRepository` | `ensureCards`, `observeDue`, `answer(cardId, rating)` → SM-2 → update + review log |
| `SettingsRepository` | DataStore `Flow<AppSettings>` + `update(transform)` |
| `StreakLogic` / `Badges` | pure functions — streak rules and badge unlock conditions |

### 4. Manual DI (`di/AppContainer.kt`, `LocalAppContainer.kt`)

```kotlin
class AppContainer(context: Context) {
    val appContext: Context
    val database: AppDatabase
    val settings: SettingsRepository
    val progress: ProgressRepository
    val srs: SrsRepository
    val auth: AuthRepository          // added P5
    val cloudSync: ProgressSyncRepository  // added P5
    fun close()
}
```

Built once in `GermanFlowApplication.onCreate()`, exposed to Compose via
`LocalAppContainer` (a `CompositionLocal`), fakeable in tests with
`Room.inMemoryDatabaseBuilder`.

**Deliberate omission:** `ContentRepository` and `ContentSyncManager` are `object`s taking
`Context` — *not* container members. Keeps the container small and content paths trivially
fakeable.

### 5. Tests (this phase adds most of the suite)

`Sm2Test`, `StreakLogicTest`, `BadgesTest`, `CurriculumSchemaTest`, `AppResultTest`,
`ProgressSnapshotTest` → 31/31 green.

## Contracts this phase established

- **Reactive from Room outward.** DAOs return `Flow<…>`; ViewModels combine into
  `StateFlow<UiState>`; screens only read `uiState`. No manual refresh — write to Room, UI
  updates.
- **Atomic roadmap transitions.** "mark section DONE + activate next" is one transaction, so
  a crash can't leave a chapter with no active section.
- **Pure algorithm/logic, isolated.** SM-2, streaks, badges are pure → unit-tested without
  Android.

## Verification

```
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --console=plain
→ 31/31 passing
```

## Where it shows up later

- P5 adds `auth` + `cloudSync` to the container and builds backup on top of Room.
- P6 wires every ViewModel to these repositories.
