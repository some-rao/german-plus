# System Overview — German+

> What the system is, how it's layered, and the invariants that hold it together.

## 1. One-paragraph summary

German+ is a single-module Android app (`com.germanflow.app`, ~12.8k lines of Kotlin) that
teaches A1 German through chapter-based lessons, an SM-2 spaced-repetition deck, and
Goethe-style practice exams. Content ships **in the APK** and is updated **over the air from
a public GitHub repo**, never from Firebase. Firebase is **optional**: anonymous auth +
explicit-direction cloud backup. The app runs fully offline as a guest with Firebase absent.

## 2. Layered architecture

```mermaid
flowchart TB
    subgraph L1["Presentation — Compose"]
        S["ui/screens<br/>6 screens + Widgets.kt"]
        VM["ViewModels<br/>StateFlow&lt;UiState&gt;"]
        NAV["ui/navigation<br/>NavHost + GlassTabBar"]
        DS["ui/components · ui/theme · ui/tokens<br/>design system"]
        GL["ui/glass/**<br/>liquid-glass render engine"]
    end

    subgraph L2["Domain / services"]
        PROG["ProgressRepository"]
        SRS["SrsRepository"]
        SETTINGS["SettingsRepository"]
        AUTH["AuthRepository"]
        CLOUD["ProgressSyncRepository"]
    end

    subgraph L3["Data"]
        CR["ContentRepository<br/>asset ⇐ cache ⇐ network"]
        SYNC["ContentSyncManager"]
        DB[("Room AppDatabase")]
        DS_STORE[("DataStore<br/>AppSettings")]
    end

    subgraph L4["Platform & external"]
        FS[("filesDir/curriculum")]
        ASSETS[("APK assets/curriculum")]
        RAW["raw.githubusercontent.com<br/>some-rao/curriculum-data"]
        FB["Firebase<br/>Auth · Firestore · Crashlytics"]
        OS["Android<br/>AlarmManager · Notifications"]
    end

    S --> VM
    NAV --> S
    DS --> S
    GL --> DS
    VM --> PROG
    VM --> SRS
    VM --> CLOUD
    VM --> SETTINGS
    VM --> CR
    PROG --> DB
    SRS --> DB
    CLOUD --> DB
    CLOUD --> AUTH
    SETTINGS --> DS_STORE
    SYNC --> CR
    SYNC --> RAW
    CR --> FS
    CR --> ASSETS
    SYNC --> FS
    AUTH --> FB
    CLOUD -. "optional" .-> FB
    GL --> OS

    classDef data fill:#1d2a44,stroke:#4d7cff,color:#e8eeff
    classDef opt stroke-dasharray: 5 5
    class DB,DS_STORE,FS,ASSETS,RAW data
    class FB opt
```

**Read direction only:** presentation depends downward; nothing in `data/` imports `ui/`.
**`ui/glass` is the exception** — it is a self-contained rendering engine with no knowledge
of app content.

## 3. The four invariants

These are the design rules every phase was built against. If you recreate the app, keep them.

| # | Invariant | Enforced by |
|---|---|---|
| I1 | **Errors are values, not exceptions.** Every fallible call returns `AppResult<T>`, so each call site is forced to handle failure. | `core/AppResult.kt` — `sealed interface AppResult<out T>` + `sealed class AppError` |
| I2 | **Curriculum is never in Firebase.** Content = public GitHub repo, PR → CI validator → merge = live. Bundled in APK, updated OTA. | `data/sync/ContentSyncManager.kt`, `data/content/ContentRepository.kt`, `tools/curriculum/` |
| I3 | **Firebase is optional.** Anonymous-first auth, Google upgrade optional, app runs fully as guest with Firebase unconfigured. | `core/FirebaseGate.kt`, `data/auth/AuthRepository.kt` |
| I4 | **Backup never auto-overwrites.** Backup and restore are two explicit user directions; restore always previews the snapshot first. | `data/cloud/ProgressSyncRepository.kt` |

Plus one structural invariant:

| # | Invariant | Enforced by |
|---|---|---|
| I5 | **No hardcoded content in screens.** Screens render whatever the manifest declares. | `ui/screens/*` read only through `ContentRepository` |

## 4. Module & build shape

Single Gradle module (`:app`) — deliberately. See `docs/phases/P0-rebuild.md`.

```
:app
├── no Hilt / no Koin           → di/AppContainer.kt (manual, ~30 lines)
├── kotlinx-serialization       → all content + cloud snapshot JSON
├── Room                        → progress, SRS, concepts, exams
├── DataStore                   → AppSettings (theme, reminder, prefs)
├── Jetpack Compose + Navigation
└── core-splashscreen           → P7a launch experience
```

## 5. Content pipeline (the app's spine)

```mermaid
flowchart LR
    subgraph AUTHOR["Authoring (GitHub)"]
        A["edit chapter_NN/*.json"]
        V["tools/validate.py<br/>PR gate"]
        M["merge to main"]
    end
    subgraph DELIVERY["Delivery (raw.githubusercontent.com)"]
        R["manifest.json<br/>contentVersion"]
        IX["chapter_NN/index.json"]
        SEC["chapter_NN/sN_*.json"]
        VE["vocab.json · exam.json"]
    end
    subgraph APP["On device"]
        SYNC["ContentSyncManager.sync()"]
        CACHE[("filesDir/curriculum/<br/>+ sync bookkeeping")]
        REPO["ContentRepository"]
        ASSET[("APK assets/curriculum<br/>guaranteed offline")]
        UI["Screens"]
    end

    A --> V --> M --> R
    R --> IX & SEC & VE
    SYNC -->|"1 · GET manifest"| R
    SYNC -->|"2 · version diff"| CACHE
    SYNC -->|"3 · GET changed only"| IX & SEC & VE
    CACHE --> REPO
    ASSET -. "fallback" .-> REPO
    REPO --> UI
```

**Tiered read:** `filesDir/curriculum/` → else bundled APK asset. The cache always wins, so
an OTA update takes effect immediately; the asset guarantees first-run and offline function.

## 6. Key decisions log

| Decision | Rationale | Where |
|---|---|---|
| Manual DI, no Hilt | One container, zero codegen, trivially fakeable in tests | `di/AppContainer.kt` |
| Errors as `AppResult` | Forces handling; no silent catch, no surprise crash | `core/AppResult.kt` |
| Split content schema | OTA syncs only changed files, not the whole curriculum | `data/content/models/Curriculum.kt` |
| Cache-over-asset reads | Updates land instantly; offline still works | `data/content/ContentRepository.kt` |
| Anonymous-first auth | No friction at first launch; upgrade path later | `data/auth/AuthRepository.kt` |
| Explicit-direction backup | A user action can never silently destroy local progress | `data/cloud/ProgressSyncRepository.kt` |
| Glass engine in `ui/glass` | Reusable, content-agnostic, independently testable | `ui/glass/**` |

## 7. Where to go next

| I want… | Read |
|---|---|
| Package / class structure | [`01-packages.md`](01-packages.md) |
| How data moves through the app | [`02-dataflow.md`](02-dataflow.md) |
| Runtime topology (process, storage, hosts) | [`03-deployment.md`](03-deployment.md) |
| Composition of the big containers | [`04-composite-structure.md`](04-composite-structure.md) |
| Concrete instances at a point in time | [`05-object-diagrams.md`](05-object-diagrams.md) |
| Call sequences for key flows | [`../behavior/sequence.md`](../behavior/sequence.md) |
| What each phase built | [`../phases/`](../phases/) |
| Exact function signatures | [`../api/`](../api/) |
