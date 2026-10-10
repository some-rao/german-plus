# Package & Class Structure

> Package diagram, then a class diagram per layer. Source root:
> `app/src/main/java/com/germanflow/app/`

## 1. Package diagram

97 Kotlin source files across 17 packages.

```mermaid
flowchart TB
    ROOT["<b>com.germanflow.app</b><br/>GermanFlowApplication · MainActivity"]

    subgraph CORE["core — cross-cutting primitives (no app knowledge)"]
        direction LR
        P_APPRESULT["AppResult<br/>AppError"]
        P_LOGGER["Logger · Crash<br/>Analytics"]
        P_FIREBASE["FirebaseGate"]
        P_SCHED["ReminderScheduler<br/>Tasks"]
    end

    subgraph DI["di — manual container"]
        P_DI["AppContainer<br/>LocalAppContainer"]
    end

    subgraph DATA["data — persistence & services"]
        direction LR
        P_AUTH["auth<br/>AuthRepository"]
        P_CLOUD["cloud<br/>ProgressSnapshot<br/>ProgressSyncRepository"]
        P_CONTENT["content<br/>ContentRepository<br/>models/Curriculum"]
        P_DB["db<br/>AppDatabase · Daos<br/>Entities"]
        P_PROG["progress<br/>ProgressRepository<br/>StreakLogic · Badges"]
        P_SET["settings<br/>SettingsRepository"]
        P_SRS["srs<br/>Sm2 · SrsRepository"]
        P_SYNC["sync<br/>ContentSyncManager"]
    end

    subgraph UI["ui — presentation"]
        direction TB
        P_SCREENS["screens<br/>6 screens · 6 ViewModels · Widgets"]
        P_NAV["navigation<br/>GermanFlowApp · GlassTabBar<br/>Routes · NavSignals"]
        P_COMP["components<br/>IOS* kit · Atmosphere · Motion"]
        P_THEME["theme · tokens<br/>Color · Spacing · Typography"]
        P_GLASS["glass<br/>LiquidGlass · IosOverscroll<br/>backdrop/** · f/**"]
    end

    ROOT --> CORE & DI
    DI --> DATA
    P_SCREENS --> DATA
    P_SCREENS --> P_NAV & P_COMP
    P_NAV --> P_COMP
    P_COMP --> P_THEME
    P_GLASS -. "rendering engine" .-> P_COMP
    DATA --> CORE

    classDef core fill:#2a2350,stroke:#8b7cff,color:#efeaff
    classDef data fill:#123a2e,stroke:#3ecf8e,color:#e2fff3
    classDef ui fill:#1d2a44,stroke:#4d7cff,color:#e8eeff
    classDef glow fill:#3a2a12,stroke:#ffb64d,color:#fff2dd
    class CORE,P_APPRESULT,P_LOGGER,P_FIREBASE,P_SCHED core
    class DATA,P_AUTH,P_CLOUD,P_CONTENT,P_DB,P_PROG,P_SET,P_SRS,P_SYNC data
    class UI,P_SCREENS,P_NAV,P_COMP,P_THEME ui
    class P_GLASS glow
```

### Package responsibilities

| Package | Files | Responsibility | May depend on |
|---|---:|---|---|
| `com.germanflow.app` | 2 | Process entry (`Application`), single activity | everything |
| `core` | 7 | Primitives with zero app-domain knowledge | Android SDK only |
| `di` | 2 | Composition root; builds the object graph once | `data/*` |
| `data/auth` | 7 | Firebase anonymous-first auth | `core` |
| `data/cloud` | 2 | Snapshot backup/restore | `data/db`, `core` |
| `data/content` | 2 | Tiered content reads + schema | `core` |
| `data/db` | 3 | Room schema, entities, DAOs | Android SDK |
| `data/progress` | 3 | Roadmap, streaks, badges | `data/db` |
| `data/settings` | 1 | DataStore-backed `AppSettings` | Android SDK |
| `data/srs` | 2 | SM-2 algorithm + deck repository | `data/db` |
| `data/sync` | 1 | OTA content sync | `data/content` |
| `ui/screens` | 13 | Composables + ViewModels | `data/*`, `ui/*` |
| `ui/navigation` | 4 | NavHost, tab bar, routes, signals | `ui/screens` |
| `ui/components` | 9 | Reusable design-system composables | `ui/tokens` |
| `ui/theme`, `ui/tokens` | 4 | Theme + design tokens | Compose |
| `ui/glass` | 35 | Liquid-glass render engine (ported) | Android graphics SDK |

**Dependency rule:** arrows point down. `ui/glass` depends only on the Android graphics
stack — never on app content. `core` is depended on by all, depends on nothing in-app.

---

## 2. Class diagram — core + DI

```mermaid
classDiagram
    direction LR

    class AppResult~T~ {
        <<sealed interface>>
        +isSuccess Boolean
        +getOrNull() T?
        +errorOrNull() AppError?
        +map(transform) AppResult~R~
        +fold(onSuccess, onFailure) R
    }
    class Success~T~ {
        +data T
    }
    class Failure {
        +error AppError
    }
    class AppError {
        <<sealed class>>
        +message String
        +cause Throwable?
    }
    class Network
    class Parse
    class Storage
    class Unavailable
    class Unknown

    AppResult <|-- Success
    AppResult <|-- Failure
    AppError <|-- Network
    AppError <|-- Parse
    AppError <|-- Storage
    AppError <|-- Unavailable
    AppError <|-- Unknown
    Failure --> AppError

    class AppContainer {
        <<manual DI container>>
        +appContext Context
        +database AppDatabase
        +settings SettingsRepository
        +progress ProgressRepository
        +srs SrsRepository
        +auth AuthRepository
        +cloudSync ProgressSyncRepository
        +close() Unit
    }
    class GermanFlowApplication {
        +container AppContainer
        +onCreate() Unit
        +onTerminate() Unit
        -rearmReminder() Unit
    }
    class MainActivity {
        +onCreate(savedInstanceState) Unit
    }

    GermanFlowApplication "1" *-- "1" AppContainer
    AppContainer *-- AppDatabase
    AppContainer *-- SettingsRepository
    AppContainer *-- ProgressRepository
    AppContainer *-- SrsRepository
    AppContainer *-- AuthRepository
    AppContainer *-- ProgressSyncRepository
    MainActivity --> GermanFlowApplication : reads container
```

---

## 3. Class diagram — data layer

```mermaid
classDiagram
    direction TB

    class ContentRepository {
        <<object>>
        +loadManifest(context) AppResult~Manifest~
        +loadIndex(context, chapterId) AppResult~ChapterIndex~
        +loadSection(context, chapterId, sectionId) AppResult~Section~
        +loadVocab(context, chapterId) AppResult~VocabBank~
        +loadExam(context, chapterId) AppResult~ExamPaper~
        -readTiered(context, path) AppResult~String~
    }
    class ContentSyncManager {
        <<object>>
        +sync(context, remoteManifest) AppResult~SyncOutcome~
        -download(key, url) Boolean
        -fetch(url) AppResult~String~
        -writeBookkeeping(...)
        -readBookkeeping(...)
    }
    class SyncOutcome {
        <<sealed>>
    }
    class Updated
    class UpToDate
    SyncOutcome <|-- Updated
    SyncOutcome <|-- UpToDate

    class Manifest {
        <<@Serializable>>
        +schemaVersion Int
        +contentVersion Int
        +lastUpdated String
        +remoteBaseUrl String
        +chapters List~ChapterRef~
    }
    class ChapterRef {
        +id String
        +number Int
        +title String
        +level String
        +indexFile String
        +version Int
    }
    class ChapterIndex {
        +chapterId String
        +number Int
        +titleGerman String
        +titleEnglish String
        +sections List~SectionRef~
        +vocabFile String
        +examFile String
    }
    class Section {
        +id String
        +title String
        +blocks List~Block~
    }
    class Block {
        <<sealed interface>>
        +id String
        +type String
        +variant String
    }
    class NoteBlock
    class LessonPageBlock
    class ExamplesBlock
    class GrammarBlock
    class PatternBlock
    class BreakdownBlock
    class VocabBlock
    class ExerciseBlock
    class WritingBlock
    class SummaryBlock
    class UnknownBlock
    class VocabBank
    class ExamPaper

    Block <|-- NoteBlock
    Block <|-- LessonPageBlock
    Block <|-- ExamplesBlock
    Block <|-- GrammarBlock
    Block <|-- PatternBlock
    Block <|-- BreakdownBlock
    Block <|-- VocabBlock
    Block <|-- ExerciseBlock
    Block <|-- WritingBlock
    Block <|-- SummaryBlock
    Block <|-- UnknownBlock

    Manifest "1" *-- "0..*" ChapterRef
    Manifest ..> ContentRepository : parsed from
    ContentSyncManager ..> Manifest : downloads & caches
    ContentSyncManager ..> ContentRepository : writes cache it reads
    ChapterIndex "1" *-- "0..*" SectionRef
    ChapterIndex *-- Section
    ChapterIndex --> VocabBank
    ChapterIndex --> ExamPaper

    class ProgressRepository {
        +observeChapters() Flow~List~
        +observeSections(chapterId) Flow~List~
        +seedRoadmap(chapterId, chapterNumber, sectionIds) AppResult
        +markSectionOpen / markPagesRead / completeSection ...
    }
    class SrsRepository {
        +observeDue(chapterId) Flow~List~
        +ensureCards(chapterId, wordIds)
        +answer(cardId, rating) AppResult
        +dueCount() Flow~Int
    }
    class Sm2 {
        <<object>>
        +schedule(card, rating) Sm2Result
    }
    class ProgressSyncRepository {
        +backup() AppResult~SnapshotMeta~
        +prepareRestore() AppResult~SnapshotMeta~
        +applyRestore(snapshot) AppResult~Unit~
    }
    class AuthRepository {
        +ensureSignIn() AppResult~String?
        +signInAnonymously() ...
        +upgradeWithGoogle(...) ...
        +signOut() ...
    }
    class SettingsRepository {
        +settings Flow~AppSettings~
        +update(transform) ...
    }

    AppDatabase "1" *-- "8" Entity
    ProgressRepository --> AppDatabase
    SrsRepository --> AppDatabase
    Sm2 ..> SrsRepository : algorithm
    ProgressSyncRepository --> AppDatabase
    ProgressSyncRepository --> AuthRepository
```

### Room entities

```mermaid
classDiagram
    direction LR
    class ChapterProgressEntity {
        <<@Entity chapters>>
        PK chapterId String
        number Int
        status String = "LOCKED"
        lastOpenedAt Long
    }
    class SectionProgressEntity {
        <<@Entity section_progress>>
        PK composite [chapterId, sectionId]
        orderInChapter Int
        status String
        pagesRead Int
        practiceBestPercent Int
        completedAt Long
    }
    class SrsCardEntity {
        <<@Entity srs_cards>>
        PK id Long auto
        chapterId · wordId (unique idx)
        ease Float = 2.5
        intervalDays Int
        reps Int
        lapses Int
        dueAt Long (idx)
        suspended Boolean
    }
    class ReviewLogEntity {
        <<@Entity review_log>>
        PK id Long auto
        chapterId · wordId
        rating String
        intervalDays Int
        reviewedAt Long
    }
    class StudyDayEntity {
        <<@Entity study_days>>
        PK date String (yyyy-MM-dd)
        minutes Int
        reviews Int
        goalMet Boolean
    }
    class SavedConceptEntity {
        <<@Entity saved_concepts>>
        PK conceptKey "$chapterId:$questionId"
        topic · title · rule
        exampleGerman · exampleEnglish
        savedAt Long
    }
    class ExamAttemptEntity {
        <<@Entity exam_attempts>>
        PK id Long auto
        chapterId String
        scorePercent Int
        passed Boolean
        questionsTotal · questionsCorrect Int
        takenAt Long
    }
    class UserStateEntity {
        <<@Entity user_state>>
        PK id Int = 1 (singleton)
        currentStreak · longestStreak
        lastStudyDate String
        totalMinutes · totalReviews
        conceptsSaved · examsPassed
    }
```

---

## 4. Class diagram — presentation

```mermaid
classDiagram
    direction TB

    class HomeViewModel {
        -c AppContainer
        +uiState StateFlow~HomeUiState~
        -bootstrap() Unit
    }
    class HomeUiState {
        +loading Boolean
        +chapters List
        +dueCount Int
        +streak Int
    }
    class LearnViewModel {
        +uiState StateFlow~LearnUiState~
    }
    class VocabViewModel {
        +uiState StateFlow~VocabUiState~
        +answer(rating) Unit
    }
    class ExamViewModel {
        +uiState StateFlow~ExamUiState~
        +select(i) / submit() / saveConcept() Unit
    }
    class SectionViewModel {
        +uiState StateFlow~SectionUiState~
        +advancePage(n) / finishPractice(pct) Unit
    }
    class ProfileViewModel {
        +uiState StateFlow~ProfileUiState~
        +backup() / restore() Unit
        -withAuth(onError, block) Unit
    }

    HomeViewModel ..> HomeUiState
    LearnViewModel ..> LearnUiState
    VocabViewModel ..> VocabUiState
    ExamViewModel ..> ExamUiState
    SectionViewModel ..> SectionUiState
    ProfileViewModel ..> ProfileUiState

    class GermanFlowApp {
        <<@Composable>>
        NavHost + GlassTabBar overlay
    }
    class Routes {
        <<object>>
        HOME LEARN VOCAB EXAM PROFILE
        SECTION = "section/{chapterId}/{sectionId}"
        EXAM_SESSION = "examSession/{chapterId}"
        baseRoutes Set~String~
    }
    class Tab {
        <<enum>>
        HOME LEARN VOCAB EXAM PROFILE
        +key String
        +label String
    }

    GermanFlowApp --> Routes : routes
    GermanFlowApp --> Tab : tab bar
    GermanFlowApp --> HomeViewModel
    GermanFlowApp --> LearnViewModel
    GermanFlowApp --> VocabViewModel
    GermanFlowApp --> ExamViewModel
    GermanFlowApp --> ProfileViewModel
```

---

## 5. The glass engine (portable subsystem)

35 files, ~4.5k lines. Self-contained — see `../api/03-glass-backdrop.md` for full detail
(32 files) and `../api/04-navigation-glass-ui.md` for the `f/` tab-bar trio.

```mermaid
classDiagram
    direction TB

    class LiquidGlass {
        <<@Composable>>
        glass surface over a backdrop
    }
    class IosOverscroll {
        <<Modifier ext>>
        stretch/bounce on scroll edge
    }
    class DrawBackdropModifier {
        <<Modifier.drawBackdrop>>
        renders blurred+refracted backdrop
    }

    class Backdrop {
        <<interface>>
        +record / provide
    }
    class LayerBackdrop { sources a graphics layer }
    class CanvasBackdrop { sources a canvas }
    class CombinedBackdrop { composes several }
    class EmptyBackdrop { no-op default }

    Backdrop <|-- LayerBackdrop
    Backdrop <|-- CanvasBackdrop
    Backdrop <|-- CombinedBackdrop
    Backdrop <|-- EmptyBackdrop

    class BackdropEffectScope {
        <<scope>>
        shape · size · offset
    }
    class Blur
    class Lens
    class ColorFilter
    class RenderEffect

    class HighlightStyle
    class ShadowStyle
    class InnerShadowStyle

    class Shaders {
        <<AGSL>>
        refraction · falloff · specular
    }
    class RuntimeShaderCache
    class LayerRecorder
    class InverseLayerScope

    LiquidGlass --> DrawBackdropModifier
    DrawBackdropModifier --> Backdrop
    DrawBackdropModifier --> BackdropEffectScope
    BackdropEffectScope *-- Blur & Lens & ColorFilter & RenderEffect
    DrawBackdropModifier --> HighlightStyle
    DrawBackdropModifier --> ShadowStyle
    DrawBackdropModifier --> InnerShadowStyle
    DrawBackdropModifier --> Shaders
    Shaders --> RuntimeShaderCache
    LayerBackdrop --> LayerRecorder
    LayerRecorder --> InverseLayerScope

    class FloatingTabBar {
        <<@Composable>>
        floating 5-tab glass bar
    }
    class GlassSelectionPill {
        <<@Composable>>
        animated indicator pill
    }
    class GlassSpring { spring constants }
    FloatingTabBar --> GlassSelectionPill
    FloatingTabBar --> GlassSpring
    LiquidGlass <.. FloatingTabBar : uses
```

---

## Next

- Data movement → [`02-dataflow.md`](02-dataflow.md)
- Runtime topology → [`03-deployment.md`](03-deployment.md)
- Full signatures → [`../api/`](../api/)
