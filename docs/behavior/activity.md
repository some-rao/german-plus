# Activity Diagrams

> Flow-chart style views of *work* — decision points, concurrency, and terminal outcomes.
> Use these alongside [`sequence.md`](sequence.md) (who calls whom in order).

---

## 1. OTA content sync — with decisions and parallelism

The most decision-heavy process in the app.

```mermaid
flowchart TD
    START(["start: sync(context, remoteUrl)"]) --> F1["GET manifest.json"]
    F1 --> Q1{"HTTP OK?"}
    Q1 -- "no (404/timeout/offline)" --> FAIL1(["Failure(Network)"])
    Q1 -- yes --> P1["parse JSON → Manifest"]
    P1 --> Q2{"parse ok?"}
    Q2 -- no --> FAIL2(["Failure(Parse)"])
    Q2 -- yes --> Q3{"schemaVersion ≤<br/>SUPPORTED_SCHEMA_VERSION?"}
    Q3 -- "no (future schema)" --> LATER(["UpToDate<br/>skip gracefully"])
    Q3 -- yes --> MK["create filesDir/curriculum"]

    MK --> LOOP["for each chapter in manifest"]
    LOOP --> LOADIDX["load index.json"]
    LOADIDX --> Q4{"local version <br/> remote version?"}
    Q4 -- no --> SKIP["skip file"]
    Q4 -- yes --> DL["GET file → mkdirs(parent) → writeText"]
    DL --> Q5{"write ok?"}
    Q5 -- "no (disk error)" --> WARN["log warn, continue"]
    Q5 -- yes --> CNT["downloaded++"]
    SKIP --> LOOP
    WARN --> LOOP
    CNT --> LOOP
    LOOP -- "all done" --> PRUNE["delete files no longer<br/>referenced in manifest"]
    PRUNE --> WM["write manifest.json to cache<br/>(last, after files landed)"]
    WM --> WB["write bookkeeping file"]
    WB --> Q6{"downloaded > 0?"}
    Q6 -- yes --> UPD(["Updated(contentVersion, n)"])
    Q6 -- no --> UPT(["UpToDate"])

    classDef fail fill:#5a1f2b,stroke:#ff6b8a,color:#ffe3ea
    classDef ok fill:#123a2e,stroke:#3ecf8e,color:#e2fff3
    classDef warn fill:#4a3a12,stroke:#ffb64d,color:#fff2dd
    class FAIL1,FAIL2 fail
    class UPD,UPT ok
    class WARN,LATER warn
```

**Key decisions:**
1. HTTP failure → `Failure`, no retry loop, no crash.
2. Future `schemaVersion` → *skip, don't fail* — old clients keep working on old content.
3. Write failure → log + continue; one bad file must not abort the whole sync.

---

## 2. Lesson completion — roadmap advance

```mermaid
flowchart TD
    START(["section screen open"]) --> SEED{"chapter exists<br/>in Room?"}
    SEED -- no --> NEW["seedRoadmap(chapterId, number, sectionIds)<br/>INSERT chapter + all sections"]
    SEED -- yes --> OBS["read existing progress"]
    NEW --> PAGER

    OBS --> PAGER["render corePages pager<br/>pagesRead = resume position"]
    PAGER --> READ{"user reads / swipes"}
    READ --> SAVE1["markPagesRead(...)<br/>UPDATE section_progress"]
    SAVE1 --> READ

    READ --> PRACTICE["practice module"]
    PRACTICE --> ANS{"user answers"}
    ANS --> GRADE["grade → practiceBestPercent = max(old, new)"]
    GRADE --> ANS
    ANS -- "all answered" --> DONE{"percent ≥ pass?"}

    DONE -- yes --> COMPLETE["completeSection(chapterId, sectionId)<br/>status = DONE"]
    DONE -- no --> RETRY["stay — can retry"]
    RETRY --> PRACTICE

    COMPLETE --> TX["single DB transaction:<br/>this section DONE<br/>next section ACTIVE"]
    TX --> NAV{"another section?"}
    NAV -- yes --> PAGER
    NAV -- no --> BACK(["return to Learn roadmap"])

    classDef act fill:#1d2a44,stroke:#4d7cff,color:#e8eeff
    classDef dec fill:#4a3a12,stroke:#ffb64d,color:#fff2dd
    class ACT1,PAGER,SAVE1,GRADE,COMPLETE,TX act
    class SEED,READ,ANS,DONE,NAV dec
```

**Concurrency note:** all writes go through `db.withTransaction { … }`, so "mark section DONE
+ activate next" is atomic — a crash between the two can't leave a roadmap with no active
section.

---

## 3. SRS card scheduling decision (SM-2)

```mermaid
flowchart TD
    START(["answer(cardId, rating)"]) --> LOAD["load SrsCardEntity"]
    LOAD --> DEC{"rating"}

    DEC -- AGAIN --> LAPSE["lapses++<br/>reps = 0<br/>intervalDays = 0<br/>ease = max(ease - 0.2, 1.3)"]
    DEC -- HARD --> HARD["reps++<br/>interval = max(1, interval × 1.2)<br/>ease = max(ease - 0.15, 1.3)"]
    DEC -- GOOD --> GOOD["reps++<br/>if reps == 1 → interval 1<br/>if reps == 2 → interval 6<br/>else interval × ease"]
    DEC -- EASY --> EASY["reps++<br/>interval × ease × 1.3<br/>ease += 0.15"]

    LAPSE --> DUE["dueAt = now + intervalDays × 86400000"]
    HARD --> DUE
    GOOD --> DUE
    EASY --> DUE

    DUE --> UPD["UPDATE srs_cards<br/>(ease, intervalDays, reps, lapses, dueAt)"]
    UPD --> LOG["INSERT review_log<br/>(rating, interval, reviewedAt)"]
    LOG --> DAY["UPDATE study_days<br/>reviews++, goalMet?"]
    DAY --> EMIT["Flow re-emits → UI shows next card"]
    EMIT --> END(["done"])

    classDef dec fill:#4a3a12,stroke:#ffb64d,color:#fff2dd
    class DEC dec
```

> Exact formulas and defaults are transcribed in [`../api/02-data.md`](../api/02-data.md)
> (`Sm2.kt`) — use this diagram for the branch structure, the API doc for the constants.

---

## 4. Auth-gated action (backup / restore)

```mermaid
flowchart TD
    START(["user taps action"]) --> WA["withAuth(onError, block)"]
    WA --> Q1{"already signed in?"}
    Q1 -- yes --> RUN
    Q1 -- no --> Q2{"Firebase configured?"}
    Q2 -- "no (guest mode)" --> ERR1["onError(Unavailable)<br/>→ message, action stops"]
    Q2 -- yes --> ANON["signInAnonymously()"]
    ANON --> Q3{"ok?"}
    Q3 -- no --> ERR2["onError(Auth) → message"]
    Q3 -- yes --> UID["uid"]
    Q3 -- "net fail" --> ERR2
    UID --> RUN["execute block()"]
    RUN --> Q4{"block returned Success?"}
    Q4 -- yes --> OK(["show success (e.g. Last backup: HH:mm)"])
    Q4 -- no --> ERR3["onError(block.error) → message"]
    ERR1 --> STOP(["stopped, app still running"])
    ERR2 --> STOP
    ERR3 --> STOP

    classDef err fill:#5a1f2b,stroke:#ff6b8a,color:#ffe3ea
    class ERR1,ERR2,ERR3 err
```

This is the fix that turned backup from "needs two taps" into one: sign-in happens *inside*
the same user gesture rather than as a separate prerequisite step.

---

## 5. App launch — reminder re-arm (concurrent, non-blocking)

```mermaid
flowchart TD
    START(["Application.onCreate"]) --> BUILD["container = AppContainer(this)"]
    BUILD --> CH["createReminderChannel()"]
    CH --> SPAWN["launch on SupervisorJob + IO<br/>(independent of UI)"]
    SPAWN --> READ["settings.settings.first()"]
    READ --> Q{"reminderEnabled?"}
    Q -- yes --> SCH["ReminderScheduler.schedule(hour, minute)"]
    Q -- no --> NOP["do nothing"]
    SCH --> END(["exits"])
    NOP --> END
    SPAWN -.-> "any failure" --> LOG["Logger.w — swallowed"]
    START --> CONT["continue: Logger.i(initialized) → first frame"]

    classDef par fill:#2a2350,stroke:#8b7cff,color:#efeaff
    class SPAWN,READ,SCH par
```

Runs in its own `CoroutineScope(SupervisorJob() + Dispatchers.IO)` — deliberately *not*
tied to any lifecycle, because alarms must be re-armed regardless of whether a composable
exists yet. Failure can never block launch.

---

## Next

- State transitions of the UI/agenda → [`state-machines.md`](state-machines.md)
- Call order with participants → [`sequence.md`](sequence.md)
