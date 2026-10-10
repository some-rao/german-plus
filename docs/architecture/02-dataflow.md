# Data Flow

> How data enters the app, where it lives, and how it reaches the screen.
> Companion diagrams: [`behavior/sequence.md`](../behavior/sequence.md) for call order.

## 0. The four stores

| Store | Backend | Contents | Written by | Read by |
|---|---|---|---|---|
| **APK assets** | `assets/curriculum/` | curriculum, read-only, ships with the APK | build (authoring) | `ContentRepository` (fallback) |
| **OTA cache** | `filesDir/curriculum/` | downloaded curriculum + `manifest.json` + sync bookkeeping | `ContentSyncManager` | `ContentRepository` (first) |
| **Room** | `filesDir/<db>` | progress, SRS deck, review log, concepts, exams, streak | `ProgressRepository`, `SrsRepository` | ViewModels, `ProgressSyncRepository` |
| **DataStore** | `files/preferences/` | `AppSettings` (theme, reminder, blur, prefs) | `SettingsRepository` | `MainActivity`, `GermanFlowApplication` |

Firebase Firestore holds **progress snapshots only** — never curriculum (invariant I2).

---

## 1. Content flow: author → screen

```mermaid
flowchart TB
    subgraph GH["GitHub  some-rao/curriculum-data  (public)"]
        PR["pull request"]
        CI["CI · tools/validate.py"]
        MAIN["merge → main"]
        RAW["raw.githubusercontent.com"]
    end

    subgraph DEVICE["Device"]
        SYNC["ContentSyncManager.sync()"]
        BK["bookkeeping<br/>manifestVersion + per-file versions"]
        CACHE[("filesDir/curriculum/")]
        ASSET[("APK assets")]
        REPO["ContentRepository<br/>readTiered()"]
        VM["ViewModels"]
        UI["Screens"]
    end

    PR --> CI --> MAIN --> RAW
    RAW -- "GET manifest.json" --> SYNC
    SYNC -- "version diff" --> BK
    SYNC -- "GET changed files only" --> CACHE
    SYNC -- "cache manifest" --> CACHE
    BK -.-> SYNC
    CACHE -- "priority 1" --> REPO
    ASSET -- "priority 2 (fallback)" --> REPO
    REPO --> VM --> UI
```

### Read precedence — `ContentRepository.readTiered`

```
readTiered(path):
  1. File(filesDir/curriculum, path)   → if exists, use it     (OTA cache wins)
  2. assets.open("curriculum/" + path) → else bundled asset    (always works)
  3. neither → AppResult.Failure(AppError.Parse("No content at ..."))
```

Parsing is `kotlinx-serialization` — a malformed file becomes `AppResult.Failure(AppError.Parse)`,
never a crash. This is why chapter 2 could ship OTA without an app release.

### Sync algorithm — `ContentSyncManager.sync()`

```mermaid
flowchart TD
    A["GET manifest.json<br/>DEFAULT_REMOTE_MANIFEST"] --> B{"parses?"}
    B -- no --> Z1["Failure(Parse)"]
    B -- yes --> C{"schemaVersion ≤<br/>SUPPORTED_SCHEMA_VERSION?"}
    C -- no --> Z2["skip file → UpToDate<br/>(graceful degradation)"]
    C -- yes --> D["for each chapter:<br/>load index, then sections,<br/>vocab, exam"]
    D --> E{"local bookkeeping<br/>version &lt; remote?"}
    E -- no --> F["skip — already current"]
    E -- yes --> G["download → mkdirs parent → writeText"]
    G --> H{"all downloaded?"}
    H -- no --> I["log warn, keep going"]
    H -- yes --> J["prune files no longer referenced"]
    J --> K["write manifest.json to cache"]
    K --> L["write bookkeeping"]
    I --> J
    L --> M{"downloaded > 0?"}
    M -- yes --> N["Updated(contentVersion, n)"]
    M -- no --> O["UpToDate"]
```

**Failure contract:** every step returns `AppResult`. A 404, an offline device, a malformed
file, or a failed write all degrade to `Failure` or `UpToDate` — the sync coroutine is never
allowed to throw. Two real bugs were found and fixed here (see `phases/P7-ship-plan` and
`phases/`): nested-path `writeText` throwing outside `runCatching`, and the manifest never
being persisted to cache.

**Storage layout on device:**

```
filesDir/curriculum/
├── manifest.json                    ← cached remote manifest (OTA wins over asset)
├── chapter_01/
│   ├── index.json
│   ├── s1_begruessung.json
│   ├── s2_satzbau.json
│   ├── s3_aussprache.json
│   ├── vocab.json
│   └── exam.json
└── chapter_02/ ...
filesDir/curriculum_sync.json        ← bookkeeping: {"manifestVersion":1,"files":{...}}
```

---

## 2. Progress flow: user action → durable state → UI

```mermaid
flowchart LR
    subgraph UI["ui/screens"]
        SEC["SectionScreen"]
        LEARN["LearnScreen"]
        HOME["HomeScreen"]
        PROF["ProfileScreen"]
    end

    subgraph VM["ViewModels"]
        SVM["SectionViewModel"]
        LVM["LearnViewModel"]
        HVM["HomeViewModel"]
        PVM["ProfileViewModel"]
    end

    subgraph REPO["repositories"]
        PR["ProgressRepository"]
        SR["SrsRepository"]
    end

    DB[("Room")]
    SNAP[("Firestore<br/>progress snapshot")]

    SEC -- "user reads pages / answers practice" --> SVM
    SVM -- "markPagesRead / completeSection" --> PR
    PR --> DB
    DB -- "Flow (reactive)" --> LVM & HVM
    LVM --> LEARN
    HVM --> HOME
    PR -- "seedRoadmap" --> LVM

    SR -- "due cards, deck counts" --> HVM
    PROF --> PVM -- "backup()/restore()" --> PR
    PVM --> SNAP
    SNAP -. "explicit direction only" .-> PR
```

**Reactive by construction:** Room DAOs return `Flow<…>`. ViewModels combine those flows
into a `StateFlow<UiState>`; screens only ever read `uiState`. There is no manual refresh —
write to Room, and the UI updates.

**Roadmap seeding:** on bootstrap, `HomeViewModel` reads the manifest and calls
`ProgressRepository.seedRoadmap(chapterId, number, sectionIds)` for each chapter. It's
idempotent (`INSERT … IGNORE` semantics): existing chapters are untouched, section 1 becomes
`ACTIVE`, the rest `LOCKED`.

---

## 3. SRS flow: content → deck → review → schedule

```mermaid
sequenceDiagram
    participant C as ContentRepository
    participant VM as VocabViewModel
    participant S as SrsRepository
    participant D as Room (srs_cards)
    participant SM as Sm2 (algorithm)

    C->>VM: VocabBank (words for chapter)
    VM->>S: ensureCards(chapterId, wordIds)
    S->>D: INSERT OR IGNORE per wordId
    Note over S,D: unique index (chapterId, wordId) — idempotent
    VM->>S: observeDue(chapterId)
    S-->>VM: Flow&lt;List&lt;SrsCardEntity&gt;&gt; where dueAt ≤ now
    VM-->>VM: render due queue
    VM->>S: answer(cardId, rating = AGAIN|HARD|GOOD|EASY)
    S->>SM: schedule(card, rating)
    SM-->>S: ease, intervalDays, reps, lapses, dueAt
    S->>D: UPDATE srs_cards + INSERT review_log
    Note over SM: SM-2 core — see api/02-data.md for formulas
    S-->>VM: updated Flow → UI re-renders
```

**Rating scale:** `AGAIN | HARD | GOOD | EASY`. SM-2 state per card: `ease` (default 2.5),
`intervalDays`, `reps`, `lapses`, `dueAt` (0 = due now for a new card).

---

## 4. Cloud backup flow (invariant I4 — explicit direction)

```mermaid
sequenceDiagram
    actor U as User
    participant P as ProfileViewModel
    participant A as AuthRepository
    participant R as ProgressSyncRepository
    participant D as Room
    participant F as Firestore

    Note over P,A: withAuth() — sign in lazily, never block the tap
    U->>P: tap "Back up now"
    P->>A: ensureSignIn() (anonymous if needed)
    A-->>P: uid or Failure(Unavailable)
    P->>R: backup()
    R->>D: read all tables
    R->>F: write snapshot (versioned, timestamped)
    F-->>R: meta
    R-->>P: AppResult&lt;SnapshotMeta&gt;
    P-->>U: "Last backup: 02:29"

    U->>P: tap "Restore"
    P->>A: ensureSignIn()
    P->>R: prepareRestore()
    R->>F: read snapshot meta only
    R-->>P: SnapshotMeta (timestamp)
    P-->>U: show confirm dialog with timestamp
    U->>P: confirm
    P->>R: applyRestore(snapshot)
    R->>F: download full snapshot
    R->>D: replace local tables
    R-->>P: AppResult&lt;Unit&gt;
```

**Why two steps:** `backup()` and `restore()` are separate, user-initiated directions. There
is no automatic write of remote over local — restore always previews first (invariant I4).
Both route through `ProfileViewModel.withAuth(onError, block)` so a missing/failed sign-in
produces a message, not a hang.

---

## 5. Settings flow

```mermaid
flowchart LR
    subgraph DS["DataStore"]
        F["settings Flow&lt;AppSettings&gt;"]
    end
    P["ProfileScreen"] -- "update(transform)" --> R["SettingsRepository"]
    R --> F
    F -- "collectAsState" --> M["MainActivity"]
    M -- "themeMode → darkTheme" --> T["GermanFlowTheme"]
    M -- "reduceDynamicBlur" --> L["LocalReduceDynamicBlur"]
    F -- "reminderEnabled/Hour/Minute" --> A["ReminderScheduler"]
    F -- "collectAsState" --> UI["Screens"]
```

`AppSettings` fields drive three consumers: theme selection, the glass engine's dynamic-blur
toggle (`CompositionLocal`, not a global), and the daily reminder alarm. `ReminderScheduler`
is re-armed on every app open because alarms don't survive reboot.

---

## 6. Firebase degradation path (invariant I3)

```mermaid
stateDiagram-v2
    [*] --> GuestMode
    GuestMode --> Configuring: google-services.json present
    GuestMode --> GuestMode: Firebase absent → all calls return AppError.Unavailable
    Configuring --> SignedInAnonymous: first backup/restore tap
    SignedInAnonymous --> Upgraded: user links Google
    SignedInAnonymous --> SignedInAnonymous
    Upgraded --> SignedOut: user signs out
    SignedOut --> SignedInAnonymous: next tap re-signs in

    state GuestMode {
        [*] --> FullOfflineFunction
        FullOfflineFunction --> FullOfflineFunction: lessons · SRS · exams all work
    }
```

`FirebaseGate` probes whether Firebase is configured. If not, `AuthRepository` returns
`AppError.Unavailable` and `ProgressSyncRepository` does the same — the UI surfaces a message
and the app keeps working offline. There is no crash path for "Firebase not set up".

---

## Next

- Runtime topology → [`03-deployment.md`](03-deployment.md)
- Call order for specific flows → [`../behavior/sequence.md`](../behavior/sequence.md)
- Exact signatures → [`../api/`](../api/)
