# Object Diagrams

> Snapshots of concrete instances at a point in time — the "instance-level" view that
> complements the class diagrams in [`01-packages.md`](01-packages.md).

---

## 1. Cold start — after `Application.onCreate()`

One process, one container, one database. Nothing has read content yet.

```mermaid
objectDiagram
    object app : GermanFlowApplication {
        container = <AppContainer>
    }
    object c : AppContainer {
        appContext = Application ctx
        settings = SettingsRepository
        progress = ProgressRepository
        srs = SrsRepository
        auth = AuthRepository
        cloudSync = ProgressSyncRepository
        database = AppDatabase
    }
    object db : AppDatabase
    object ds : SettingsRepository
    object pr : ProgressRepository
    object sr : SrsRepository
    object ar : AuthRepository
    object psr : ProgressSyncRepository

    app *-- c
    c *-- db
    c *-- ds
    c *-- pr
    c *-- sr
    c *-- ar
    c *-- psr
    pr --> db
    sr --> db
    psr --> db
    psr --> ar
```

At this point:
- `ReminderScheduler` has been re-armed (alarms don't survive reboot).
- Room file opened; no rows read yet.
- No network call has happened — `ContentSyncManager.sync()` runs from `HomeViewModel`.

---

## 2. After OTA sync succeeds (contentVersion = 1, 12 files cached)

```mermaid
objectDiagram
    object cache : "filesDir/curriculum" {
        manifest.json = contentVersion 1
        chapter_01/ = 6 files
        chapter_02/ = 6 files
    }
    object bk : "curriculum_sync.json" {
        manifestVersion = 1
        files = {"chapter_01/index.json":1, ..., "chapter_02/exam.json":1}
    }
    object asset : "assets/curriculum" {
        manifest.json = contentVersion 1 (chapter_01 only)
        chapter_01/ = 6 files
    }
    object repo : ContentRepository
    object sync : ContentSyncManager

    sync --> cache : writes
    sync --> bk : writes
    cache --> repo : priority 1 (wins)
    asset -. "priority 2 (fallback)" .-> repo
```

**Why both exist:** the APK bundle guarantees offline first-run; the cache makes OTA updates
take effect immediately. Since the cache has chapter 2 and the bundle doesn't, the presence
of chapter 2 in the Learn roadmap is proof that OTA (not the bundle) served it.

---

## 3. ViewModel + UiState instance pair

```mermaid
objectDiagram
    object vm : HomeViewModel {
        c = AppContainer
        uiState = StateFlow<HomeUiState>
    }
    object st : HomeUiState {
        loading = false
        chapters = [LearnChapter(ch1), LearnChapter(ch2)]
        dueCount = 24
        streak = 1
    }
    object fm : "companion Factory"
    object cont : AppContainer

    vm *-- st
    vm --> cont : injected
    fm --> vm : viewModelFactory { }
    st ..> vm : emitted by
```

Pattern repeated across all six screens: `StateFlow<UiState>` + `companion object Factory`.
Screens call `vm.uiState.collectAsState()` and branch on the state fields.

---

## 4. SRS deck at a moment in time

```mermaid
objectDiagram
    object c1 : SrsCardEntity {
        id = 101
        chapterId = "chapter_01"
        wordId = "w_stadt"
        ease = 2.6
        intervalDays = 3
        reps = 3
        lapses = 0
        dueAt = 1791500000000
        suspended = false
    }
    object c2 : SrsCardEntity {
        id = 102
        chapterId = "chapter_02"
        wordId = "w2_kaffee"
        ease = 2.5
        intervalDays = 0
        reps = 0
        lapses = 0
        dueAt = 0
        suspended = false
    }
    object c3 : SrsCardEntity {
        id = 103
        chapterId = "chapter_01"
        wordId = "w_name"
        ease = 2.1
        intervalDays = 1
        reps = 4
        lapses = 1
        dueAt = 1791000000000
        suspended = false
    }
    object r1 : ReviewLogEntity {
        id = 1
        chapterId = "chapter_01"
        wordId = "w_name"
        rating = "AGAIN"
        intervalDays = 1
    }
    object deck : "due query (dueAt ≤ now)"

    deck --> c1 : due
    deck --> c3 : due
    c1 ..> r1 : history
    c3 ..> r1 : history
    c2 x-- deck : dueAt=0 → also due (new card)
```

Unique index `(chapterId, wordId)` prevents duplicate cards when `ensureCards()` runs on
every content load.

---

## 5. Navigation back stack — user pushed a section

Tab `Learn` selected, then a section opened.

```mermaid
objectDiagram
    object nav : NavHostController {
        backStack = [home?, learn, section/{ch}/{s}]
        currentRoute = "section/chapter_02/s1_zeit"
    }
    object tab : Tab {
        key = "learn"
        label = "Learn"
    }
    object bar : GlassTabBar {
        visible = false
    }
    object scr : SectionScreen
    object vm : SectionViewModel

    nav *-- scr : top of stack
    scr --> vm
    tab --> bar
    nav ..> bar : currentRoute ∉ baseRoutes → hidden
```

`baseRoutes = {home, learn, vocab, exam, profile}` — the floating bar shows only on those
five. Pushed routes are full-screen by design.

---

## 6. Cloud backup moment

```mermaid
objectDiagram
    object pvm : ProfileViewModel {
        uiState.lastBackup = "02:29"
        uiState.busy = false
    }
    object snap : ProgressSnapshot {
        version = 1
        timestampMs = 1791579540012
        chapters = [...]
        srs = [...]
        userState = {...}
    }
    object meta : SnapshotMeta {
        timestampMs = 1791579540012
        schemaVersion = 1
    }
    object uid : "firebase uid"

    pvm --> snap : backup()
    pvm --> meta : prepareRestore()
    pvm --> uid : ensureSignIn() (anonymous)
    snap --> meta : contains timestamp
```

Restore is two-phase by design: `prepareRestore()` returns `SnapshotMeta` for a confirm
dialog, `applyRestore(snapshot)` only runs after the user confirms (invariant I4).

---

## Next

- Call sequences → [`../behavior/sequence.md`](../behavior/sequence.md)
- Activity / state behaviour → [`../behavior/`](../behavior/)
