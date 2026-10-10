# State Machines

> Explicit state models for the app's lifecycles — content, roadmap, SRS, UI, and auth.
> Where the code models a state as a string enum, the diagram matches it exactly.

---

## 1. Section progress — `section_progress.status`

Source: `data/db/Entities.kt` (`SectionProgressEntity.status`), transitions in
`data/progress/ProgressRepository.kt`.

```mermaid
stateDiagram-v2
    [*] --> LOCKED : seedRoadmap (index > 0)
    [*] --> ACTIVE : seedRoadmap (index == 0, first section)

    LOCKED --> ACTIVE : previous section completed
    ACTIVE --> ACTIVE : pagesRead / practice updates
    ACTIVE --> DONE : completeSection()
    DONE --> DONE : re-open (idempotent)

    DONE --> [*]
    LOCKED --> [*]

    state "pagesRead = N (resume marker)" as resume
    ACTIVE --> resume : swipe pager
    resume --> ACTIVE : user returns
```

| Transition | Trigger | Implementation |
|---|---|---|
| `LOCKED → ACTIVE` | previous section completes | same `withTransaction` as the completion |
| `ACTIVE → DONE` | `completeSection(chapterId, sectionId)` | status update + next section activated atomically |
| `DONE → DONE` | re-open | no-op; roadmap shows completed |

**Invariant:** exactly one section per chapter is `ACTIVE` at a time (enforced by the
transaction, not by the schema).

---

## 2. Chapter progress — `chapters.status`

```mermaid
stateDiagram-v2
    [*] --> LOCKED : (future chapters)
    [*] --> ACTIVE : seedRoadmap — chapters in manifest are active on arrival

    LOCKED --> ACTIVE : manifest lists chapter + all sections done
    ACTIVE --> DONE : all sections DONE
    ACTIVE --> ACTIVE : lastOpenedAt refresh

    state "lastOpenedAt = now" as touched
    ACTIVE --> touched : section opened
    touched --> ACTIVE

    DONE --> [*]
```

Source: `ChapterProgressEntity.status` default `"LOCKED"`, but `seedRoadmap` writes
`"ACTIVE"` for chapters present in the manifest — so in practice every shipped chapter
arrives `ACTIVE`.

---

## 3. SRS card lifecycle — `srs_cards`

```mermaid
stateDiagram-v2
    [*] --> New : ensureCards() INSERT OR IGNORE<br/>dueAt = 0, reps = 0, ease = 2.5

    New --> Learning : first answer (GOOD/EASY/HARD)<br/>intervalDays > 0
    New --> New : answer AGAIN

    state Learning {
        [*] --> Day1
        Day1 --> Day6 : second correct (interval 6)
        Day6 --> Mature : interval × ease
        Mature --> Mature : each correct review
    }

    Learning --> Reviewing : dueAt ≤ now → appears in due queue
    Reviewing --> Learning : answer AGAIN<br/>reps = 0, lapses++, ease −0.2
    Reviewing --> Mature : HARD/GOOD/EASY<br/>interval grows, dueAt advances

    Mature --> Suspended : suspended = true (manual)
    Suspended --> Learning : suspended = false

    state "dueAt = 0 → due immediately" as dueNow
    New --> dueNow
    dueNow --> Learning : first review

    Reviewing --> [*] : (cards are never deleted)
```

| Field | Meaning |
|---|---|
| `dueAt = 0` | brand-new card, due immediately |
| `dueAt ≤ now` | in today's queue |
| `suspended = true` | excluded from queue, retains history |
| `reps` | consecutive correct reviews |
| `lapses` | times the card was forgotten (rating `AGAIN` after learning) |
| `ease` | SM-2 easiness factor, floor 1.3, default 2.5 |

---

## 4. App UI state — `UiState` pattern

Every ViewModel follows the same tri-state shape (see `../api/06-viewmodels.md` for each
field list).

```mermaid
stateDiagram-v2
    [*] --> Loading : ViewModel created<br/>uiState.loading = true

    Loading --> Content : AppResult.Success<br/>loading = false
    Loading --> Partial : AppResult.Failure<br/>loading = false, Logger.w only

    state Content {
        [*] --> HasData
        HasData --> Empty : no chapters / no due cards
        Empty --> HasData : content syncs / cards mature
    }

    state Partial {
        [*] --> SilentFailure
        note right of SilentFailure
            Known gap: several ViewModels
            only Logger.w on failure and
            never set an error field.
            Documented as-is, not idealised.
        end note
    }

    Content --> Loading : refresh / navigation re-init
    Partial --> Loading : retry
```

**Honest note:** the `Error` state is *under-specified in code*. `HomeViewModel`,
`VocabViewModel`, and others log failures rather than exposing an error field. The diagram
records what the code does; the remediation is tracked in the ship plan (P7b).

---

## 5. Firebase / auth state

```mermaid
stateDiagram-v2
    [*] --> GuestMode : app installed, no google-services.json

    GuestMode --> GuestMode : all features work offline<br/>Firebase calls → AppError.Unavailable

    GuestMode --> Configured : google-services.json added + rebuild
    Configured --> Anonymous : first backup/restore tap<br/>signInAnonymously()
    Anonymous --> Upgraded : user links Google account
    Anonymous --> Anonymous : stays anonymous
    Upgraded --> SignedOut : user signs out
    SignedOut --> Anonymous : next action re-signs in
    SignedOut --> GuestMode : Firebase removed

    state "FirebaseGate probing" as probe
    GuestMode --> probe : AuthRepository first call
    probe --> GuestMode : not configured → Unavailable
    probe --> Configured : configured

    state Anonymous {
        [*] --> uid
        uid --> snapshot : progress backup enabled
    }
```

Design property: **no state in this machine is fatal.** Every transition either proceeds or
returns `AppError.Unavailable`, which the UI turns into a message.

---

## 6. Content sync outcome

```mermaid
stateDiagram-v2
    [*] --> Idle

    Idle --> Fetching : sync() called<br/>(HomeViewModel bootstrap)

    Fetching --> Validating : manifest received
    Validating --> Failed_Network : HTTP error / offline
    Validating --> Failed_Parse : JSON invalid
    Validating --> Skipped_FutureSchema : schemaVersion > supported

    Validating --> Diffing : manifest parsed + schema OK
    Diffing --> Downloading : some file versions differ
    Diffing --> UpToDate : nothing differs

    Downloading --> PartialWrite : one or more file writes failed<br/>(logged, others continue)
    Downloading --> AllWritten : every file landed

    PartialWrite --> Pruning
    AllWritten --> Pruning : write cached manifest, then bookkeeping

    Pruning --> Updated : downloaded > 0
    Pruning --> UpToDate : downloaded == 0

    Failed_Network --> [*]
    Failed_Parse --> [*]
    Skipped_FutureSchema --> [*]
    Updated --> Idle
    UpToDate --> Idle
```

Every terminal state is a value (`AppResult<SyncOutcome>` or a logged warning) — no path
throws. See [`activity.md`](activity.md) §1 for the same flow as a decision chart.

---

## 7. Section screen pager state

```mermaid
stateDiagram-v2
    [*] --> Module_Overview
    Module_Overview --> CorePages : start reading

    state CorePages {
        [*] --> Page1
        Page1 --> Page2 : swipe / next
        Page2 --> Page3
        Page3 --> [*] : last core page
        Page1 --> Page1 : swipe back
    }

    CorePages --> Grammar : grammar module present
    CorePages --> Patterns : no grammar module
    Grammar --> Patterns
    Patterns --> Writing : writing module present
    Patterns --> Practice : no writing module
    Writing --> Practice

    state Practice {
        [*] --> Q1
        Q1 --> Q2 : answer
        Q2 --> Qn : answer
        Qn --> Graded : all answered
    }

    Practice --> Rewarded : practiceBestPercent ≥ threshold
    Practice --> Retry : below threshold
    Retry --> Practice : retry
    Rewarded --> Done : completeSection()
    Done --> [*]
```

`pagesRead` is persisted at every page transition so re-entering a section resumes at the
same page.

---

## Next

- Call order → [`sequence.md`](sequence.md)
- Decision/branch flows → [`activity.md`](activity.md)
- Exact field/state names → [`../api/06-viewmodels.md`](../api/06-viewmodels.md)
