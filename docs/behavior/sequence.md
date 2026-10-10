# Sequence Diagrams

> Call order for the flows that matter. Complements [`architecture/02-dataflow.md`](../architecture/02-dataflow.md),
> which covers *where* data goes; this covers *in what order*.

---

## 1. Cold start → content visible

```mermaid
sequenceDiagram
    autonumber
    actor OS as Android
    participant A as MainActivity
    participant APP as GermanFlowApplication
    participant C as AppContainer
    participant SPL as SplashScreen
    participant G as GermanFlowApp
    participant HVM as HomeViewModel
    participant CR as ContentRepository
    participant SYNC as ContentSyncManager
    participant REPO as ProgressRepository

    OS->>APP: process start
    APP->>C: AppContainer(this)
    APP->>APP: createReminderChannel() + rearmReminder()
    APP-->>OS: Logger.i("App", "GermanFlow initialized")

    OS->>A: onCreate()
    A->>SPL: installSplashScreen()
    A->>A: enableEdgeToEdge()
    A->>C: read container from Application
    A->>A: setContent { settings.collectAsState() }
    A->>A: derive darkTheme from settings.themeMode
    A->>A: GermanFlowTheme(darkTheme) { LocalReduceDynamicBlur → GermanFlowApp() }

    G->>HVM: HomeViewModel.Factory.create()
    HVM->>HVM: bootstrap()
    HVM->>CR: loadManifest(context)
    CR-->>HVM: AppResult&lt;Manifest&gt;
    loop each chapter in manifest
        HVM->>CR: loadIndex(chapterId)
        HVM->>REPO: seedRoadmap(chapterId, number, sectionIds)
        Note over REPO: idempotent — existing chapter untouched,<br/>section 1 ACTIVE, rest LOCKED
    end
    HVM->>SYNC: sync(context, DEFAULT_REMOTE_MANIFEST)
    SYNC->>SYNC: GET manifest → parse → schema guard
    SYNC->>SYNC: version diff vs bookkeeping
    SYNC->>SYNC: download changed → mkdirs → writeText
    SYNC->>SYNC: prune → write cached manifest → write bookkeeping
    SYNC-->>HVM: AppResult&lt;SyncOutcome&gt;
    alt Updated
        HVM-->>HVM: Logger.i("content updated to v…")
    else Failure
        HVM-->>HVM: Logger.w("content sync skipped: …")
    end
    HVM-->>G: uiState (loading = false)
    G-->>OS: first frame
```

> **Design note:** seeding happens *before* sync. On a truly cold first launch the roadmap is
> built from the **bundled** manifest, so a brand-new chapter downloaded during that same
> launch appears on the *next* start. This is intentional: never advertise a chapter whose
> files might be half-downloaded.

---

## 2. Open a section, read, mark progress

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant L as LearnScreen
    participant NAV as NavController
    participant S as SectionScreen
    participant SVM as SectionViewModel
    participant CR as ContentRepository
    participant PR as ProgressRepository
    participant SR as SrsRepository
    participant DB as Room

    U->>L: tap chapter → section
    L->>NAV: navigate(Routes.section(chapterId, sectionId))
    NAV->>S: compose destination
    S->>SVM: SectionViewModel.Factory (chapterId, sectionId)
    SVM->>CR: loadSection(chapterId, sectionId)
    CR-->>SVM: AppResult&lt;Section&gt;
    SVM->>CR: loadVocab(chapterId)
    SVM->>SR: ensureCards(chapterId, wordIds)
    SR->>DB: INSERT OR IGNORE per (chapterId, wordId)
    SVM-->>S: uiState (corePages, grammar, patterns, writing, practice)
    S-->>U: render pager + modules

    U->>S: swipe pages
    loop per page
        S->>SVM: advancePage(n)
        SVM->>PR: markPagesRead(chapterId, sectionId, n)
        PR->>DB: UPDATE section_progress
        Note over DB: pagesRead = resume position
    end

    U->>S: answer practice questions
    S->>SVM: finishPractice(percent)
    SVM->>PR: recordPractice(chapterId, sectionId, percent)
    SVM->>PR: completeSection(chapterId, sectionId)
    PR->>DB: status = DONE → next section ACTIVE (same transaction)
    PR-->>SVM: AppResult&lt;Unit&gt;
    SVM-->>S: uiState updated → roadmap reflects completion
```

---

## 3. SRS review session (Vocab tab)

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant VS as VocabScreen
    participant VM as VocabViewModel
    participant SR as SrsRepository
    participant SM as Sm2
    participant DB as Room

    VS->>VM: init (chapter filter)
    VM->>SR: observeDue(chapterId)
    SR->>DB: SELECT … WHERE dueAt ≤ now
    DB-->>SR: Flow&lt;List&lt;SrsCardEntity&gt;&gt;
    SR-->>VM: Flow
    VM-->>VS: uiState (dueQueue, counts)
    VS-->>U: show card front (word → meaning)

    U->>VS: reveal answer
    VS-->>U: show IPA, example, translations

    U->>VS: tap rating AGAIN / HARD / GOOD / EASY
    VS->>VM: answer(cardId, rating)
    VM->>SR: answer(cardId, rating)
    SR->>SM: schedule(card, rating)
    SM-->>SR: ease, intervalDays, reps, lapses, dueAt
    SR->>DB: UPDATE srs_cards
    SR->>DB: INSERT review_log (rating, interval, reviewedAt)
    SR->>DB: UPDATE study_days (reviews++, goalMet)
    SR-->>VM: AppResult&lt;Unit&gt;
    VM-->>VS: next card (Flow re-emits)
    VS-->>U: next card / session complete
```

---

## 4. Exam session

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant LE as LearnScreen
    participant NAV as NavController
    participant EX as ExamScreen
    participant VM as ExamViewModel
    participant CR as ContentRepository
    participant DB as Room

    U->>LE: tap "Start exam"
    LE->>NAV: navigate(Routes.examSession(chapterId))
    NAV->>EX: compose (tab bar hidden)
    EX->>VM: ExamViewModel.Factory(chapterId)
    VM->>CR: loadExam(chapterId)
    CR-->>VM: AppResult&lt;ExamPaper&gt;
    VM-->>EX: uiState (questions, currentIndex, answers)

    loop per question
        U->>EX: select option
        EX->>VM: select(index)
        VM-->>EX: uiState updated (answer recorded locally)
        U->>EX: next
    end

    U->>EX: submit
    EX->>VM: submit()
    VM->>VM: grade — compare answers vs correctIndex
    VM->>DB: INSERT exam_attempts (scorePercent, passed, counts)
    VM-->>EX: uiState (result, saved concepts)
    EX-->>U: score + per-question explanations

    opt user saves a concept
        U->>EX: tap "Save concept"
        EX->>VM: saveConcept(questionId)
        VM->>DB: INSERT OR REPLACE saved_concepts
        Note over DB: PK = "$chapterId:$questionId" — idempotent
    end
```

---

## 5. Cloud backup — explicit direction (invariant I4)

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant P as ProfileScreen
    participant VM as ProfileViewModel
    participant A as AuthRepository
    participant R as ProgressSyncRepository
    participant DB as Room
    participant F as Firestore

    Note over VM: withAuth(onError, block) wraps both flows<br/>so a missing sign-in surfaces a message, never a hang

    rect rgb(30, 45, 80)
    note over U,F: BACKUP — user-initiated, local → cloud
    U->>P: tap "Back up now"
    P->>VM: backup()
    VM->>VM: withAuth(onError) {
    VM->>A: ensureSignIn()
    alt not signed in
        A->>F: signInAnonymously()
        F-->>A: uid
    end
    A-->>VM: uid
    VM->>R: backup()
    R->>DB: read all tables
    R->>F: write progress snapshot (versioned)
    F-->>R: ok
    R-->>VM: AppResult&lt;SnapshotMeta&gt;
    VM-->>P: lastBackup = "HH:mm"
    VM->>VM: }
    P-->>U: "Last backup: 02:29"
    end

    rect rgb(30, 70, 55)
    note over U,F: RESTORE — two-phase, cloud → local, confirm first
    U->>P: tap "Restore"
    P->>VM: restore()
    VM->>VM: withAuth(onError) {
    VM->>A: ensureSignIn()
    VM->>R: prepareRestore()
    R->>F: read snapshot metadata only
    F-->>R: meta (timestamp)
    R-->>VM: AppResult&lt;SnapshotMeta&gt;
    VM-->>P: show confirm dialog w/ timestamp
    VM->>VM: }
    U->>P: confirm Restore
    P->>VM: applyRestore()
    VM->>R: applyRestore(snapshot)
    R->>F: download full snapshot
    R->>DB: replace local tables
    R-->>VM: AppResult&lt;Unit&gt;
    VM-->>P: "Restored snapshot v1 (…)"
    end
```

**Why two phases:** a single `restore()` call would silently overwrite local progress the
moment it's tapped. Splitting into `prepareRestore()` (read metadata) + `applyRestore()`
(after the user sees the timestamp) makes overwrite impossible by accident.

---

## 6. Content PR → live on device

```mermaid
sequenceDiagram
    autonumber
    actor AU as Author
    participant GH as GitHub repo
    participant CI as Actions (validate.py)
    participant MG as Maintainer
    participant CDN as raw.githubusercontent.com
    participant SYNC as ContentSyncManager (device)
    participant CACHE as filesDir/curriculum
    participant REPO as ContentRepository
    participant UI as Screens

    AU->>GH: edit chapter_NN/*.json (bump version)
    AU->>CI: open PR
    CI->>CI: python3 tools/validate.py --root .
    alt invalid schema
        CI-->>AU: PR fails — errors listed
    else valid
        CI-->>MG: green check
        MG->>GH: merge to main
    end
    GH->>CDN: raw files served from main

    Note over SYNC: next app open / bootstrap
    SYNC->>CDN: GET manifest.json
    CDN-->>SYNC: manifest (contentVersion bumped)
    SYNC->>SYNC: diff vs bookkeeping → changed files only
    SYNC->>CDN: GET changed files
    CDN-->>SYNC: JSON
    SYNC->>CACHE: mkdirs + writeText
    SYNC->>CACHE: write manifest.json (last, after files land)
    SYNC->>CACHE: write bookkeeping
    REPO->>CACHE: readTiered → cache wins
    REPO-->>UI: updated content
    UI-->>AU: users see new content without an app release
```

---

## 7. App error handling — the `AppResult` contract (invariant I1)

```mermaid
sequenceDiagram
    autonumber
    participant CALL as Caller
    participant OP as Fallible op<br/>(sync · parse · storage · network)
    participant LOG as Logger

    CALL->>OP: invoke()
    alt success
        OP-->>CALL: AppResult.Success(data)
        CALL->>CALL: fold / map / getOrNull → use data
    else failure
        OP-->>CALL: AppResult.Failure(AppError)
        Note over OP: AppError.Network | Parse | Storage<br/>| Unavailable | Unknown
        CALL->>CALL: fold(onFailure) → surface or log
        opt diagnostic
            CALL->>LOG: Logger.w(tag, message, throwable)
        end
    end
    Note over CALL,OP: No exception crosses this boundary.<br/>No silent catch blocks.
```

---

## Next

- Activity & state machines → [`activity.md`](activity.md), [`state-machines.md`](state-machines.md)
- Exact signatures → [`../api/`](../api/)
